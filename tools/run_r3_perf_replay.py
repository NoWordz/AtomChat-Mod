"""Launch an offline, isolated AtomChat production replay from installed Minecraft libraries."""

import argparse
import hashlib
import json
from types import SimpleNamespace
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import zipfile

from run_v098_perf_replay import JFC, ROOT, build_probe as build_v098_probe


COMPONENT_TIMING_JFC = """<?xml version="1.0" encoding="UTF-8"?>
<configuration version="2.0" label="AtomChat replay timings" provider="AtomChat">
  <event name="bench.AtomChatR3Replay">
    <setting name="enabled">true</setting>
    <setting name="stackTrace">false</setting>
  </event>
</configuration>
"""


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def fixture_digest(world):
    if world.is_file():
        return digest(world)
    identity = hashlib.sha256()
    for file in sorted(world.rglob("*")):
        if file.is_file() and file.name != "session.lock":
            identity.update(file.relative_to(world).as_posix().encode("utf-8") + b"\0")
            identity.update(bytes.fromhex(digest(file)))
    return identity.hexdigest()


def allowed(rules):
    if not rules:
        return True
    result = False
    for rule in rules:
        os_rule = rule.get("os", {})
        if any(feature != "has_quick_plays_support" or enabled is not True
               for feature, enabled in rule.get("features", {}).items()):
            continue
        if os_rule.get("name", "windows") != "windows" or os_rule.get("arch", "x86_64") not in {"x86_64", "amd64"}:
            continue
        if "version" in os_rule:
            import platform
            if not re.search(os_rule["version"], platform.version()):
                continue
        result = rule["action"] == "allow"
    return result


def library_path(libraries, library):
    group, artifact, version, *suffix = library["name"].split(":")
    classifier = "-" + suffix[0] if suffix else ""
    if classifier.startswith("-natives-windows-") and classifier != "-natives-windows-x86_64":
        return None
    fallback = f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}{classifier}.jar"
    relative = PurePosixPath(library.get("downloads", {}).get("artifact", {}).get("path", fallback))
    if relative.is_absolute() or ".." in relative.parts or ":" in str(relative):
        raise ValueError(f"Invalid library path for {library['name']}")
    path = libraries.joinpath(*relative.parts)
    if not path.is_file():
        raise FileNotFoundError(path)
    return path


def args_for(manifest, scope, values):
    def substitute(argument):
        return re.sub(r"\$\{([a-zA-Z0-9_]+)\}", lambda match: values[match[1]], argument)

    for argument in manifest["arguments"][scope]:
        if isinstance(argument, str):
            yield substitute(argument)
        elif allowed(argument["rules"]):
            entries = argument["value"]
            for value in entries if isinstance(entries, list) else (entries,):
                yield substitute(value)


def jvm_arg(value):
    return '"' + value.replace("\\", "/").replace('"', '\\"') + '"'


def native_classpath(paths, natives):
    for path in paths:
        if "-natives-windows" not in path.name:
            continue
        with zipfile.ZipFile(path) as archive:
            for member in archive.namelist():
                if member.lower().endswith(".dll"):
                    dest = natives / PurePosixPath(member).name
                    data = archive.read(member)
                    if dest.exists() and dest.read_bytes() != data:
                        raise ValueError(f"Conflicting native libraries for {dest.name}")
                    dest.write_bytes(data)


