"""One short off/on pair of the real Fabric 1.21.1 chat HUD, with production entry animations."""
import argparse
import csv
import hashlib
import importlib.util
import json
from math import ceil
import os
from pathlib import Path
import re
import sys
import zipfile

sys.dont_write_bytecode = True

from run import BUILD, HERE, ROOT, build_probe, digest

PROPERTY = "atomchat.experimental.nativeChatHud"
PROVED_CHAT = "6d99a2c68f3cbc5e0a41351729c41a5d334a29cf194d988e4bc388a0efb21d8f"
PROVED_GPU_CHAT = "0c33cfe997b773d452c36ff53d0b5ade833b58e4203e123e457d5ce5345c92d9"
MARKER = "ATOMCHAT_NATIVE_HUD_TIMING_COMPLETE"
ARRIVALS = set(range(1, 8))
WINDOW = 250_000_000
FIELDS = {"rows": "rows_ns", "hud": "hud_ns", "game": "game_ns", "interval": "interval_ns"}


def p95(rows):
    metrics = {}
    for key, field in FIELDS.items():
        samples = sorted(frame[field] for frame in rows if frame[field] > 0)
        metrics[key] = {"n": len(samples), "ms": round(samples[ceil(.95 * len(samples)) - 1] / 1e6, 6)} if samples else None
    return metrics


def profile_frames(frames, enabled, gpu_ink=False):
    visible = [frame for frame in frames if frame["painted"] > 0]
    if len(visible) < 100 or any(frame["animation"] != 1 for frame in visible):
        raise ValueError("Missing production HUD frames with the original entry animation enabled")
    hits = sum(frame["hits"] for frame in visible)
    if any(frame["hits"] not in (0, 1) or (frame["hits"] and frame["row_skija"] != 0)
           or (not frame["hits"] and frame["row_skija"] != 1)
           or frame["hud_skija"] != frame["row_skija"] for frame in visible):
        raise ValueError("Native and Skija row counts do not match the painted route")
    native_frames = [frame for frame in visible if frame["hits"]]
    if enabled:
        if (not native_frames or any(not (f["opportunity"] and f["supported"] and f["checks"] and f["hud_skija"] == 0)
                                    for f in native_frames)):
            raise ValueError("No verified native HUD hit, or a native hit still opened Skija")
    elif hits or any(frame["checks"] or frame["supported"] or frame["preparations"] for frame in visible):
        raise ValueError("The baseline reached the experimental path")

    injections = {f["arrival"] for f in visible if f["animated_entry"]}
    if injections != ARRIVALS:
        raise ValueError(f"Unexpected animated arrivals: {sorted(injections)}")
    available = [f for f in visible if f["opportunity"]]
    changing = [f for f in visible if 0 <= f["arrival_age_ns"] < WINDOW and not f["opportunity"]]
    arrival = [f for f in visible if 0 <= f["arrival_age_ns"] < WINDOW]
    steady = [f for f in available if f["arrival_age_ns"] < 0 or f["arrival_age_ns"] >= WINDOW]
    if not changing or not steady:
        raise ValueError("Missing both settled opportunities and in-motion HUD frames")
    gpu_writes = sum(f.get("gpu_written", 0) for f in visible)
    gpu_reuse = sum(f.get("gpu_reused", 0) for f in visible)
    gpu_submits = sum(f.get("gpu_submits", 0) for f in visible)
    read_pixels = sum(f.get("read_pixels", 0) for f in frames)
    published = [f for f in visible if f.get("gpu_written", 0) or f.get("gpu_reused", 0)]
    if gpu_ink and (read_pixels or any(f["preparations"] for f in visible) or
                    (enabled and not gpu_writes) or (not enabled and published)):
        raise ValueError("Expected GPU-only row publication and no CPU ink staging or readbacks")
    if gpu_ink and any(f.get("gpu_submits") != int(f["gpu_written"] > 0) for f in frames):
        raise ValueError("Atlas writes must share one submit per frame, with none for reuse")
    return {
        "frames": len(frames), "painted": len(visible), "opportunities": len(available), "native_hits": hits,
        "native_checks": sum(f["checks"] for f in visible), "supported_checks": sum(f["supported"] for f in visible),
        "atlas_prepare_calls": sum(f["preparations"] for f in visible),
        "gpu_writes": gpu_writes, "gpu_reuses": gpu_reuse, "gpu_submits": gpu_submits,
        "gpu_publication_frames": len(published),
        "measured_read_pixels": read_pixels,
        "row_skija_passes": sum(f["row_skija"] for f in visible), "full_hud_skija_passes": sum(f["hud_skija"] for f in visible),
        "animated_arrivals": sorted(injections), "moving_frames": len(changing),
        "p95": {"all": p95(visible), "settled": p95(steady), "arrival_250ms": p95(arrival),
                "moving": p95(changing), "gpu_publication": p95(published)},
    }


