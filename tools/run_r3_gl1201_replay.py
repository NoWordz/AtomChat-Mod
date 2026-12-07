#!/usr/bin/env python3
"""Phase probe for the released Fabric 1.20.1 client and the matching AtomLib 0.8.2."""
import argparse
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "tools/probes/r3/gl1201"
R2_SHA256 = "f1c3e7abce5549830b73995b4e503dcc0b19af964cd64880a49dbf4ff8f03da1"
LIBRARY_SHA256 = "2412823744f619c086fd0f0182ed636234e73de21e571aa9bf196e8b80895f89"
FABRIC_API_SHA256 = "0ece50476da3692111ab04b75945c5458e70d98cd069eefc044ab3e57977deeb"
PHASE_EVENTS = ("com.atomchat.PanelSegments", "com.atomchat.UiFrame", "com.atomchat.Navigation")
SCOPE_EVENT = "com.atomlib.GlStateCapture"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_jar_json(jar, resource):
    with zipfile.ZipFile(jar) as archive:
        return json.loads(archive.read(resource))


def validate_inputs(options, candidate_sha256=None):
    profile = options.profile
    manifest = json.loads((profile / (profile.name + ".json")).read_text(encoding="utf-8-sig"))
    if manifest.get("mainClass") != "net.fabricmc.loader.impl.launch.knot.KnotClient":
        raise ValueError("The profile must use Fabric KnotClient")
    game = profile / (profile.name + ".jar")
    if read_jar_json(game, "version.json")["id"] != "1.20.1":
        raise ValueError("The profile must use Minecraft 1.20.1")
    java_release = (options.java.parent.parent / "release").read_text(encoding="utf-8")
    if not re.search(r'^JAVA_VERSION="17(?:[.\-+][^"]*)?"$', java_release, re.MULTILINE):
        raise ValueError("Use Java 17 for Fabric 1.20.1")
    fixture = options.fixture / "level.dat" if options.fixture.is_dir() else options.fixture
    if not fixture.is_file():
        raise ValueError("The isolated world fixture must provide level.dat")
    library_hash = digest(options.library)
    if library_hash != (candidate_sha256 or LIBRARY_SHA256):
        source = "explicit candidate" if candidate_sha256 else "released 1.20.1 Fabric 0.8.2 installer"
        raise ValueError(f"AtomLib SHA-256 {library_hash} differs from the pinned {source}")
    api_hash = digest(options.fabric_api)
    if api_hash != FABRIC_API_SHA256:
        raise ValueError("Use the archived Fabric API 0.92.6+1.20.1 installer")
    chat = read_jar_json(options.chat, "fabric.mod.json")
    version = chat.get("version")
    if chat.get("id") != "atomchat" or version not in {"1.0.0-Preview.r2", "1.0.0-Preview.r3"}:
        raise ValueError("Expected the 1.20.1 Fabric AtomChat Preview.r2 or Preview.r3 installer")
    with zipfile.ZipFile(options.chat) as archive:
        archive.getinfo("com/atom/chat/screen/AtomChatScreen.class")
    chat_hash = digest(options.chat)
    if version == "1.0.0-Preview.r2" and chat_hash != R2_SHA256:
        raise ValueError("Preview.r2 must match the published installer, not a local installation")
    return manifest, game, version, chat_hash


def read_runner(path):
    # Reuse the main replay launcher without writing bytecode or launch files in its worktree.
    sys.dont_write_bytecode = True
    sys.path.insert(0, str(path.parent))
    spec = importlib.util.spec_from_file_location("atomchat_main_r3_runner", path)
    if spec is None or spec.loader is None:
        raise ValueError(f"Could not load the main replay runner: {path}")
    runner = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(runner)
    return runner


