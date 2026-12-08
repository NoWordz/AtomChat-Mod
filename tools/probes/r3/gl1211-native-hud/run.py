"""Compile, optionally launch, and compare the production Fabric 1.21.1 native HUD probe."""
import argparse
import hashlib
import importlib.util
import json
from pathlib import Path
import re
import subprocess
import sys
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
BUILD = ROOT / "build/r3-native-chat-hud"
COMPLETE = "ATOMCHAT_NATIVE_CHAT_HUD_PIXELS_COMPLETE"
STAGES = ("steady-a1", "steady-b", "steady-a2", "repaint-first-b", "repaint-warm-b", "repaint-a")
EXPECTED_PASSES = (1, 0, 1, 1, 0, 1)
PAIRS = (("steady-a1", "steady-b"), ("steady-a1", "steady-a2"),
         ("repaint-a", "repaint-first-b"), ("repaint-a", "repaint-warm-b"))


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def pixel_diff(left, right, width):
    if left == right:
        return {"different_bytes": 0}
    count, first, first_delta, maximum = 0, None, 0, 0
    for index, (a, b) in enumerate(zip(left, right)):
        if a == b:
            continue
        delta = b - a
        if first is None:
            first = [index // 4 % width, index // 4 // width, "RGBA"[index % 4]]
            first_delta = delta
        count += 1
        maximum = max(maximum, abs(delta))
    return {"different_bytes": count, "first": first, "first_delta": first_delta, "maximum_delta": maximum}


def compare(run, width, height, gpu_ink=False, shared_atlas=False):
    stages, expected_passes, pairs = STAGES, EXPECTED_PASSES, PAIRS
    if gpu_ink:
        stages = STAGES[:3] + ("reposition-publish-b", "reposition-warm-b", "reposition-a",
                               "repaint-first-b", "repaint-publish-b", "repaint-warm-b", "repaint-a")
        expected_passes = (1, 0, 1, 1, 0, 1, 1, 1, 0, 1)
        pairs = PAIRS + (("reposition-a", "reposition-publish-b"), ("reposition-a", "reposition-warm-b"),
                         ("repaint-a", "repaint-publish-b"))
    report = {"viewport": [width, height], "gpu_ink": gpu_ink, "shared_atlas": shared_atlas,
              "passes": {}, "pixels": {}, "coverage_failures": []}
    log = (run / "launcher.log").read_text(encoding="utf-8", errors="replace")
    if COMPLETE not in log:
        raise ValueError("The isolated client did not complete the HUD route")
    markers = re.findall(r"ATOMCHAT_NATIVE_CHAT_HUD stage=(\S+) rows=(\d+) hud=(\d+) expected=(\d+)", log)
    report["native_trace"] = {
        label: {"supported": int(support), "prepared": int(prepare), "presented": int(present)}
        for label, support, prepare, present in re.findall(
            r"ATOMCHAT_NATIVE_HUD_TRACE stage=(\S+) supported=(-?\d+) prepared=(-?\d+) presented=(-?\d+)", log)
    }
    if tuple(item[0] for item in markers) != stages:
        raise ValueError(f"Incomplete or duplicate stage sequence: {markers}")
    inputs = {}
    passed = True
    if gpu_ink:
        totals = re.findall(r"ATOMCHAT_NATIVE_HUD_GPU_TOTAL gpu=(\w+) read_pixels=(\d+)", log)
        gpu_frames = re.findall(
            r"ATOMCHAT_NATIVE_HUD_GPU stage=(\S+) written=(\d+) reused=(\d+) (?:submits=(\d+) )?read_pixels=(\d+)", log
        )
        if tuple(frame[0] for frame in gpu_frames) != stages or len(totals) != 1:
            raise ValueError("Missing GPU ink producer or readback witness")
        report["gpu_totals"] = {"enabled": totals[0][0] == "true", "read_pixels": int(totals[0][1])}
        report["gpu_frames"] = {
            name: {"written": int(written), "reused": int(reused), "submits": int(submits) if submits else None,
                   "read_pixels": int(reads)}
            for name, written, reused, submits, reads in gpu_frames
        }
        if (totals != [("true", "0")] or any(int(frame[-1]) for frame in gpu_frames)
                or report["gpu_frames"]["repaint-publish-b"]["written"] <= 0
                or report["gpu_frames"]["reposition-publish-b"]["written"] != 0
                or report["gpu_frames"]["reposition-publish-b"]["reused"] <= 0):
            report["coverage_failures"].append("GPU-only writes or unchanged-row reuse were not observed")
        if shared_atlas and any(frame["submits"] != int(frame["written"] > 0) for frame in report["gpu_frames"].values()):
            report["coverage_failures"].append("Expected exactly one atlas submit for a write and none for reuse")
    for marker, wanted in zip(markers, expected_passes):
        label, rows, hud, expected = marker
        report["passes"][label] = {"rows": int(rows), "full_hud": int(hud), "expected": wanted}
        passed &= int(rows) == int(hud) == int(expected) == wanted
        if wanted == 0:
            trace = report["native_trace"].get(label)
            passed &= trace is not None and trace["supported"] == 1 and trace["presented"] == 1
        inputs[label] = {}
        for plane in ("host", "layer", "final"):
            data = (run / "native-hud-rgba" / label / (plane + ".rgba")).read_bytes()
            if len(data) != width * height * 4:
                raise ValueError(f"Unexpected RGBA byte count for {label} {plane}")
            inputs[label][plane] = data
        if inputs[label]["host"] == inputs[label]["layer"]:
            report["coverage_failures"].append(f"No changed pixels in production chat layer for {label}")
    if inputs["steady-a1"]["layer"] == inputs["repaint-a"]["layer"]:
        report["coverage_failures"].append("The repaint did not change the production layer")
    if gpu_ink and inputs["steady-a1"]["layer"] == inputs["reposition-a"]["layer"]:
        report["coverage_failures"].append("The controlled one-pixel translation did not change the production layer")
    for a, b in pairs:
        result = {plane: pixel_diff(inputs[a][plane], inputs[b][plane], width)
                  for plane in ("host", "layer", "final")}
        report["pixels"][f"{a}/{b}"] = result
        passed &= all(item["different_bytes"] == 0 for item in result.values())
    passed &= not report["coverage_failures"]
    report["passed"] = passed
    path = run / "comparison.json"
    path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(path)
    if not passed:
        raise ValueError("Raw RGBA or Skija pass count differs. See the comparison receipt.")


def build_probe(options, runner, profile, reference, library, java, api, *, timing=False):
    classpath = list(reference.glob(".fabric/remappedJars/*/client-intermediary.jar"))
    if len(classpath) != 1:
        raise ValueError("The archived game must provide one Fabric intermediary client")
    manifest = json.loads((profile / (profile.name + ".json")).read_text(encoding="utf-8-sig"))
    for dependency in manifest["libraries"]:
        if not runner.allowed(dependency.get("rules")):
            continue
        path = runner.library_path(profile.parents[1] / "libraries", dependency)
        if path is not None:
            classpath.append(path)
    classpath.extend((options.chat, library, api))
    output = BUILD / "probe" / options.tag
    classes = output / "classes"
    classes.mkdir(parents=True)
    if timing:
        sources = [HERE / name for name in ("NativeHudTiming.java", "NativeHudTimingHooks.java")]
        hooks = "NativeHudTimingHooks"
        roles = ("Driver", "Hud", "Rows", "Motion", "Native", "ReadPixels", "Skija")
        if options.gpu_ink:
            sources.append(HERE / "NativeHudTimingGpuHook.java")
    else:
        sources = [HERE / name for name in ("NativeHudHooks.java", "NativeHudPixels.java")]
        hooks = "NativeHudHooks"
        roles = ("Driver", "Hud", "Rows", "Native", "ReadPixels", "Skija")
    argv = output / "compile.args"
    argv.write_text("\n".join(map(runner.jvm_arg, [
        "-proc:none", "--release", "21", "-encoding", "UTF-8",
        "-cp", ";".join(map(str, classpath)), "-d", str(classes), *map(str, sources),
    ])), encoding="utf-8")
    subprocess.run([str(java.with_name("javac.exe")), "@" + str(argv)], cwd=output, check=True)
    jar = output / "native-chat-hud-probe.jar"
    with zipfile.ZipFile(jar, "w", compression=zipfile.ZIP_DEFLATED) as archive:
        def add(name, data):
            archive.writestr(zipfile.ZipInfo(name), data, compress_type=zipfile.ZIP_DEFLATED)
        add("fabric.mod.json", json.dumps({"schemaVersion": 1, "id": "atomchat_native_hud_probe", "version": "1.0",
                                         "environment": "client", "mixins": ["native-hud-probe.mixins.json"]}))
        clients = [hooks + "$" + role for role in roles]
        if timing and options.gpu_ink:
            clients.append("NativeHudTimingGpuHook")
        add("native-hud-probe.mixins.json", json.dumps({"required": True, "package": "atomchatreplay.mixin",
             "compatibilityLevel": "JAVA_21", "injectors": {"defaultRequire": 1}, "client": clients}))
        for path in sorted(classes.rglob("*.class")):
            add(path.relative_to(classes).as_posix(), path.read_bytes())
    print(f"Probe SHA-256 {digest(jar)} {jar}")
    return jar


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--parent", type=Path, required=True)
    parser.add_argument("--inventory", type=Path, required=True)
    parser.add_argument("--chat", type=Path, required=True)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--width", type=int, default=1279)
    parser.add_argument("--height", type=int, default=719)
    parser.add_argument("--gpu-ink", action="store_true", help="require GPU-only ink, zero readbacks and real row reuse")
    parser.add_argument("--shared-atlas", action="store_true", help="require one submit per atlas publication")
    parser.add_argument("--prepared-probe", type=Path, help="reuse the exact offline-compiled probe JAR")
    parser.add_argument("--probe-sha256", help="expected SHA-256 of --prepared-probe")
    parser.add_argument("--launch", action="store_true", help="start the isolated client after GPU allocation")
    options = parser.parse_args()
    if options.shared_atlas and not options.gpu_ink:
        parser.error("--shared-atlas requires --gpu-ink")
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.tag) or min(options.width, options.height) <= 0:
        parser.error("Expected a simple tag and a positive physical viewport")
    parent = options.parent.resolve(strict=True)
    options.chat = options.chat.resolve(strict=True)
    with zipfile.ZipFile(options.chat) as chat:
        if "com/atom/chat/render/NativeChatHud.class" not in chat.namelist():
            raise ValueError("The AtomChat installer is missing the native HUD candidate")
    chat_sha = digest(options.chat)
    print(f"AtomChat SHA-256 {chat_sha} {options.chat}")
    reference = parent / "build/r3-final-opengl-abba/a1"
    inventory = json.loads(options.inventory.read_text(encoding="utf-8"))
    pin, = [row for row in inventory if row["target"] == "1.21.1-fabric"]
    library = Path(pin["lib_082"]).resolve(strict=True)
    if digest(library) != pin["lib_082_sha256"]:
        raise ValueError("Released 1.21.1 Fabric AtomLib 0.8.2 byte mismatch")
    api, = (reference / "mods").glob("fabric-api-*.jar")
    profile, java = (Path(pin[key]).resolve(strict=True) for key in ("profile", "java"))
    source = parent / "tools/run_r3_perf_replay.py"
    sys.dont_write_bytecode = True
    sys.path.insert(0, str(source.parent))
    spec = importlib.util.spec_from_file_location("atomchat_hud_launcher", source)
    runner = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(runner)
    runner.ROOT = ROOT
    if options.prepared_probe is None:
        if options.probe_sha256 is not None:
            parser.error("--probe-sha256 requires --prepared-probe")
        jar = build_probe(options, runner, profile, reference, library, java, api)
    else:
        jar = options.prepared_probe.resolve(strict=True)
        if options.probe_sha256 is None or digest(jar) != options.probe_sha256:
            raise ValueError("The prepared correctness probe differs from its pinned SHA-256")
    if not options.launch:
        return
    original_args = runner.args_for

    def args_for(manifest, scope, values):
        yield from original_args(manifest, scope, values)
        if scope == "jvm":
            yield f"-Datomchat.nativeHud.width={options.width}"
            yield f"-Datomchat.nativeHud.height={options.height}"
            yield f"-Datomchat.experimental.nativeChatHudGpuInk={str(options.gpu_ink).lower()}"

    runner.args_for = args_for
    sys.argv = [str(source), options.tag, "--profile", str(profile), "--java", str(java),
                "--chat", str(options.chat), "--library", str(library), "--extra-mod", str(api),
                "--fixture", str(reference / "saves/route-world"), "--probe", str(jar),
                "--config", str(HERE / "fixture.json"), "--width", str(options.width), "--height", str(options.height),
                "--scale", "3", "--fps-limit", "60", "--backend", "opengl", "--timeout", "120",
                "--expect-marker", COMPLETE, "--out", str(BUILD / "runs")]
    runner.main()
    run = BUILD / "runs" / options.tag
    expected = {options.chat.name: chat_sha, library.name: pin["lib_082_sha256"], jar.name: digest(jar)}
    for name, sha256 in expected.items():
        if digest(run / "mods" / name) != sha256:
            raise ValueError(f"Unexpected installed bytes for {name}")
    (run / "native-chat-hud-inputs.json").write_text(json.dumps(expected, indent=2) + "\n", encoding="utf-8")
    compare(run, options.width, options.height, options.gpu_ink, options.shared_atlas)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
