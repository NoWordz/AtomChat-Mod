"""Prepare/run the correctness-only Vulkan retained text HUD probe using the isolated replay launcher."""
import importlib.util
import json
from pathlib import Path, PurePosixPath
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
CHECKOUT = HERE.parents[3]
RUNS = CHECKOUT / "build/r3-vulkan-retained-text-hud/runs"
MIXINS = ("Driver", "Rows", "Shortcut", "Reservation", "Skija", "Backend", "Encoder", "Gui")
PORT_NAMES = {
    "com.mojang.blaze3d.GpuFormat": "com.mojang.renderpearl.api.GpuFormat",
    "com.mojang.blaze3d.buffers.GpuBuffer": "com.mojang.renderpearl.api.buffers.GpuBuffer",
    "com.mojang.blaze3d.systems.CommandEncoder": "com.mojang.renderpearl.api.commands.CommandEncoder",
    "com.mojang.blaze3d.textures.GpuTexture": "com.mojang.renderpearl.api.textures.GpuTexture",
    "com.mojang.blaze3d.vulkan.VulkanCommandEncoder": "com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder",
}


def build_probe(java, output, classpath, version, library, *_args, **_kwargs):
    if version not in {"26.2", "26.3"}:
        raise ValueError("The production Vulkan probe has bindings for Minecraft 26.2 and 26.3")
    classes = output / "probe-classes"
    classes.mkdir()
    generated = output / "probe-source"
    generated.mkdir()
    sources = []
    for source in sorted(HERE.glob("*.java")):
        text = source.read_text(encoding="utf-8")
        if version == "26.3":
            for old, new in PORT_NAMES.items():
                text = text.replace(old, new).replace(old.replace(".", "/"), new.replace(".", "/"))
        target = generated / source.name
        target.write_text(text, encoding="utf-8")
        sources.append(target)
    if len(sources) != 2:
        raise ValueError(f"Expected exactly two probe sources, found {sources}")
    with zipfile.ZipFile(library) as archive:
        required = {}
        for member in archive.namelist():
            entry = PurePosixPath(member)
            if entry.parent.as_posix() == "META-INF/jars":
                for prefix in ("skija-shared-", "types-"):
                    if entry.name.startswith(prefix):
                        if prefix in required:
                            raise ValueError(f"Ambiguous compile input {prefix}")
                        destination = output / entry.name
                        destination.write_bytes(archive.read(member))
                        required[prefix] = destination
        if len(required) != 2:
            raise ValueError("The installed AtomLib JAR lacks its Skija / types compile inputs")
    classpath.extend(required.values())
    args = output / "compile-probe.args"
    args.write_text("\n".join(map(launcher.jvm_arg, [
        "-proc:none", "-encoding", "UTF-8", "-cp", ";".join(map(str, classpath)),
        "-d", str(classes), *map(str, sources),
    ])), encoding="utf-8")
    subprocess.run([str(java.with_name("javac.exe")), "@" + str(args)], cwd=output, check=True)

    jar = output / "atomchat-vulkan-retained-text-hud.jar"
    with zipfile.ZipFile(jar, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        def add(name, contents):
            archive.writestr(zipfile.ZipInfo(name), contents, compress_type=zipfile.ZIP_DEFLATED)
        add("fabric.mod.json", json.dumps({
            "schemaVersion": 1, "id": "atomchat_vulkan_retained_text_hud", "version": "1.0",
            "environment": "client", "mixins": ["atomchat-vulkan-retained-text-hud.mixins.json"],
        }))
        add("atomchat-vulkan-retained-text-hud.mixins.json", json.dumps({
            "required": True, "package": "atomchatreplay.mixin", "compatibilityLevel": "JAVA_25",
            "injectors": {"defaultRequire": 1},
            "client": ["RetainedTextHudHooks$" + role for role in MIXINS],
        }))
        for path in sorted(classes.rglob("*.class")):
            add(path.relative_to(classes).as_posix(), path.read_bytes())
    return jar


def start():
    global launcher
    import argparse
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--launcher", type=Path, required=True, help="parent tools/run_r3_perf_replay.py")
    parser.add_argument("--compile-only", action="store_true", help="build the probe without launching Minecraft")
    parser.add_argument("--reservation-gate", action="store_true",
                        help="prove the early fallback for a new message and a known layout change")
    options, args = parser.parse_known_args()
    dimensions = argparse.ArgumentParser(add_help=False)
    for name in ("width", "height", "scale"):
        dimensions.add_argument("--" + name, type=int, required=True)
    size, _ = dimensions.parse_known_args(args)
    if min(size.width, size.height, size.scale) <= 0:
        parser.error("Require positive physical size and integer GUI scale")
    source = options.launcher.resolve(strict=True)
    sys.dont_write_bytecode = True
    sys.path.insert(0, str(source.parent))
    spec = importlib.util.spec_from_file_location("isolated_r3_launcher", source)
    launcher = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(launcher)
    launcher.ROOT = CHECKOUT
    original_args = launcher.args_for

    def args_for(manifest, scope, values):
        result = list(original_args(manifest, scope, values))
        if scope == "jvm":
            result.extend([
                "-Datomchat.experimental.vulkanShortcutRegion=false",
                "-Datomchat.experimental.vulkanRetainedShortcutInk=false",
                "-Datomchat.experimental.vulkanRetainedTextHud=false",
                f"-Datomchat.r3.retainedText.reservationGate={str(options.reservation_gate).lower()}",
                f"-Datomchat.r3.retainedText.width={size.width}",
                f"-Datomchat.r3.retainedText.height={size.height}",
                f"-Datomchat.r3.retainedText.scale={size.scale}",
            ])
        return result

    launcher.args_for = args_for
    def prepare_probe(*argv, **kwargs):
        jar = build_probe(*argv, **kwargs)
        if options.compile_only:
            print(jar)
            raise SystemExit(0)
        return jar

    launcher.build_probe = prepare_probe
    fixed = {"--modern-probe", "--probe", "--legacy-smoke", "--scratch-pixels", "--gpu-timestamps",
             "--out", "--config", "--backend", "--appearance-smoke", "--v098-fixture", "--v098-runtime",
             "--legacy-vulkan-blur", "--gpu-timestamps", "--submission-events", "--vulkan-submission-batch"}
    if any(arg.split("=", 1)[0] in fixed for arg in args):
        parser.error("Use only this correctness probe. The backend, config and output are fixed.")
    output = RUNS if not options.reservation_gate else CHECKOUT / "build/r3-vulkan-retained-text-hud-reservation-gate/pixels"
    sys.argv = [str(source), *args, "--modern-probe", "--backend", "vulkan",
                "--out", str(output), "--config", str(HERE / "fixture-config.json")]
    launcher.main()


if __name__ == "__main__":
    start()
