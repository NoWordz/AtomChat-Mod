#!/usr/bin/env python3
"""Qualify and stage a same-package OpenGL bridge ABBA without enabling diagnostics during timing."""
import argparse
from bisect import bisect_right
from collections import Counter, defaultdict
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
from xml.etree import ElementTree
import zipfile

sys.dont_write_bytecode = True

from run_r3_gl1201_abba import FINAL_NAME, REQUIRED, ROUTE, load_summary, validate_run
from run_r3_gl1201_replay import LIBRARY_SHA256, ROOT, argument_digest, digest, main as replay_main

INDEXED_CAPTURE = "indexed-capture"
INDEXED_PROPERTY = "atomlib.glscope.indexedTextureCapture"
BRIDGE_EVENT = "com.atomlib.GlBridgePass"
REPLAY_EVENT = "bench.AtomChatR3Replay"
LOSS_EVENT = "jdk.DataLoss"


SWITCHES = {
    "fast-state": ("bridge_fast_state", "atomlib.bridge.fastState", False, True),
    "units12": ("glscope_units", "atomlib.glscope.units", 0, 12),
    INDEXED_CAPTURE: ("glscope_indexed_capture", INDEXED_PROPERTY, False, True),
}
LAUNCH_DIGEST = "gl1201_launch_arguments_sha256"


def validate_candidate(path, expected_sha256):
    if not re.fullmatch("[0-9a-f]{64}", expected_sha256):
        raise ValueError("Pass the candidate artifact's SHA-256 as 64 hexadecimal characters")
    if expected_sha256 == LIBRARY_SHA256 or digest(path) != expected_sha256:
        raise ValueError(f"Expected distinct, explicitly pinned AtomLib candidate bytes at {path}")
    package = "com/atom/lib/client/render/"
    with zipfile.ZipFile(path) as archive:
        mod = json.loads(archive.read("fabric.mod.json"))
        if (mod.get("id"), mod.get("version"), mod.get("depends", {}).get("minecraft")) != (
            "atomlib", "0.8.2", "=1.20.1",
        ):
            raise ValueError(f"Expected an AtomLib Fabric 1.20.1 0.8.2 candidate at {path}")
        try:
            scope = archive.read(package + "GlStateScope.class")
            bridge = archive.read(package + "GlBridgeDiagnostics.class")
        except KeyError as error:
            raise ValueError(f"Candidate lacks indexed capture or its runtime witness at {path}") from error
    if INDEXED_PROPERTY.encode() not in scope or any(
        field not in bridge for field in (b"indexedTextureCapture", b"captureTextureUnits")
    ):
        raise ValueError(f"Candidate lacks indexed capture or its runtime witness at {path}")


def indexed_jfc(qualifying):
    events = [f'<event name="{LOSS_EVENT}"><setting name="enabled">true</setting></event>']
    if qualifying:
        events.append(f'<event name="{BRIDGE_EVENT}"><setting name="enabled">true</setting>'
                      '<setting name="threshold">0 ns</setting><setting name="stackTrace">false</setting></event>')
    return "\n".join((
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<configuration version="2.0" label="Fabric 1.20.1 indexed capture replay" provider="AtomChat">',
        *events,
        "</configuration>",
    ))


def indexed_evidence(events, qualifying):
    if any(event["type"] == LOSS_EVENT for event in events):
        raise ValueError("The indexed capture recording reports JFR data loss")
    bridges = [event["values"] for event in events if event["type"] == BRIDGE_EVENT]
    if not qualifying:
        if bridges:
            raise ValueError("Indexed capture timing recorded bridge instrumentation")
        return None

    windows = defaultdict(list)
    for event in events:
        row = event["values"]
        if event["type"] == REPLAY_EVENT and row["mode"] == "STEADY" and row["scope"] == "atomchat_layer":
            end = row["endedAt"]
            windows[row["eventThread"]["javaThreadId"]].append((end - row["elapsedNanos"], end))
    starts = {}
    for thread, intervals in windows.items():
        intervals.sort()
        if (any(start >= end for start, end in intervals)
                or any(left[1] > right[0] for left, right in zip(intervals, intervals[1:]))):
            raise ValueError("Invalid or overlapping steady panel windows")
        starts[thread] = [start for start, _ in intervals]

    covered = set()
    calls = Counter()
    for row in bridges:
        if row["fullState"] or row["recording"] or row["contextCreated"] or row["targetRebuilt"]:
            continue
        thread = row["eventThread"]["javaThreadId"]
        start = row["startedAtNanos"]
        index = bisect_right(starts.get(thread, ()), start) - 1
        if index < 0 or start >= windows[thread][index][1]:
            continue
        if (row.get("indexedTextureCapture") is not True or row.get("captureTextureUnits") != 32
                or row.get("success") is not True):
            raise ValueError("A steady production bridge pass did not use all 32 indexed texture units")
        covered.add((thread, index))
        calls[row["captureNativeCalls"]] += 1
    if len(covered) < 30:
        raise ValueError(f"Only {len(covered)} steady panel windows with actual indexed capture")
    return {"actual_indexed_capture": True, "capture_texture_units": 32,
            "steady_panel_windows": len(covered), "bridge_passes": sum(calls.values()),
            "capture_native_calls": dict(sorted(calls.items()))}