def build_probe(java, output, classpath, version, library, scratch_pixels, legacy, appearance_smoke, command_focus_smoke,
                markdown_smoke=False):
    classes = output / "probe-classes"
    classes.mkdir()
    probe_source = "legacy" if legacy else "modern"
    sources = sorted(path for path in (ROOT / "tools/probes/r3" / probe_source).glob("*.java")
                     if (scratch_pixels or path.name != "VulkanScratchPixels.java")
                     and (appearance_smoke or path.name != "AppearanceSmoke.java")
                     and (command_focus_smoke or path.name != "CommandFocusSmoke.java")
                     and (markdown_smoke or path.name != "MarkdownSmoke.java"))
    if legacy and version == "26.1.2":
        source, = sources
        named = source.read_text(encoding="utf-8")
        for old, new in {
            "net.minecraft.class_310": "net.minecraft.client.Minecraft",
            "net.minecraft.class_437": "net.minecraft.client.gui.screens.Screen",
            "method_1523": "runTick", "method_1507": "setScreen", "method_1592": "stop",
            "field_1724": "player", "field_1687": "level", "field_1755": "screen",
        }.items():
            named = named.replace(old, new)
        compatible = output / source.name
        compatible.write_text(named, encoding="utf-8")
        sources = [compatible]
    if not legacy:
        with zipfile.ZipFile(library) as archive:
            for member in archive.namelist():
                path = PurePosixPath(member)
                if path.parent.as_posix() == "META-INF/jars" and path.name.startswith(("skija-shared-", "types-")):
                    dependency = output / path.name
                    dependency.write_bytes(archive.read(member))
                    classpath.append(dependency)
    if version == "26.3":
        port_replacements = {
            "ReplayLayerTiming.java": ("com.mojang.blaze3d.textures.GpuTextureView",
                                       "com.mojang.renderpearl.api.textures.GpuTextureView"),
            "ReplayGpuTimer.java": ("com.mojang.blaze3d.systems.GpuQueryPool",
                                    "com.mojang.renderpearl.api.commands.GpuQueryPool"),
        }
        for index, source in enumerate(sources):
            replacement = port_replacements.get(source.name)
            if replacement:
                compatible = output / source.name
                compatible.write_text(source.read_text(encoding="utf-8").replace(*replacement), encoding="utf-8")
                sources[index] = compatible
    compile_args = output / "compile-probe.args"
    compile_args.write_text("\n".join(map(jvm_arg, [
        "-proc:none", "-encoding", "UTF-8", "-cp", ";".join(map(str, classpath)), "-d", str(classes),
        *map(str, sources),
    ])), encoding="utf-8")
    subprocess.run([str(java.with_name("javac.exe")), "@" + str(compile_args)], cwd=output, check=True)
    jar = output / "atomchat-r3-replay.jar"
    mixins = ["LegacyPanelSmoke"] if legacy else ["ReplayDriver", "ReplayLayerTiming", "ReplayOpenTiming"]
    compatibility = "JAVA_17" if version == "1.20.1" else "JAVA_21" if legacy else "JAVA_25"
    with zipfile.ZipFile(jar, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        def add(name, contents):
            entry = zipfile.ZipInfo(name)
            archive.writestr(entry, contents, compress_type=zipfile.ZIP_DEFLATED)
        add("fabric.mod.json", json.dumps({
            "schemaVersion": 1, "id": "atomchat_r3_replay", "version": "1.0", "environment": "client",
            "mixins": ["atomchat-r3-replay.mixins.json"],
        }))
        add("atomchat-r3-replay.mixins.json", json.dumps({
            "required": True, "package": "atomchatreplay.mixin", "compatibilityLevel": compatibility,
            "client": mixins, "injectors": {"defaultRequire": 1},
        }))
        for compiled in sorted(classes.rglob("*.class")):
            add(compiled.relative_to(classes).as_posix(), compiled.read_bytes())
    return jar


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("label")
    cli.add_argument("--profile", type=Path, required=True)
    cli.add_argument("--java", type=Path, required=True)
    cli.add_argument("--chat", type=Path, required=True)
    cli.add_argument("--library", type=Path, required=True)
    cli.add_argument("--extra-mod", type=Path, action="append", default=[])
    probe = cli.add_mutually_exclusive_group()
    probe.add_argument("--probe", type=Path)
    probe.add_argument("--modern-probe", action="store_true")
    probe.add_argument("--v098-fixture", type=Path, help="rebuild the 1.21.1 driver from the existing CCB replay fixture")
    cli.add_argument("--v098-runtime", action="store_true", help="run a supplied --probe using the 1.21.1 v098 replay settings")
    cli.add_argument("--gl-bindings-probe", action="store_true", help="test independent OpenGL read and draw bindings")
    probe.add_argument("--legacy-smoke", action="store_true", help="open the real panel on Fabric OpenGL")
    cli.add_argument("--gpu-timestamps", action="store_true", help="sample GPU layer time separately from the CPU baseline")
    cli.add_argument("--legacy-vulkan-blur", action="store_true", help="use fresh blur scratch surfaces for attribution")
    cli.add_argument("--scratch-pixels", action="store_true", help="compare fresh and reused Vulkan blur surfaces")
    smoke = cli.add_mutually_exclusive_group()
    smoke.add_argument("--appearance-smoke", action="store_true", help="exercise and capture the new appearance controls")
    smoke.add_argument("--command-focus-smoke", action="store_true", help="verify typing after a blank click dismisses slash suggestions")
    smoke.add_argument("--markdown-smoke", action="store_true", help="toggle Markdown and capture the chat panel and HUD")
    route = cli.add_mutually_exclusive_group()
    route.add_argument("--editor-only", action="store_true", help="repeat the continuous editor input route")
    route.add_argument("--hud-only", action="store_true", help="repeat the gameplay HUD route after warming the world")
    cli.add_argument("--vulkan-submission-batch", action="store_true", help="enable experimental AtomLib batching when available")
    cli.add_argument("--vulkan-shortcut-region", action="store_true", help="enable experimental Vulkan shortcut bounds when available")
    cli.add_argument("--vulkan-shared-backdrop", action="store_true", help="enable experimental Vulkan world capture reuse when available")
    cli.add_argument("--vulkan-borrowed-backdrop", action="store_true", help="sample copied world RGB within the blur submission")
    cli.add_argument("--component-timing-only", action="store_true", help="record only the production replay timing event")
    cli.add_argument("--submission-events", action="store_true", help="record AtomLib Vulkan GUI batch diagnostics")
    cli.add_argument("--debug", action="store_true", help="record the production heavyweight diagnostics")
    cli.add_argument("--probe-loads-world", action="store_true", help="let a supplied legacy probe open the world")
    cli.add_argument("--expect-marker", help="require this completion line from a supplied replay probe")
    cli.add_argument("--startup-only", action="store_true", help="run just the in-world probe smoke check")
    cli.add_argument("--fixture", type=Path, required=True, help="a local world directory or a synthetic level.dat")
    cli.add_argument("--config", type=Path, help="a synthetic AtomChat client configuration")
    cli.add_argument("--backend", choices=("opengl", "vulkan"), required=True)
    cli.add_argument("--out", type=Path, default=ROOT / "build/r3-perf")
    cli.add_argument("--timeout", type=int, default=150)
    cli.add_argument("--width", type=int, default=1280)
    cli.add_argument("--height", type=int, default=720)
    cli.add_argument("--scale", type=int, default=3)
    cli.add_argument("--fps-limit", type=int, choices=range(10, 261, 10), default=260)
    cli.add_argument("--validate-only", action="store_true")
    args = cli.parse_args()

    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9-]*", args.label):
        cli.error("Label must contain ASCII letters, digits or hyphens")
    output = (args.out / args.label).resolve()
    if not output.is_relative_to(ROOT / "build"):
        cli.error("Replay output must be under this checkout's build directory")

    profile = args.profile.resolve(strict=True)
    minecraft = profile.parent.parent
    manifest = json.loads((profile / f"{profile.name}.json").read_text(encoding="utf-8-sig"))
    game = profile / f"{profile.name}.jar"
    if not game.is_file():
        raise FileNotFoundError(game)
    libraries = minecraft / "libraries"
    classpath = [path for lib in manifest["libraries"] if allowed(lib.get("rules"))
                 if (path := library_path(libraries, lib)) is not None]
    classpath.append(game)
    mods = [args.chat, args.library, *args.extra_mod]
    if args.probe is not None:
        mods.append(args.probe)
    mods = [mod.resolve(strict=True) for mod in mods]
    java = args.java.resolve(strict=True)
    fixture = args.fixture.resolve(strict=True)
    assets = minecraft / "assets"
    with zipfile.ZipFile(game) as client:
        version = json.loads(client.read("version.json"))["id"]
    index = manifest["assetIndex"]["id"]
    if not (assets / "indexes" / f"{index}.json").is_file():
        raise FileNotFoundError(f"Asset index {index} under {assets}")
    if args.gl_bindings_probe and args.v098_fixture is None:
        cli.error("The split framebuffer probe requires --v098-fixture")
    v098_route = args.v098_fixture is not None or args.v098_runtime
    if args.v098_runtime and args.probe is None:
        cli.error("The v098 runtime route needs a supplied --probe")
    if v098_route:
        if version != "1.21.1" or "KnotClient" not in manifest["mainClass"]:
            cli.error("The v098 route requires Fabric 1.21.1")
        args.probe_loads_world = True
        args.expect_marker = args.expect_marker or (
            "ATOMCHAT_GL_BINDINGS_RESTORED" if args.gl_bindings_probe else "STEADY_PROBE_COMPLETE")
    if args.legacy_smoke and (version not in {"1.20.1", "1.21.1", "26.1.2"} or "KnotClient" not in manifest["mainClass"]):
        cli.error("The OpenGL panel probe requires a supported Fabric client")
    if args.scratch_pixels and (args.backend != "vulkan" or not args.modern_probe):
        cli.error("The scratch pixel check needs the modern Vulkan probe")
    smoke_route = args.appearance_smoke or args.command_focus_smoke or args.markdown_smoke
    if smoke_route and not args.modern_probe:
        cli.error("The smoke routes require the modern probe")
    if (args.editor_only or args.hud_only) and (not args.modern_probe or smoke_route or args.startup_only):
        cli.error("The editor-only and HUD-only routes require the modern probe without another short route")
    if args.vulkan_submission_batch and args.backend != "vulkan":
        cli.error("The submission batch is a Vulkan experiment")
    if args.vulkan_shortcut_region and args.backend != "vulkan":
        cli.error("The shortcut region is a Vulkan experiment")
    if args.vulkan_shared_backdrop and args.backend != "vulkan":
        cli.error("Vulkan world capture reuse requires the Vulkan backend")
    if args.vulkan_borrowed_backdrop and args.backend != "vulkan":
        cli.error("Vulkan borrowed backdrop requires the Vulkan backend")
    if args.component_timing_only and (not args.modern_probe or args.submission_events or args.debug):
        cli.error("Component-only timing requires the modern probe without submission or debug diagnostics")
    if args.submission_events and not args.vulkan_submission_batch:
        cli.error("Submission diagnostics require the Vulkan submission batch")
    if args.backend == "vulkan" and version not in {"26.2", "26.3"}:
        cli.error("Select an installed 26.2 or 26.3 profile for Vulkan")

    natives = output / "natives"
    values = {
        "natives_directory": str(natives), "launcher_name": "AtomChatReplay", "launcher_version": "1",
        "classpath": ";".join(map(str, classpath)), "classpath_separator": ";",
        "library_directory": str(libraries), "primary_jar_name": game.name,
        "auth_player_name": "AtomChatReplay", "version_name": manifest["id"], "game_directory": str(output),
        "assets_root": str(assets), "assets_index_name": index, "auth_access_token": "0",
        "auth_uuid": "00112233445566778899aabbccddeeff", "clientid": "0", "auth_xuid": "0",
        "user_type": "legacy", "version_type": "isolated-replay", "quickPlaySingleplayer": "route-world",
        "quickPlayPath": str(output / "quick-play.json"),
    }
    jvm = list(args_for(manifest, "jvm", values))
    launch = list(args_for(manifest, "game", values))
    if args.probe_loads_world and "--quickPlaySingleplayer" in launch:
        offset = launch.index("--quickPlaySingleplayer")
        del launch[offset:offset + 2]
    if "--quickPlaySingleplayer" not in launch and not args.probe_loads_world:
        launch.extend(["--quickPlaySingleplayer", "route-world"])
    launch.extend(["--width", str(args.width), "--height", str(args.height)])
    if version in {"26.2", "26.3"}:
        launch.extend(["--graphicsBackend", args.backend])
    jvm += ["-Xms1G", "-Xmx3G", "-Djava.awt.headless=true", "-Dfile.encoding=UTF-8",
            f"-Djava.io.tmpdir={output / 'tmp'}", f"-Duser.home={output / 'home'}",
            f"-Datomchat.r3.replay.backend={args.backend}",
            f"-Datomchat.r3.replay.startupOnly={str(args.startup_only).lower()}",
            f"-Datomchat.r3.replay.scratchPixels={str(args.scratch_pixels).lower()}",
            f"-Datomchat.r3.replay.appearanceSmoke={str(args.appearance_smoke).lower()}",
            f"-Datomchat.r3.replay.commandFocusSmoke={str(args.command_focus_smoke).lower()}",
            f"-Datomchat.r3.replay.markdownSmoke={str(args.markdown_smoke).lower()}",
            f"-Datomchat.r3.replay.editorOnly={str(args.editor_only).lower()}",
            f"-Datomchat.r3.replay.hudOnly={str(args.hud_only).lower()}",
            f"-Datomchat.experimental.vulkanSubmissionBatch={str(args.vulkan_submission_batch).lower()}",
            f"-Datomchat.experimental.vulkanShortcutRegion={str(args.vulkan_shortcut_region).lower()}",
            f"-Datomchat.r3.replay.gpuTimestamps={str(args.gpu_timestamps).lower()}",
            f"-Datomchat.replay.legacyVulkanBlur={str(args.legacy_vulkan_blur).lower()}"]
    jvm += [f"-Datomchat.experimental.vulkanSharedBackdrop={str(args.vulkan_shared_backdrop).lower()}",
            f"-Datomchat.experimental.vulkanBorrowedBackdrop={str(args.vulkan_borrowed_backdrop).lower()}"]
    if v098_route:
        jvm += ["-Dsteady.reverse=true", "-Datomchat.replay.measurePanel=true"]
    if args.legacy_smoke:
        screen = ("com.atom.chat.screen.AtomChatScreen" if version == "1.20.1"
                  else "net.minecraft.client.gui.screen.AtomChatScreen")
        jvm.append(f"-Datomchat.r3.replay.legacyScreen={screen}")
    if args.validate_only:
        print(f"{version} {manifest['mainClass']} with {len(classpath)} resolved JARs")
        return

    output.mkdir(parents=True)
    for directory in ("tmp", "home", "mods", "config/atomchat", "atomchat/client", "natives"):
        (output / directory).mkdir(parents=True)
    if args.v098_fixture is not None:
        legacy = args.v098_fixture.resolve(strict=True)
        shutil.copyfile(args.chat, output / "atomchat-reference.jar")
        mods.append(build_v098_probe(SimpleNamespace(fixture=legacy / "full"), java.parent, output,
                                    legacy / "continuous-final-a", args.library, False, False,
                                    gl_bindings_probe=args.gl_bindings_probe))
    if args.modern_probe or args.legacy_smoke:
        mods.append(build_probe(java, output, [*classpath, *mods], version, args.library, args.scratch_pixels,
                               args.legacy_smoke, args.appearance_smoke, args.command_focus_smoke, args.markdown_smoke))
    native_classpath(classpath, natives)
    for mod in mods:
        shutil.copyfile(mod, output / "mods" / mod.name)
    world = output / "saves/route-world"
    if fixture.is_dir():
        shutil.copytree(fixture, world, ignore=shutil.ignore_patterns("session.lock"))
    else:
        world.mkdir(parents=True)
        shutil.copyfile(fixture, world / "level.dat")
    configuration = json.loads(args.config.read_text(encoding="utf-8-sig")) if args.config else {}
    configuration.update(debug=args.debug, chatHudEnabled=True, chatHudTimedExit=False, chatHistoryEnabled=False,
                         diagnosticMeasureOnly=False, graphicsQuality="BALANCED")
    if args.appearance_smoke:
        configuration.update(animationEnabled=False, halfScreenMode=False, panelWidthAutomatic=False,
                             panelHeightAutomatic=False, panelWidth=660, panelHeight=390,
                             panelPositionCustom=True, panelPositionX=.5, panelPositionY=.5,
                             uiScale=1, contentScale=1, contentWidthFraction=.2)
    if args.markdown_smoke:
        configuration.update(animationEnabled=False, halfScreenMode=False, panelWidthAutomatic=False,
                             panelHeightAutomatic=False, panelWidth=520, panelHeight=470,
                             panelPositionCustom=True, panelPositionX=.5, panelPositionY=.5,
                             uiScale=1, contentScale=1)
    settings_config = output / "config/atomchat/atomchat-client.json"
    settings_config.write_text(json.dumps(configuration, sort_keys=True), encoding="utf-8")
    (output / "atomchat/client/onboarding.json").write_text(
        '{"schema":1,"promptChoice":"dismissed"}', encoding="utf-8",
    )
    (output / "options.txt").write_text(
        f'preferredGraphicsBackend:"{args.backend}"\n'
        f"enableVsync:false\nmaxFps:{args.fps_limit}\nguiScale:{args.scale}\nrenderDistance:5\nsimulationDistance:5\n"
        'pauseOnLostFocus:false\nautoJump:false\nbobView:false\nrenderClouds:"false"\n'
        "soundCategory_music:0.0\nsoundCategory_master:0.0\nskipMultiplayerWarning:true\n",
        encoding="utf-8",
    )
    (output / "run.json").write_text(json.dumps({
        "version": version, "mainClass": manifest["mainClass"], "requested_backend": args.backend,
        "editor_only": args.editor_only,
        "hud_only": args.hud_only,
        "appearance_smoke": args.appearance_smoke,
        "command_focus_smoke": args.command_focus_smoke,
        "markdown_smoke": args.markdown_smoke,
        "vulkan_submission_batch": args.vulkan_submission_batch,
        "vulkan_shortcut_region": args.vulkan_shortcut_region,
        "vulkan_shared_backdrop": args.vulkan_shared_backdrop,
        "vulkan_borrowed_backdrop": args.vulkan_borrowed_backdrop,
        "component_timing_only": args.component_timing_only,
        "submission_events": args.submission_events,
        "java": str(java), "debug": args.debug, "gpu_timestamps": args.gpu_timestamps, "legacy_vulkan_blur": args.legacy_vulkan_blur, "width": args.width, "height": args.height, "scale": args.scale, "fps_limit": args.fps_limit,
        "fixture_sha256": fixture_digest(fixture),
        "config_sha256": digest(settings_config),
        "chat_sha256": digest(args.chat),
        "atomlib_sha256": digest(args.library),
        "world_level_sha256": digest(fixture / "level.dat" if fixture.is_dir() else fixture),
        "profile_sha256": digest(profile / f"{profile.name}.json"),
        "client_sha256": digest(game),
        "mods": {p.name: digest(p) for p in mods},
    }, indent=2) + "\n", encoding="utf-8")
    settings = output / "frames.jfc"
    event_names = ["bench.AtomChatR3Replay"]
    if args.submission_events:
        event_names.append("com.atomlib.VulkanGuiBatch")
    events = "".join(f'<event name="{name}"><setting name="enabled">true</setting></event>'
                     for name in event_names)
    recording = COMPONENT_TIMING_JFC if args.component_timing_only else JFC.replace("</configuration>", events + "</configuration>")
    settings.write_text(recording, encoding="utf-8")
    jvm.append(f"-XX:StartFlightRecording=settings={settings},filename={output / 'frames.jfr'},dumponexit=true,maxsize=128m")
    command = output / "launch.args"
    command.write_text("\n".join(map(jvm_arg, [*jvm, manifest["mainClass"], *launch])), encoding="utf-8")
    with (output / "launcher.log").open("wb") as log:
        try:
            result = subprocess.run([str(java), "@" + str(command)], cwd=output, stdout=log, stderr=subprocess.STDOUT,
                                    timeout=args.timeout, creationflags=subprocess.CREATE_NO_WINDOW)
        except subprocess.TimeoutExpired:
            raise SystemExit(f"Replay timed out. See {output / 'launcher.log'}") from None
    marker = "ATOMCHAT_R3_REPLAY_COMPLETE" if args.modern_probe or args.legacy_smoke else args.expect_marker
    if marker and marker.encode("utf-8") not in (output / "launcher.log").read_bytes():
        raise SystemExit(f"Replay completion marker missing. See {output / 'launcher.log'}")
    if result.returncode != 0:
        raise SystemExit(f"Replay failed ({result.returncode}). See {output / 'launcher.log'}")


if __name__ == "__main__":
    main()
