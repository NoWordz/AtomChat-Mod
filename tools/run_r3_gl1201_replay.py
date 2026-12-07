#!/usr/bin/env python3
"""Phase probe for the released Fabric 1.20.1 client and the matching AtomLib 0.8.2."""
import argparse
import hashlib
import importlib.util
import json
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


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def read_jar_json(jar, resource):
    with zipfile.ZipFile(jar) as archive:
        return json.loads(archive.read(resource))


def validate_inputs(options):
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
    if library_hash != LIBRARY_SHA256:
        raise ValueError(f"AtomLib SHA-256 {library_hash} differs from the pinned 1.20.1 Fabric 0.8.2 installer")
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


def build_probe(runner, java, output, classpath, version, extended):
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
        if extended:
            add("atomchat-gl1201-extended", b"")
        for compiled in sorted(classes.rglob("*.class")):
            add(compiled.relative_to(classes).as_posix(), compiled.read_bytes())
    return jar


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("label")
    parser.add_argument("--runner", type=Path, default=ROOT / "tools/run_r3_perf_replay.py",
                        help="main replay runner (initial source d4531968)")
    for name in ("profile", "java", "chat", "library", "fabric-api", "fixture"):
        parser.add_argument(f"--{name}", type=Path, required=True)
    parser.add_argument("--route", choices=("steady", "extended"), default="steady")
    parser.add_argument("--segments", action="store_true",
                        help="use production debug/JFR segments in a separate attribution run")
    parser.add_argument("--out", type=Path, default=ROOT / "build/r3-gl1201")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--validate-only", action="store_true", help="default: check files and launcher")
    mode.add_argument("--compile-only", action="store_true", help="compile the probe without starting a client")
    mode.add_argument("--launch", action="store_true", help="start the isolated client during the agreed window")
    options = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.label):
        parser.error("Use only ASCII letters, digits and hyphens in the run label")
    for key in ("runner", "profile", "java", "chat", "library", "fabric_api", "fixture"):
        setattr(options, key, getattr(options, key).resolve(strict=True))
    options.out = options.out.resolve()
    if not options.out.is_relative_to(ROOT / "build"):
        parser.error("Output must stay in this checkout's build directory")
    return options


def main():
    options = parse_args()
    manifest, game, version, chat_hash = validate_inputs(options)
    print(f"{version} sha256={chat_hash}", flush=True)
    print(f"Pinned AtomLib Fabric 1.20.1 0.8.2 sha256={LIBRARY_SHA256}", flush=True)
    runner = read_runner(options.runner)
    runner.ROOT = ROOT
    extended = options.route == "extended"
    if options.compile_only:
        libraries = options.profile.parent.parent / "libraries"
        classpath = [path for dependency in manifest["libraries"] if runner.allowed(dependency.get("rules"))
                     if (path := runner.library_path(libraries, dependency)) is not None]
        classpath.extend((game, options.chat, options.library, options.fabric_api))
        output = options.out / (options.label + "-compile")
        output.mkdir(parents=True)
        jar = build_probe(runner, options.java, output, classpath, "1.20.1", extended)
        print(f"{jar} sha256={digest(jar)}")
        return

    def legacy_probe(java, output, classpath, game_version, *_args, **_kwargs):
        return build_probe(runner, java, output, classpath, game_version, extended)

    runner.build_probe = legacy_probe
    if options.segments:
        if "</configuration>" not in runner.JFC:
            raise ValueError("The main runner lacks a supported JFR configuration")
        events = "".join(
            f'<event name="{name}"><setting name="enabled">true</setting></event>'
            for name in PHASE_EVENTS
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
    sys.argv = args
    runner.main()


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