def arguments_hash(path, enabled):
    lines = (path / "launch.args").read_text(encoding="utf-8").splitlines()
    prefix = f'"-D{PROPERTY}'
    expected = f'{prefix}={str(enabled).lower()}"'
    switches = [line for line in lines if line == f'{prefix}"' or line.startswith(f'{prefix}=')]
    if switches != [expected]:
        raise ValueError(f"Expected one explicit native HUD switch in {path}")
    canonical = "\n".join("<native-hud-switch>" if line == expected else
                          line.replace(path.resolve().as_posix(), "<run>") for line in lines)
    return hashlib.sha256(canonical.encode()).hexdigest()


def inspect_run(path, enabled, artifacts, gpu_ink):
    log = (path / "launcher.log").read_text(encoding="utf-8", errors="replace")
    modes = re.findall(rf"{MARKER} native=(\w+) arrivals=(\d+) frames=(\d+)", log)
    devices = re.findall(r"ATOMCHAT_NATIVE_HUD_DEVICE ([^\r\n]+)", log)
    if len(devices) != 1 or len(modes) != 1 or modes[0][:2] != (str(enabled).lower(), "7"):
        raise ValueError(f"Unexpected actual HUD route, mode, or device in {path}")
    gpu = re.findall(r"ATOMCHAT_NATIVE_HUD_TIMING_GPU gpu=(\w+) read_pixels=(\d+)", log)
    if gpu_ink and gpu != [("true", "0")]:
        raise ValueError(f"Expected actual GPU-only mode with no Image.readPixels calls, including warm-up, in {path}")
    for name, sha in artifacts.items():
        if digest(path / "mods" / name) != sha:
            raise ValueError(f"Unexpected installed {name} in {path}")
    metadata = json.loads((path / "run.json").read_text(encoding="utf-8"))
    cfg = json.loads((path / "config/atomchat/atomchat-client.json").read_text(encoding="utf-8"))
    if not (cfg["animationEnabled"] and cfg["messageEntryAnimation"]) or cfg["debug"]:
        raise ValueError(f"Wrong HUD animation or diagnostics configuration in {path}")
    with (path / "native-hud-frames.csv").open(encoding="utf-8", newline="") as source:
        frames = [{key: int(value) for key, value in row.items()} for row in csv.DictReader(source)]
    if len(frames) != int(modes[0][2]):
        raise ValueError(f"Frame receipt mismatch in {path}")
    return {"enabled": enabled, "actual_device": devices[0], "normalized_arguments_sha256": arguments_hash(path, enabled),
            "recording_sha256": digest(path / "frames.jfc"), "inputs": metadata,
            "total_read_pixels": int(gpu[0][1]) if gpu else None, **profile_frames(frames, enabled, gpu_ink)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--parent", required=True, type=Path)
    parser.add_argument("--inventory", required=True, type=Path)
    parser.add_argument("--chat", required=True, type=Path)
    parser.add_argument("--chat-sha256")
    parser.add_argument("--gpu-ink", action="store_true", help="keep GPU-only ink fixed across the timing pair")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--reverse", action="store_true", help="start on, then off")
    parser.add_argument("--probe", type=Path, help="reuse the exact probe JAR from a verified first pair")
    parser.add_argument("--probe-sha256", help="expected SHA-256 of --probe")
    parser.add_argument("--launch", action="store_true", help="run the serial off/on pair after GPU handoff")
    options = parser.parse_args()
    options.chat_sha256 = options.chat_sha256 or (PROVED_GPU_CHAT if options.gpu_ink else PROVED_CHAT)
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.tag):
        parser.error("Use an ASCII run tag")
    for name in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS"):
        if PROPERTY in os.environ.get(name, "") or "StartFlightRecording" in os.environ.get(name, ""):
            raise ValueError(f"Remove the ambient HUD or recording override in {name}")

    parent = options.parent.resolve(strict=True)
    reference = parent / "build/r3-final-opengl-abba/a1"
    options.chat = options.chat.resolve(strict=True)
    if digest(options.chat) != options.chat_sha256:
        raise ValueError("The AtomChat installer does not match the requested candidate SHA-256")
    with zipfile.ZipFile(options.chat) as chat:
        chat.getinfo("com/atom/chat/render/NativeChatHud.class")
    pins = json.loads(options.inventory.read_text(encoding="utf-8"))
    pin, = [row for row in pins if row["target"] == "1.21.1-fabric"]
    library = Path(pin["lib_082"]).resolve(strict=True)
    if digest(library) != pin["lib_082_sha256"]:
        raise ValueError("Released 1.21.1 Fabric AtomLib 0.8.2 byte mismatch")
    api, = (reference / "mods").glob("fabric-api-*.jar")
    profile, java = (Path(pin[key]).resolve(strict=True) for key in ("profile", "java"))
    source = parent / "tools/run_r3_perf_replay.py"
    sys.path.insert(0, str(source.parent))
    spec = importlib.util.spec_from_file_location("native_hud_timing_launcher", source)
    runner = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(runner)
    runner.ROOT = ROOT
    runner.JFC = """<?xml version="1.0" encoding="UTF-8"?>
<configuration version="2.0" label="Native HUD timing" provider="AtomChat"></configuration>
"""
    if options.probe is None:
        if options.probe_sha256 is not None:
            parser.error("--probe-sha256 requires --probe")
        jar = build_probe(options, runner, profile, reference, library, java, api, timing=True)
    else:
        jar = options.probe.resolve(strict=True)
        if options.probe_sha256 is None or digest(jar) != options.probe_sha256:
            raise ValueError("The supplied timing probe does not match the verified probe SHA-256")
    artifacts = {options.chat.name: options.chat_sha256, library.name: pin["lib_082_sha256"],
                 api.name: digest(api), jar.name: digest(jar)}
    root = BUILD / "timing" / options.tag
    original = runner.args_for
    enabled = False
    label = ""
    planned_jvm = {}

    def args_for(manifest, scope, values):
        args = list(original(manifest, scope, values))
        if scope == "jvm":
            flag = f"-D{PROPERTY}={str(enabled).lower()}"
            if any(arg == f"-D{PROPERTY}" or arg.startswith(f"-D{PROPERTY}=") for arg in args):
                raise ValueError("The shared launcher already supplies the experimental flag")
            args.extend((flag, f"-Datomchat.experimental.nativeChatHudGpuInk={str(options.gpu_ink).lower()}",
                         "-Datomchat.nativeHud.width=1279", "-Datomchat.nativeHud.height=719"))
            directory = (root / label).resolve().as_posix()
            planned_jvm[label] = [
                "<native-hud-switch>" if arg == flag else runner.jvm_arg(arg).replace(directory, "<run>")
                for arg in args
            ]
        return args

    runner.args_for = args_for
    results = {}
    order = ("on", "off") if options.reverse else ("off", "on")
    for label in order:
        enabled = label == "on"
        sys.argv = [str(source), label, "--profile", str(profile), "--java", str(java),
                    "--chat", str(options.chat), "--library", str(library), "--extra-mod", str(api),
                    "--fixture", str(reference / "saves/route-world"), "--probe", str(jar),
                    "--config", str(HERE / "timing-fixture.json"), "--width", "1279", "--height", "719",
                    "--scale", "3", "--fps-limit", "260", "--backend", "opengl", "--timeout", "120",
                    "--expect-marker", MARKER, "--out", str(root)]
        if not options.launch:
            sys.argv.append("--validate-only")
        print(f"Checking {PROPERTY}={str(enabled).lower()}", flush=True)
        runner.main()
        if options.launch:
            results[label] = inspect_run(root / label, enabled, artifacts, options.gpu_ink)

    if planned_jvm.get("off") is None or planned_jvm["off"] != planned_jvm.get("on"):
        raise ValueError("The planned JVM profiles differ beyond the native HUD flag")
    if not options.launch:
        print("Both profiles validated with equivalent JVM inputs. No client started.")
        return
    for key in ("actual_device", "normalized_arguments_sha256", "recording_sha256", "inputs"):
        if results["off"][key] != results["on"][key]:
            raise ValueError(f"Unexpected difference in paired {key}")
    result = root / "pair.json"
    changes = {}
    for cohort, off in results["off"]["p95"].items():
        on = results["on"]["p95"][cohort]
        changes[cohort] = {
            scope: round((on[scope]["ms"] / off[scope]["ms"] - 1) * 100, 2)
            if off[scope] and off[scope]["ms"] and on[scope] else None
            for scope in FIELDS
        }
    result.write_text(json.dumps({"order": order, "gpu_ink": options.gpu_ink, "artifacts": artifacts, "runs": results,
                                 "p95_change_pct": changes}, indent=2) + "\n", encoding="utf-8")
    print(result)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, KeyError, zipfile.BadZipFile) as error:
        raise SystemExit(str(error)) from error