def build_probe(runner, java, output, classpath, version):
    if version != "1.20.1":
        raise ValueError(f"The legacy phase probe only has 1.20.1 bindings, got {version}")
    classes = output / "gl1201-probe-classes"
    classes.mkdir()
    sources = sorted(SRC.glob("*.java"))
    if len(sources) != 2:
        raise ValueError(f"Expected the two legacy probe sources in {SRC}")
    args_file = output / "compile-gl1201-probe.args"
    args_file.write_text("\n".join(map(runner.jvm_arg, [
        "-proc:none", "--release", "17", "-encoding", "UTF-8",
        "-cp", ";".join(map(str, classpath)), "-d", str(classes), *map(str, sources),
    ])), encoding="utf-8")
    subprocess.run([str(java.with_name("javac.exe")), "@" + str(args_file)],
                   cwd=output, check=True)
    jar = output / "atomchat-r3-gl1201-replay.jar"
    with zipfile.ZipFile(jar, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        def add(name, data):
            archive.writestr(zipfile.ZipInfo(name), data, compress_type=zipfile.ZIP_DEFLATED)
        add("fabric.mod.json", json.dumps({
            "schemaVersion": 1, "id": "atomchat_r3_gl1201_replay", "version": "1.0",
            "environment": "client", "depends": {"minecraft": "=1.20.1"},
            "mixins": ["atomchat-r3-gl1201-replay.mixins.json"],
        }))
        add("atomchat-r3-gl1201-replay.mixins.json", json.dumps({
            "required": True, "package": "atomchatreplay.mixin", "compatibilityLevel": "JAVA_17",
            "client": ["LegacyGl1201Hooks$Driver", "LegacyGl1201Hooks$Panel", "LegacyGl1201Hooks$Hud"],
            "injectors": {"defaultRequire": 1},
        }))
        for compiled in sorted(classes.rglob("*.class")):
            add(compiled.relative_to(classes).as_posix(), compiled.read_bytes())
    return jar


def append_jvm_properties(runner, properties):
    original = runner.args_for
    switches = tuple(f"-D{key}" for key in properties)
    prefixes = tuple(switch + "=" for switch in switches)

    def with_properties(manifest, scope, values):
        args = list(original(manifest, scope, values))
        if scope == "jvm":
            if any(arg in switches or arg.startswith(prefixes) for arg in args):
                raise ValueError("Launcher already supplies one of the replay JVM properties")
            args.extend(f"-D{key}={value}" for key, value in properties.items())
        return args

    runner.args_for = with_properties


def argument_digest(output, ignore_property=None):
    argv = (output / "launch.args").read_text(encoding="utf-8").splitlines()
    prefix = f'"-D{ignore_property}=' if ignore_property else None
    canonical = "\n".join(prefix + '<flag>"' if prefix and line.startswith(prefix)
                            else line.replace(output.resolve().as_posix(), "<run>") for line in argv)
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def scope_events(output, java, max_units):
    raw = subprocess.check_output([str(java.with_name("jfr.exe")), "print", "--json",
                                   "--events", SCOPE_EVENT, str(output / "frames.jfr")])
    (output / "glscope-verification-events.json").write_bytes(raw)
    scopes = [item["values"] for item in json.loads(raw)["recording"]["events"]
              if item["type"] == SCOPE_EVENT and item["values"]["slim"]]
    # The released Skia profile is min(GL_MAX_TEXTURE_IMAGE_UNITS, 32).
    # Verify mode snapshots its entire profile, not GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS.
    counts = {event["textureUnits"] for event in scopes}
    if (len(counts) != 1 or not 13 < next(iter(counts)) <= min(32, max_units)
            or any(not event["success"] for event in scopes)):
        raise ValueError(f"Missing successful all-profile verification scopes in {output}: {counts}")
    return len(scopes)


def attest_run(output, options, properties, chat_hash, candidate_sha256=None):
    argv = (output / "launch.args").read_text(encoding="utf-8").splitlines()
    for key, value in properties.items():
        prefix = f'"-D{key}='
        if [line for line in argv if line.startswith(prefix)] != [prefix + value + '"']:
            raise ValueError(f"Expected one explicit JVM argument for {key} in {output}")
    log = (output / "launcher.log").read_text(encoding="utf-8", errors="replace")
    fast_state = properties["atomlib.bridge.fastState"]
    expected_mask = "2047" if fast_state == "true" else "0"
    bridge = re.findall(r"ATOMCHAT_GL1201_BRIDGE route=(\w+) requested=(\w+) active=(\w+) last_fast_mask=(\d+)", log)
    if bridge != [(options.route, fast_state, fast_state, expected_mask)]:
        raise ValueError(f"Released AtomLib bridge path was not observed once in {output}: {bridge}")
    scope = re.findall(r"ATOMCHAT_GL1201_SCOPE units=(\d+) slim=(\w+) verify=(\w+) max_units=(\d+)", log)
    unit_text = str(options.scope_units)
    verify_text = str(options.verify_scope).lower()
    if len(scope) != 1 or scope[0][:3] != (unit_text, "true", verify_text):
        raise ValueError(f"Released AtomLib scope controls were not observed once in {output}: {scope}")
    max_units = int(scope[0][3])
    if options.scope_units and max_units <= 13:
        raise ValueError("No texture units were eligible for omission")
    path = output / "run.json"
    manifest = json.loads(path.read_text(encoding="utf-8"))
    library_sha256 = candidate_sha256 or LIBRARY_SHA256
    if (manifest["chat_sha256"] != chat_hash or manifest["atomlib_sha256"] != library_sha256
            or manifest["mods"].get(options.chat.name) != chat_hash
            or manifest["mods"].get(options.library.name) != library_sha256):
        raise ValueError(f"Launcher selected unexpected package bytes in {output}")
    if candidate_sha256:
        installed = output / "mods"
        if (digest(installed / options.chat.name) != chat_hash
                or digest(installed / options.library.name) != candidate_sha256):
            raise ValueError(f"Unexpected installed candidate bytes in {installed}")
    java_options = {key: os.environ.get(key) for key in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")}
    manifest.update(bridge_fast_state=fast_state == "true", gl1201_route=options.route,
                    glscope_units=options.scope_units, glscope_verify=options.verify_scope,
                    glscope_slim=True, glscope_max_units=max_units,
                    gl1201_launch_arguments_sha256=argument_digest(output),
                    gl1201_recording_settings_sha256=digest(output / "frames.jfc"),
                    gl1201_launcher_sha256=digest(options.runner),
                    gl1201_java_options_sha256=hashlib.sha256(
                        json.dumps(java_options, sort_keys=True).encode("utf-8")).hexdigest())
    if options.verify_scope:
        if "slim snapshot missed writes:" in log:
            raise ValueError(f"AtomLib GL-scope verification tripwire fired. See {output / 'launcher.log'}")
        manifest["glscope_verified_scopes"] = scope_events(output, options.java, max_units)
    path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")


def parse_args(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("label")
    parser.add_argument("--runner", type=Path, default=ROOT / "tools/run_r3_perf_replay.py",
                        help="main replay runner (initial source d4531968)")
    for name in ("profile", "java", "chat", "library", "fabric-api", "fixture"):
        parser.add_argument(f"--{name}", type=Path, required=True)
    parser.add_argument("--route", choices=("steady", "extended", "smoke"), default="steady")
    parser.add_argument("--fast-state", choices=("off", "on"), default="off",
                        help="passes the released AtomLib -Datomlib.bridge.fastState switch to this run")
    parser.add_argument("--scope-units", type=int, choices=(0, 12), default=0)
    parser.add_argument("--verify-scope", action="store_true",
                        help="separate extended verification of the production 12-unit tier")
    parser.add_argument("--scope-qualification", type=Path,
                        help="run.json from a clean extended --scope-units 12 --verify-scope run")
    parser.add_argument("--segments", action="store_true",
                        help="use production debug/JFR segments in a separate attribution run")
    parser.add_argument("--out", type=Path, default=ROOT / "build/r3-gl1201")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--validate-only", action="store_true", help="default: check files and launcher")
    mode.add_argument("--compile-only", action="store_true", help="compile the probe without starting a client")
    mode.add_argument("--launch", action="store_true", help="start the isolated client during the agreed window")
    options = parser.parse_args(argv)
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.label):
        parser.error("Use only ASCII letters, digits and hyphens in the run label")
    for key in ("runner", "profile", "java", "chat", "library", "fabric_api", "fixture"):
        setattr(options, key, getattr(options, key).resolve(strict=True))
    options.out = options.out.resolve()
    if not options.out.is_relative_to(ROOT / "build"):
        parser.error("Output must stay in this checkout's build directory")
    return options


def main(argv=None, *, candidate_sha256=None, extra_properties=None, recording_settings=None):
    options = parse_args(argv)
    manifest, game, version, chat_hash = validate_inputs(options, candidate_sha256)
    print(f"{version} sha256={chat_hash}", flush=True)
    source = "candidate" if candidate_sha256 else "release"
    print(f"Pinned AtomLib Fabric 1.20.1 0.8.2 {source} sha256={candidate_sha256 or LIBRARY_SHA256}", flush=True)
    runner = read_runner(options.runner)
    runner.ROOT = ROOT
    if (candidate_sha256 or options.fast_state == "on" or options.scope_units) and version != "1.0.0-Preview.r3":
        raise ValueError("The bridge experiments require the final Preview.r3 consumer")
    if options.verify_scope and (options.scope_units != 12 or options.route != "extended"
                                 or options.fast_state != "off" or options.segments):
        raise ValueError("--verify-scope requires extended route, units=12, fastState off and no --segments")
    if options.scope_units and options.fast_state == "on":
        raise ValueError("Isolate the texture-unit tier from the bridge fastState experiment")
    fast_state = str(options.fast_state == "on").lower()
    properties = {"atomlib.bridge.fastState": fast_state, "atomchat.replay.gl1201.route": options.route,
                  "atomlib.glscope.units": str(options.scope_units),
                  "atomlib.glscope.verify": str(options.verify_scope).lower(), "atomlib.glscope.slim": "true"}
    if extra_properties:
        if properties.keys() & extra_properties.keys():
            raise ValueError("The candidate cannot override existing replay properties")
        properties.update(extra_properties)
    for key in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"):
        ambient = os.environ.get(key, "")
        if any(re.search(rf"-D{re.escape(name)}(?:[=\s\"']|$)", ambient) for name in properties):
            raise ValueError(f"{key} already supplies a controlled replay property")
        if candidate_sha256 and "-XX:StartFlightRecording" in ambient:
            raise ValueError(f"{key} already supplies a flight recording configuration")
    append_jvm_properties(runner, properties)
    if options.launch and options.scope_units == 12 and not options.verify_scope:
        if options.scope_qualification is None or options.route != "extended" or options.segments:
            raise ValueError("Timing units=12 requires clean extended --verify-scope evidence and no diagnostics")
        qualified = json.loads(options.scope_qualification.read_text(encoding="utf-8"))
        matching = {"chat_sha256": chat_hash, "atomlib_sha256": LIBRARY_SHA256,
                    "profile_sha256": digest(options.profile / (options.profile.name + ".json")),
                    "client_sha256": digest(game), "fixture_sha256": runner.fixture_digest(options.fixture),
                    "java": str(options.java), "gl1201_route": "extended", "glscope_units": 12,
                    "glscope_verify": True, "glscope_slim": True, "bridge_fast_state": False}
        if any(qualified.get(key) != value for key, value in matching.items()) or not qualified.get("glscope_verified_scopes", 0):
            raise ValueError("Scope qualification does not match these released packages and the extended fixture")
    if options.compile_only:
        libraries = options.profile.parent.parent / "libraries"
        classpath = [path for dependency in manifest["libraries"] if runner.allowed(dependency.get("rules"))
                     if (path := runner.library_path(libraries, dependency)) is not None]
        classpath.extend((game, options.chat, options.library, options.fabric_api))
        output = options.out / (options.label + "-compile")
        output.mkdir(parents=True)
        jar = build_probe(runner, options.java, output, classpath, "1.20.1")
        print(f"{jar} sha256={digest(jar)}")
        return

    def legacy_probe(java, output, classpath, game_version, *_args, **_kwargs):
        return build_probe(runner, java, output, classpath, game_version)

    runner.build_probe = legacy_probe
    if recording_settings is not None:
        runner.JFC = recording_settings
    names = PHASE_EVENTS if options.segments else (SCOPE_EVENT,) if options.verify_scope else ()
    if names:
        if "</configuration>" not in runner.JFC:
            raise ValueError("The main runner lacks a supported JFR configuration")
        events = "".join(
            f'<event name="{name}"><setting name="enabled">true</setting></event>'
            for name in names
        )
        runner.JFC = runner.JFC.replace("</configuration>", events + "</configuration>", 1)

    args = [str(options.runner), options.label, "--profile", str(options.profile),
            "--java", str(options.java), "--chat", str(options.chat), "--library", str(options.library),
            "--extra-mod", str(options.fabric_api), "--fixture", str(options.fixture),
            "--config", str(SRC / "client-config.json"), "--out", str(options.out),
            "--legacy-smoke", "--backend", "opengl", "--width", "1280", "--height", "720",
            "--scale", "3", "--fps-limit", "260"]
    if options.segments:
        args.append("--debug")
    if not options.launch:
        args.append("--validate-only")
    original_argv = sys.argv
    try:
        sys.argv = args
        runner.main()
    finally:
        sys.argv = original_argv
    if options.launch:
        attest_run(options.out / options.label, options, properties, chat_hash, candidate_sha256)
    else:
        print(f"JVM bridge properties: {json.dumps(properties, sort_keys=True)}")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
