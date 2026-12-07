#!/usr/bin/env python3
"""Qualify and stage a same-package OpenGL bridge ABBA without enabling diagnostics during timing."""
import argparse
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys

sys.dont_write_bytecode = True

from run_r3_gl1201_abba import FINAL_NAME, REQUIRED, ROUTE, load_summary, validate_run
from run_r3_gl1201_replay import LIBRARY_SHA256, ROOT, argument_digest, digest


SWITCHES = {
    "fast-state": ("bridge_fast_state", "atomlib.bridge.fastState", False, True),
    "units12": ("glscope_units", "atomlib.glscope.units", 0, 12),
}
LAUNCH_DIGEST = "gl1201_launch_arguments_sha256"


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
    parser.add_argument("--experiment", choices=SWITCHES, default="fast-state")
    parser.add_argument("--step", choices=("qualify", "first", "repeat"), default="qualify")
    parser.add_argument("--launch", action="store_true", help="start only this stage in the coordinated GPU slot")
    options = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9-]*", options.tag):
        parser.error("The run tag can contain only ASCII letters, digits and hyphens")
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
    root = ROOT / "build/r3-gl1201-bridge" / options.tag
    common = ["--runner", str(parent / "tools/run_r3_perf_replay.py"), "--profile", pin["profile"],
              "--java", pin["java"], "--library", pin["lib_082"],
              "--fabric-api", str(smoke / "mods/fabric-api-0.92.6+1.20.1.jar"),
              "--fixture", str(smoke / "saves/route-world"), "--out", str(root)]
    experiment = options.experiment

    def invoke(label, chat, enabled, route, launch, diagnostic=False):
        args = [sys.executable, "-B", str(ROUTE), label, *common, "--chat", str(chat), "--route", route,
                *options_for(experiment, enabled, diagnostic), "--launch" if launch else "--validate-only"]
        if launch and experiment == "units12" and enabled and not diagnostic:
            args += ["--scope-qualification", str(root / "verify12/run.json")]
        subprocess.run(args, check=True)

    if not options.launch:
        invoke("baseline-inputs", final, False, "extended", False)
        invoke("candidate-inputs", final, True, "extended", False)
        if experiment == "units12":
            invoke("verification-inputs", final, True, "extended", False, diagnostic=True)
        print(f"Final r3 sha256={chat_hash}; verified settings for {experiment}. No client started.")
        return

    snapshot = root / "inputs" / FINAL_NAME
    receipt_file = root / "bridge-abba.json"
    if options.step == "qualify":
        snapshot.parent.mkdir(parents=True)
        shutil.copyfile(final, snapshot)
        receipt = {"experiment": experiment, "chat_sha256": chat_hash, "runs": {}, "completed": []}
    else:
        receipt = json.loads(receipt_file.read_text(encoding="utf-8"))
        needed = ["qualify"] if options.step == "first" else ["qualify", "first"]
        if (receipt["experiment"], receipt["chat_sha256"], receipt["completed"]) != (experiment, chat_hash, needed):
            raise ValueError(f"Run classification, candidate, or prerequisite stages do not match {root}")
    if digest(snapshot) != chat_hash:
        raise ValueError("The frozen final r3 installer differs from the candidate")

    summary = load_summary(parent)
    jfr = Path(pin["java"]).with_name("jfr.exe")
    runs = receipt["runs"]

    def capture(label, enabled, route="extended", diagnostic=False):
        print(f"Serial {experiment} run: {label}", flush=True)
        invoke(label, snapshot, enabled, route, True, diagnostic)
        path = root / label
        run = validate_smoke(path, chat_hash) if route == "smoke" else validate_run(path, jfr, summary, chat_hash)
        verify_setting(run, experiment, enabled, diagnostic)
        runs[label] = run
        (path / "validated.json").write_text(json.dumps(run, indent=2) + "\n", encoding="utf-8")

    if options.step == "qualify":
        if experiment == "fast-state":
            capture("smoke-off", False, "smoke")
            capture("smoke-on", True, "smoke")
            receipt["smoke_attestation"] = compare(runs["smoke-off"], runs["smoke-on"], experiment, root)
        else:
            capture("verify12", True, diagnostic=True)
    else:
        qualifier = runs["smoke-off" if experiment == "fast-state" else "verify12"]
        sequence = (("a1", False), ("b1", True)) if options.step == "first" else (("b2", True), ("a2", False))
        for label, enabled in sequence:
            capture(label, enabled)
            # The verifier and timing have deliberately different JFR settings or route.
            # Installed artifacts, including the probe, must remain byte-identical.
            verify_inputs(qualifier, runs[label], (
                "gl1201_route", "bridge_fast_state", "glscope_units", "glscope_verify",
                "glscope_verified_scopes", "gl1201_recording_settings_sha256", LAUNCH_DIGEST,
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
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error