def verify_indexed_recording(path, qualifying):
    settings = ElementTree.parse(path / "frames.jfc").getroot()
    enabled = [event.get("name") for event in settings.findall("event")
               if event.findtext("setting[@name='enabled']") == "true"]
    expected = [LOSS_EVENT, REPLAY_EVENT, *([BRIDGE_EVENT] if qualifying else [])]
    if sorted(enabled) != sorted(expected):
        raise ValueError(f"Unexpected enabled JFR events in {path}")
    events = json.loads((path / "replay-events.json").read_text(encoding="utf-8"))["recording"]["events"]
    return indexed_evidence(events, qualifying)


def options_for(experiment, enabled, verify=False):
    return (["--fast-state", "on" if enabled and experiment == "fast-state" else "off",
             "--scope-units", "12" if experiment == "units12" and (enabled or verify) else "0"]
            + (["--verify-scope"] if verify else []))


def verify_setting(run, experiment, enabled, diagnostic):
    manifest = run["metadata"]
    expected_fast = experiment == "fast-state" and enabled
    expected_units = 12 if experiment == "units12" and (enabled or diagnostic) else 0
    if (manifest.get("bridge_fast_state"), manifest.get("glscope_units"), manifest.get("glscope_verify"),
            manifest.get("glscope_slim")) != (expected_fast, expected_units, diagnostic, True):
        raise ValueError(f"Wrong effective bridge inputs for {run['run']}")
    if diagnostic and manifest.get("glscope_verified_scopes", 0) <= 0:
        raise ValueError(f"No successful production verification scopes in {run['run']}")


def verify_inputs(a, b, excluded=()):
    first, second = (run["metadata"] for run in (a, b))
    keys = first.keys() | second.keys()
    changed = sorted(key for key in keys - set(excluded) if first.get(key) != second.get(key))
    if changed or a["actual_device"] != b["actual_device"]:
        raise ValueError(f"Inputs or actual GL device differ between {a['run']} and {b['run']}: {changed}")


def compare(a, b, experiment, root):
    field, property_name, off, on = SWITCHES[experiment]
    if a["metadata"].get(field) != off or b["metadata"].get(field) != on:
        raise ValueError(f"Expected baseline then candidate values for {field}")
    verify_inputs(a, b, (field, LAUNCH_DIGEST))
    normalized = [argument_digest(root / run["run"], property_name) for run in (a, b)]
    if normalized[0] != normalized[1]:
        raise ValueError(f"Actual JVM launch arguments differ beyond {property_name}")
    metrics = {}
    if a.get("metrics") and b.get("metrics"):
        for key in REQUIRED:
            old, new = a["metrics"][key], b["metrics"][key]
            reduction = (round((old["p95"] - new["p95"]) * 100 / old["p95"], 2) if old["p95"] else None)
            metrics[key] = {"a": old, "b": new, "p95_reduction_pct": reduction}
    return {"changed_property": property_name, "normalized_arguments_sha256": normalized[0], "metrics": metrics}


