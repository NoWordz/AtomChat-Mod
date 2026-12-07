"""Export per-run p50/p95/p99 from a production r3 replay JFR."""

import argparse
from collections import defaultdict
import json
from pathlib import Path
import subprocess

from summarize_v098_perf_replay import stats


PAIR_KEYS = ("version", "profile_sha256", "client_sha256", "fixture_sha256", "config_sha256",
             "atomlib_sha256", "java", "width", "height", "scale", "requested_backend", "debug", "gpu_timestamps")
PRIMARY_PATHS = (
    "COLD_OPEN/settled_panel_after_key", "HOT_OPEN/settled_panel_after_key",
    "NAVIGATION/atomchat_layers_per_frame", "STEADY/atomchat_layers_per_frame",
    "MEDIA/atomchat_layers_per_frame", "HUD/atomchat_layers_per_frame", "EDITOR/atomchat_layers_per_frame",
)


def compare_pair(before, after):
    a, b = before["metadata"], after["metadata"]
    differ = [key for key in PAIR_KEYS if a.get(key) is None or b.get(key) is None or a[key] != b[key]]
    def matched_inputs(run):
        return {name: value for name, value in run["mods"].items() if value != run["chat_sha256"]}
    if "chat_sha256" in a and "chat_sha256" in b and matched_inputs(a) != matched_inputs(b):
        differ.append("non-AtomChat mods")
    if differ:
        raise ValueError(f"These runs do not have matched inputs: {', '.join(differ)}")
    comparison = {}
    for scope in PRIMARY_PATHS:
        old, new = before["metrics"].get(scope), after["metrics"].get(scope)
        if not old or not new:
            comparison[scope] = {"missing": [run["run"] for run in (before, after) if scope not in run["metrics"]]}
            continue
        gain = None if not old["p95"] else round((old["p95"] - new["p95"]) * 100 / old["p95"], 2)
        comparison[scope] = {"a": old, "b": new, "p95_reduction_pct": gain}
    return comparison


def summarize(run, raw):
    samples = defaultdict(list)
    pending_layer_nanos = 0
    for event in json.loads(raw)["recording"]["events"]:
        fields = event["values"]
        if event["type"] == "bench.AtomChatR3Replay":
            mode, scope = fields["mode"], fields["scope"]
            elapsed = fields["elapsedNanos"]
            samples[(mode, scope)].append(elapsed / 1e6)
            if scope == "atomchat_layer":
                pending_layer_nanos += elapsed
            elif scope == "game_tick_and_render" and pending_layer_nanos:
                samples[(mode, "atomchat_layers_per_frame")].append(pending_layer_nanos / 1e6)
                pending_layer_nanos = 0
    return {
        "run": run.name,
        "metadata": json.loads((run / "run.json").read_text(encoding="utf-8")),
        "metrics": {f"{mode}/{scope}": stats(values, "ms") for (mode, scope), values in sorted(samples.items())},
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runs", type=Path, nargs="+")
    parser.add_argument("--jfr", type=Path, required=True)
    parser.add_argument("--out", type=Path)
    parser.add_argument("--compare-pair", action="store_true", help="compare two matched runs in baseline/candidate order")
    args = parser.parse_args()
    results = []
    for run in args.runs:
        raw = subprocess.check_output([
            str(args.jfr), "print", "--json", "--events",
            "bench.AtomChatR3Replay,com.atomchat.UiFrame,com.atomchat.PanelSegments,"
            "com.atomchat.ScreenLifecycle,com.atomchat.Navigation", str(run / "frames.jfr"),
        ])
        (run / "replay-events.json").write_bytes(raw)
        results.append(summarize(run, raw))
    if args.compare_pair:
        if len(results) != 2:
            parser.error("--compare-pair requires two runs in baseline/candidate order")
        try:
            paired = compare_pair(*results)
        except ValueError as failure:
            parser.error(str(failure))
        results = {"runs": results, "paired_p95": paired}
    summary = json.dumps(results, ensure_ascii=False, indent=2) + "\n"
    if args.out is None:
        print(summary, end="")
    else:
        args.out.write_text(summary, encoding="utf-8")


if __name__ == "__main__":
    main()
