#!/usr/bin/env python3
"""Validate the final Fabric 1.20.1 inputs, then run extended A/A and r2/r3 ABBA serially."""
import argparse
from datetime import datetime, timezone
import importlib.util
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys

sys.dont_write_bytecode = True

from run_r3_gl1201_replay import LIBRARY_SHA256, ROOT, R2_SHA256, digest

ROUTE = ROOT / "tools/run_r3_gl1201_replay.py"
FINAL_NAME = "AtomChat-Fabric-1.20.1-v1.0.0-Preview.r3.jar"
PHASES = ("COLD_OPEN", "STEADY", "NAVIGATION", "EDITOR", "HUD", "HOT_OPEN")
REQUIRED = (
    "COLD_OPEN/settled_panel_after_key", "HOT_OPEN/settled_panel_after_key",
    "HOT_OPEN/opening_layers_per_frame", "EDITOR/editor_resize_layers_per_frame",
    *(f"{phase}/{scope}" for phase in ("STEADY", "NAVIGATION", "EDITOR", "HUD")
      for scope in ("atomchat_layers_per_frame", "game_tick_and_render", "frame_interval")),
)


def load_summary(parent):
    tools = parent / "tools"
    sys.path.insert(0, str(tools))
    source = tools / "summarize_r3_perf_replay.py"
    spec = importlib.util.spec_from_file_location("main_r3_summary", source)
    if spec is None or spec.loader is None:
        raise ValueError(f"Cannot import the main JFR summarizer at {source}")
    summary = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(summary)
    return summary


def validate_run(path, jfr, summary, chat_hash, *, library_sha256=LIBRARY_SHA256, extra_events=()):
    log = (path / "launcher.log").read_text(encoding="utf-8", errors="replace")
    phases = tuple(re.findall(r"ATOMCHAT_GL1201_PHASE (\w+)", log))
    if phases != PHASES or "ATOMCHAT_GL1201_PHASE_REPLAY_COMPLETE" not in log:
        raise ValueError(f"Incomplete extended route in {path}: {phases}")
    if not re.search(r"ATOMCHAT_GL1201_VISIBLE_TEXT_ROWS [1-9]\d*", log):
        raise ValueError(f"The text phase has no rendered rows in {path}")
    if not re.search(r"ATOMCHAT_GL1201_FRAMEBUFFER 1280x720 scale=3(?:\.0+)?(?:\s|$)", log):
        raise ValueError(f"Unexpected actual framebuffer or GUI scale in {path}")
    devices = re.findall(r"ATOMCHAT_R3_DEVICE backend=OpenGL (name=.*? driver=[^\r\n]+)", log)
    if len(devices) != 1:
        raise ValueError(f"Expected one actual OpenGL device in {path}")

    raw = subprocess.check_output([str(jfr), "print", "--json", "--events",
                                   ",".join(("bench.AtomChatR3Replay", *extra_events)), str(path / "frames.jfr")])
    (path / "replay-events.json").write_bytes(raw)
    result = summary.summarize(path, raw)
    manifest = result["metadata"]
    if (manifest["version"] != "1.20.1" or manifest["requested_backend"] != "opengl"
            or manifest["debug"] or manifest["gpu_timestamps"]
            or manifest["width"] != 1280 or manifest["height"] != 720 or manifest["scale"] != 3
            or manifest["atomlib_sha256"] != library_sha256 or manifest["chat_sha256"] != chat_hash):
        raise ValueError(f"Unexpected run inputs in {path}")
    metrics = result["metrics"]
    missing = [key for key in REQUIRED if not metrics.get(key, {}).get("n")]
    if missing:
        raise ValueError(f"Missing required JFR scopes in {path}: {', '.join(missing)}")
    return {**result, "actual_device": devices[0]}