def validate_smoke(path, expected_chat):
    log = (path / "launcher.log").read_text(encoding="utf-8", errors="replace")
    devices = re.findall(r"ATOMCHAT_R3_DEVICE backend=OpenGL (name=.*? driver=[^\r\n]+)", log)
    if (len(devices) != 1 or "ATOMCHAT_GL1201_PHASE_REPLAY_COMPLETE" not in log
            or not re.search(r"ATOMCHAT_GL1201_PHASE COLD_OPEN panel=[1-9]\d*", log)
            or not re.search(r"ATOMCHAT_GL1201_VISIBLE_TEXT_ROWS [1-9]\d*", log)
            or not re.search(r"ATOMCHAT_GL1201_FRAMEBUFFER 1280x720 scale=3(?:\.0+)?(?:\s|$)", log)):
        raise ValueError(f"No complete production OpenGL panel smoke in {path}")
    manifest = json.loads((path / "run.json").read_text(encoding="utf-8"))
    if (manifest.get("gl1201_route") != "smoke" or manifest.get("chat_sha256") != expected_chat
            or manifest.get("atomlib_sha256") != LIBRARY_SHA256):
        raise ValueError(f"Unexpected production smoke inputs at {path}")
    return {"run": path.name, "metadata": manifest, "actual_device": devices[0]}


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--parent", required=True, type=Path)
    parser.add_argument("--inventory", required=True, type=Path)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--candidate", type=Path, help="internal AtomLib JAR for indexed-capture")
    parser.add_argument("--candidate-sha256", type=str.lower, help="SHA-256 from the candidate build receipt")
    parser.add_argument("--experiment", choices=SWITCHES, default="fast-state")
    parser.add_argument("--step", choices=("qualify", "first", "repeat"), default="qualify")
    parser.add_argument("--launch", action="store_true", help="start only this stage in the coordinated GPU slot")
    options = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.tag):
        parser.error("The run tag can contain only ASCII letters, digits and hyphens")
    if options.experiment == INDEXED_CAPTURE:
        if options.candidate is None or options.candidate_sha256 is None:
            parser.error("indexed-capture requires both --candidate and --candidate-sha256")
        options.candidate = options.candidate.resolve(strict=True)
    elif options.candidate is not None or options.candidate_sha256 is not None:
        parser.error("Candidate arguments are only accepted for indexed-capture")
    return options


def main():
    options = parse_args()
    parent = options.parent.resolve(strict=True)
    inventory = options.inventory.resolve(strict=True)
    pins = [row for row in json.loads(inventory.read_text(encoding="utf-8"))
            if row["target"] == "1.20.1-fabric"]
    if len(pins) != 1 or pins[0]["lib_082_sha256"] != LIBRARY_SHA256:
        raise ValueError("Expected the verified 1.20.1 Fabric AtomLib 0.8.2 inventory entry")
    pin = pins[0]
    smoke = inventory.parent / "smoke-gl-1201-fabric"
    final = parent / "build/r3-delivery-candidates/1.20.1-fabric" / FINAL_NAME
    chat_hash = digest(final)
    experiment = options.experiment
    indexed = experiment == INDEXED_CAPTURE
    root = ROOT / "build" / ("r3-gl1201-indexed" if indexed else "r3-gl1201-bridge") / options.tag
    common = ["--runner", str(parent / "tools/run_r3_perf_replay.py"), "--profile", pin["profile"],
              "--java", pin["java"], "--fabric-api", str(smoke / "mods/fabric-api-0.92.6+1.20.1.jar"),
              "--fixture", str(smoke / "saves/route-world"), "--out", str(root)]
    if indexed:
        validate_candidate(options.candidate, options.candidate_sha256)
        if options.candidate.name.casefold() == final.name.casefold():
            raise ValueError("The candidate AtomLib and final AtomChat need distinct JAR filenames")
    library_sha256 = options.candidate_sha256 if indexed else LIBRARY_SHA256
    library = options.candidate if indexed else Path(pin["lib_082"])
    frozen_library = root / "inputs" / library.name if indexed else library

    def invoke(label, chat, enabled, route, launch, diagnostic=False):
        args = [label, *common, "--chat", str(chat), "--route", route,
                "--library", str(frozen_library if launch else library),
                *options_for(experiment, enabled, diagnostic and not indexed), "--launch" if launch else "--validate-only"]
        if indexed:
            replay_main(args, candidate_sha256=library_sha256,
                        extra_properties={INDEXED_PROPERTY: str(enabled).lower()},
                        recording_settings=indexed_jfc(diagnostic))
        else:
            if launch and experiment == "units12" and enabled and not diagnostic:
                args += ["--scope-qualification", str(root / "verify12/run.json")]
            subprocess.run([sys.executable, "-B", str(ROUTE), *args], check=True)

    if not options.launch:
        invoke("baseline-inputs", final, False, "extended", False)
        invoke("candidate-inputs", final, True, "extended", False)
        if experiment == "units12" or indexed:
            invoke("verification-inputs", final, True, "extended", False, diagnostic=True)
        print(f"Final r3 sha256={chat_hash}; verified settings for {experiment}. No client started.")
        return

    snapshot = root / "inputs" / FINAL_NAME
    receipt_file = root / "bridge-abba.json"
    if options.step == "qualify":
        snapshot.parent.mkdir(parents=True)
        shutil.copyfile(final, snapshot)
        receipt = {"experiment": experiment, "chat_sha256": chat_hash, "runs": {}, "completed": []}
        if indexed:
            shutil.copyfile(library, frozen_library)
            receipt["candidate"] = {"source": str(library), "file": frozen_library.name, "sha256": library_sha256}
    else:
        receipt = json.loads(receipt_file.read_text(encoding="utf-8"))
        needed = ["qualify"] if options.step == "first" else ["qualify", "first"]
        if (receipt["experiment"], receipt["chat_sha256"], receipt["completed"]) != (experiment, chat_hash, needed):
            raise ValueError(f"Run classification, candidate, or prerequisite stages do not match {root}")
    if digest(snapshot) != chat_hash:
        raise ValueError("The frozen final r3 installer differs from the candidate")
    if indexed:
        candidate = receipt["candidate"]
        if (candidate["sha256"], candidate["file"]) != (library_sha256, frozen_library.name):
            raise ValueError("The candidate is different from the qualified artifact")
        validate_candidate(frozen_library, library_sha256)

    summary = load_summary(parent)
    jfr = Path(pin["java"]).with_name("jfr.exe")
    runs = receipt["runs"]

    def capture(label, enabled, route="extended", diagnostic=False):
        print(f"Serial {experiment} run: {label}", flush=True)
        invoke(label, snapshot, enabled, route, True, diagnostic)
        path = root / label
        if route == "smoke":
            run = validate_smoke(path, chat_hash)
        else:
            extras = (BRIDGE_EVENT, LOSS_EVENT) if indexed else ()
            run = validate_run(path, jfr, summary, chat_hash, library_sha256=library_sha256, extra_events=extras)
        verify_setting(run, experiment, enabled, diagnostic and not indexed)
        if indexed:
            proof = verify_indexed_recording(path, diagnostic)
            manifest = run["metadata"]
            manifest.update(glscope_indexed_capture=enabled, gl1201_indexed_jfr=diagnostic)
            if proof is not None:
                receipt["indexed_qualification"] = proof
            (path / "run.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
        runs[label] = run
        (path / "validated.json").write_text(json.dumps(run, indent=2) + "\n", encoding="utf-8")

    if options.step == "qualify":
        if experiment == "fast-state":
            capture("smoke-off", False, "smoke")
            capture("smoke-on", True, "smoke")
            receipt["smoke_attestation"] = compare(runs["smoke-off"], runs["smoke-on"], experiment, root)
        elif indexed:
            capture("verify-indexed", True, diagnostic=True)
        else:
            capture("verify12", True, diagnostic=True)
    else:
        qualification_label = {"fast-state": "smoke-off", "units12": "verify12", INDEXED_CAPTURE: "verify-indexed"}
        qualifier = runs[qualification_label[experiment]]
        if indexed and not receipt.get("indexed_qualification", {}).get("actual_indexed_capture"):
            raise ValueError("Missing production runtime proof for the candidate indexed path")
        sequence = (("a1", False), ("b1", True)) if options.step == "first" else (("b2", True), ("a2", False))
        for label, enabled in sequence:
            capture(label, enabled)
            # The verifier and timing have deliberately different JFR settings or route.
            # Installed artifacts, including the probe, must remain byte-identical.
            verify_inputs(qualifier, runs[label], (
                "gl1201_route", "bridge_fast_state", "glscope_units", "glscope_verify",
                "glscope_verified_scopes", "gl1201_recording_settings_sha256", LAUNCH_DIGEST,
                "glscope_indexed_capture", "gl1201_indexed_jfr",
            ))
        key_a, key_b = ("a1", "b1") if options.step == "first" else ("a2", "b2")
        receipt[options.step] = compare(runs[key_a], runs[key_b], experiment, root)
        if options.step == "repeat":
            verify_inputs(runs["a1"], runs["a2"])
            verify_inputs(runs["b1"], runs["b2"])

    receipt["completed"].append(options.step)
    receipt_file.write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    print(f"Completed {options.step}: {receipt_file}")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, ElementTree.ParseError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