def pair(before, after, summary):
    if (before["actual_device"] != after["actual_device"]
            or before["metadata"]["world_level_sha256"] != after["metadata"]["world_level_sha256"]):
        raise ValueError(f"Device or world changed between {before['run']} and {after['run']}")
    paired = summary.compare_pair(before, after)
    result = {}
    for key in REQUIRED:
        a = before["metrics"][key]
        b = after["metrics"][key]
        reduction = None if a["p95"] == 0 else round((a["p95"] - b["p95"]) * 100 / a["p95"], 2)
        result[key] = paired.get(key, {"a": a, "b": b, "p95_reduction_pct": reduction})
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--parent", type=Path, required=True, help="parent checkout with final delivery candidates")
    parser.add_argument("--inventory", type=Path, required=True, help="verified release-r2 inventory.json")
    parser.add_argument("--tag", default=datetime.now(timezone.utc).strftime("gl1201-%Y%m%d-%H%M%S"))
    parser.add_argument("--launch", action="store_true", help="explicitly start the six serial clients in the reserved slot")
    options = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.tag):
        parser.error("Use only ASCII letters, digits and hyphens in the tag")
    parent = options.parent.resolve(strict=True)
    inventory = options.inventory.resolve(strict=True)
    entries = json.loads(inventory.read_text(encoding="utf-8"))
    pins = [entry for entry in entries if entry["target"] == "1.20.1-fabric"]
    if len(pins) != 1:
        raise ValueError("Expected one verified Fabric 1.20.1 entry in the release inventory")
    pin = pins[0]
    if pin["published_r2_sha256"] != R2_SHA256 or pin["lib_082_sha256"] != LIBRARY_SHA256:
        raise ValueError("The inventory does not agree with the verified r2 and 0.8.2 pins")
    smoke = inventory.parent / "smoke-gl-1201-fabric"
    runner = parent / "tools/run_r3_perf_replay.py"
    r2 = Path(pin["comparison_r2"]).resolve(strict=True)
    final = parent / "build/r3-delivery-candidates/1.20.1-fabric" / FINAL_NAME
    output = ROOT / "build/r3-gl1201" / options.tag
    common = ["--runner", str(runner), "--profile", pin["profile"], "--java", pin["java"],
              "--library", pin["lib_082"], "--fabric-api", str(smoke / "mods/fabric-api-0.92.6+1.20.1.jar"),
              "--fixture", str(smoke / "saves/route-world"), "--route", "extended", "--out", str(output)]

    def invoke(label, chat, launch=False):
        subprocess.run([sys.executable, "-B", str(ROUTE), label, *common, "--chat", str(chat),
                        "--launch" if launch else "--validate-only"], check=True)

    invoke("r2-inputs", r2)
    if not final.is_file():
        raise FileNotFoundError(f"Final Fabric 1.20.1 delivery candidate is pending at {final}")
    invoke("r3-inputs", final)
    candidate_hash = digest(final)
    print(f"Final candidate {final} sha256={candidate_hash}", flush=True)
    if not options.launch:
        print("Input validation complete. Planned order: final/final, then r2/r3/r3/r2. No client started.")
        return

    output.mkdir(parents=True)
    snapshot_dir = output / "inputs"
    snapshot_dir.mkdir()
    snapshot = snapshot_dir / final.name
    shutil.copyfile(final, snapshot)
    if digest(snapshot) != candidate_hash:
        raise ValueError("The final candidate changed while it was being copied")
    summary = load_summary(parent)
    jfr = Path(pin["java"]).with_name("jfr.exe")
    if not jfr.is_file():
        raise FileNotFoundError(f"Cannot read run events without {jfr}")
    runs = {}

    def capture(label, chat, expected):
        print(f"Starting serial run {label}", flush=True)
        invoke(label, chat, launch=True)
        runs[label] = validate_run(output / label, jfr, summary, expected)
        if label != "sanity-1":
            pair(runs["sanity-1"], runs[label], summary)
        (output / label / "validated.json").write_text(json.dumps(runs[label], indent=2) + "\n", encoding="utf-8")

    capture("sanity-1", snapshot, candidate_hash)
    capture("sanity-2", snapshot, candidate_hash)
    print("Extended A/A route and input sanity passed. Starting r2/r3 ABBA.", flush=True)
    for label, chat, expected in (("a1", r2, R2_SHA256), ("b1", snapshot, candidate_hash),
                                  ("b2", snapshot, candidate_hash), ("a2", r2, R2_SHA256)):
        capture(label, chat, expected)
    receipt = {"final_candidate": str(final), "final_sha256": candidate_hash,
               "order": list(runs), "runs": runs,
               "paired_p95": {"sanity": pair(runs["sanity-1"], runs["sanity-2"], summary),
                              "a1_b1": pair(runs["a1"], runs["b1"], summary),
                              "a2_b2": pair(runs["a2"], runs["b2"], summary)}}
    report = output / "abba.json"
    report.write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print(f"Serial A/A and ABBA complete: {report}")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
