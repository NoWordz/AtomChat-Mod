"""Export per-run p50/p95/p99 from a production r3 replay JFR."""

import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import subprocess

from summarize_v098_perf_replay import stats


PAIR_KEYS = ("version", "profile_sha256", "client_sha256", "fixture_sha256", "config_sha256",
             "atomlib_sha256", "java", "width", "height", "scale", "fps_limit", "requested_backend", "debug", "gpu_timestamps")
PRIMARY_PATHS = (
    "COLD_OPEN/settled_panel_after_key", "HOT_OPEN/opening_layers_per_frame", "HOT_OPEN/settled_panel_after_key",
    "NAVIGATION/atomchat_layers_per_frame", "STEADY/atomchat_layers_per_frame",
    "MEDIA/atomchat_layers_per_frame", "HUD/atomchat_layers_per_frame", "EDITOR/atomchat_layers_per_frame",
    "EDITOR/editor_drag_layers_per_frame", "EDITOR/editor_move_layers_per_frame", "EDITOR/editor_resize_layers_per_frame",
)


ATTRIBUTION_TRIALS = (
    ("off-1", False, False), ("shared-1", False, True), ("combined-1", True, True), ("batch-1", True, False),
    ("batch-2", True, False), ("combined-2", True, True), ("shared-2", False, True), ("off-2", False, False),
)


def compare_vulkan_attribution(runs):
    """Report the five p95 contrasts and interaction for each mirrored block."""
    if len(runs) != len(ATTRIBUTION_TRIALS):
        raise ValueError("Vulkan attribution requires the eight runs in launch order")
    reference = runs[0]["metadata"]
    if (reference.get("requested_backend") != "vulkan" or reference.get("component_timing_only") is not True
            or any(reference.get(field) is not False for field in ("debug", "gpu_timestamps", "submission_events"))):
        raise ValueError("Vulkan attribution requires Vulkan component-only recording")
    for field in ("chat_sha256", "atomlib_sha256", "fixture_sha256", "mods"):
        if not reference.get(field):
            raise ValueError(f"Vulkan attribution requires a recorded {field}")
    switches = ("vulkan_submission_batch", "vulkan_shared_backdrop")
    for run, (label, batch, shared) in zip(runs, ATTRIBUTION_TRIALS):
        metadata = run["metadata"]
        if run["run"] != label or metadata.get(switches[0]) is not batch or metadata.get(switches[1]) is not shared:
            raise ValueError(f"{label}: expected submission batch {batch}, shared capture {shared}")
        changed = sorted(key for key in (reference.keys() | metadata.keys()) - set(switches)
                         if key not in reference or key not in metadata or reference[key] != metadata[key])
        if changed:
            raise ValueError(f"{label}: changed experiment inputs: {', '.join(changed)}")

    def reduction(old, new):
        return {"p95_reduction_ms": round(old - new, 3),
                "p95_reduction_pct": None if not old else round((old - new) * 100 / old, 2)}

    blocks = []
    for block in (runs[:4], runs[4:]):
        phases = {}
        for scope in PRIMARY_PATHS:
            missing = [run["run"] for run in block if scope not in run["metrics"]]
            if missing:
                phases[scope] = {"missing": missing}
                continue
            arms = {run["run"].rsplit("-", 1)[0]: run["metrics"][scope] for run in block}
            off, shared, batch, combined = (arms[mode]["p95"] for mode in ("off", "shared", "batch", "combined"))
            phases[scope] = {
                "arms": arms,
                "shared_off_batch": reduction(off, shared),
                "shared_on_batch": reduction(batch, combined),
                "batch_off_shared": reduction(off, batch),
                "batch_on_shared": reduction(shared, combined),
                "combined_vs_off": reduction(off, combined),
                "interaction_ms": round((batch - combined) - (off - shared), 3),
            }
        blocks.append(phases)
    return blocks


def compare_pair(before, after, library_only=False, submission_only=False, shared_backdrop_only=False,
                 borrowed_backdrop_only=False, shortcut_region_only=False):
    defaults = {"vulkan_submission_batch": False, "vulkan_shared_backdrop": False,
                "vulkan_borrowed_backdrop": False, "vulkan_shortcut_region": False, "component_timing_only": False}
    a, b = ({**defaults, **run["metadata"]} for run in (before, after))
    changing = "chat_sha256"
    if library_only:
        changing = "atomlib_sha256"
    if submission_only:
        changing = "vulkan_submission_batch"
    if shared_backdrop_only:
        changing = "vulkan_shared_backdrop"
    if borrowed_backdrop_only:
        changing = "vulkan_borrowed_backdrop"
    if shortcut_region_only:
        changing = "vulkan_shortcut_region"
    fixed = tuple(key for key in (*PAIR_KEYS, "chat_sha256", *defaults) if key != changing)
    differ = [key for key in fixed if a.get(key) is None or b.get(key) is None or a[key] != b[key]]
    if a.get("editor_only", False) != b.get("editor_only", False):
        differ.append("editor_only")
    if a.get("hud_only", False) != b.get("hud_only", False):
        differ.append("hud_only")
    if a.get("submission_events", False) != b.get("submission_events", False):
        differ.append("submission_events")

    def matched_inputs(run):
        if submission_only or shared_backdrop_only or borrowed_backdrop_only or shortcut_region_only:
            return run["mods"]
        return {name: value for name, value in run["mods"].items() if value != run[changing]}

    if changing not in a or changing not in b:
        raise ValueError(f"Both runs must record {changing}")
    if library_only and a[changing] == b[changing]:
        raise ValueError("A library comparison requires two distinct library artifacts")
    if submission_only and (a[changing] is not False or b[changing] is not True):
        raise ValueError("A submission comparison requires disabled then enabled")
    if shortcut_region_only and (a[changing] is not False or b[changing] is not True):
        raise ValueError("A shortcut region comparison requires disabled then enabled")
    if shared_backdrop_only and (before["metadata"].get(changing) is not False or b[changing] is not True):
        raise ValueError("A shared backdrop comparison requires explicitly recorded disabled then enabled")
    if borrowed_backdrop_only and (before["metadata"].get(changing) is not False or b[changing] is not True):
        raise ValueError("A borrowed backdrop comparison requires explicitly recorded disabled then enabled")
    if matched_inputs(a) != matched_inputs(b):
        differ.append("mods other than the selected comparison variable")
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
    events = json.loads(raw)["recording"]["events"]
    replay = [event["values"] for event in events
              if event["type"] == "bench.AtomChatR3Replay"]
    batch_keys = ("acquiredSurfaces", "flushedSurfaces", "skijaSubmitCalls",
                  "successfulSkijaSubmits", "returnedSurfaces", "completed")
    batches = Counter(tuple(event["values"][key] for key in batch_keys)
                      for event in events if event["type"] == "com.atomlib.VulkanGuiBatch")
    opening_windows = defaultdict(list)
    for fields in replay:
        if fields["scope"] == "settled_panel_after_key":
            end = fields["endedAt"]
            opening_windows[fields["mode"]].append((end - fields["elapsedNanos"], end))
    pending_layer_nanos = 0
    active_drag_scope = None
    active_drag_nanos = 0
    for fields in replay:
        mode, scope = fields["mode"], fields["scope"]
        elapsed = fields["elapsedNanos"]
        samples[(mode, scope)].append(elapsed / 1e6)
        if scope == "atomchat_layer":
            pending_layer_nanos += elapsed
        elif scope in ("editor_move_layer", "editor_resize_layer"):
            active_drag_scope = scope + "s_per_frame"
            active_drag_nanos += elapsed
        elif scope == "game_tick_and_render":
            if pending_layer_nanos:
                samples[(mode, "atomchat_layers_per_frame")].append(pending_layer_nanos / 1e6)
                if any(start < fields["endedAt"] <= end for start, end in opening_windows[mode]):
                    samples[(mode, "opening_layers_per_frame")].append(pending_layer_nanos / 1e6)
            if active_drag_scope is not None:
                samples[(mode, "editor_drag_layers_per_frame")].append(active_drag_nanos / 1e6)
                samples[(mode, active_drag_scope)].append(active_drag_nanos / 1e6)
                active_drag_scope, active_drag_nanos = None, 0
            pending_layer_nanos = 0
    return {
        "run": run.name,
        "metadata": json.loads((run / "run.json").read_text(encoding="utf-8")),
        "metrics": {f"{mode}/{scope}": stats(values, "ms") for (mode, scope), values in sorted(samples.items())},
        "vulkan_gui_batches": [dict(zip(batch_keys, values), count=count) for values, count in sorted(batches.items())],
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runs", type=Path, nargs="+")
    parser.add_argument("--jfr", type=Path, required=True)
    parser.add_argument("--out", type=Path)
    comparison = parser.add_mutually_exclusive_group()
    comparison.add_argument("--compare-pair", action="store_true", help="compare AtomChat builds with other inputs fixed")
    comparison.add_argument("--compare-library", action="store_true", help="compare AtomLib builds with AtomChat fixed")
    comparison.add_argument("--compare-submission", action="store_true", help="compare batching off and on with both jars fixed")
    comparison.add_argument("--compare-shortcut-region", action="store_true",
                            help="compare shortcut bounds off and on with both jars fixed")
    comparison.add_argument("--compare-shared-backdrop", action="store_true",
                            help="compare shared capture off and on with both jars and submission batching fixed")
    comparison.add_argument("--compare-borrowed-backdrop", action="store_true",
                            help="compare the fused blur capture with all other inputs fixed")
    comparison.add_argument("--compare-vulkan-attribution", action="store_true",
                            help="compare the shared capture and batching switches in a mirrored 2x2 run")
    args = parser.parse_args()
    if args.compare_vulkan_attribution and len(args.runs) != len(ATTRIBUTION_TRIALS):
        parser.error("Vulkan attribution requires the eight runs in launch order")
    results = []
    for run in args.runs:
        raw = subprocess.check_output([
            str(args.jfr), "print", "--json", "--events",
            "bench.AtomChatR3Replay,com.atomchat.UiFrame,com.atomchat.PanelSegments,"
            "com.atomchat.ScreenLifecycle,com.atomchat.Navigation,com.atomlib.VulkanGuiBatch", str(run / "frames.jfr"),
        ])
        (run / "replay-events.json").write_bytes(raw)
        results.append(summarize(run, raw))
    if args.compare_vulkan_attribution:
        try:
            blocks = compare_vulkan_attribution(results)
        except ValueError as failure:
            parser.error(str(failure))
        results = {"runs": results, "attribution_p95": blocks}
    if (args.compare_pair or args.compare_library or args.compare_submission or args.compare_shared_backdrop
            or args.compare_borrowed_backdrop or args.compare_shortcut_region):
        if len(results) != 2:
            parser.error("Comparison requires two runs in baseline/candidate order")
        try:
            paired = compare_pair(*results, library_only=args.compare_library, submission_only=args.compare_submission,
                                  shared_backdrop_only=args.compare_shared_backdrop,
                                  borrowed_backdrop_only=args.compare_borrowed_backdrop,
                                   shortcut_region_only=args.compare_shortcut_region)
        except ValueError as failure:
            parser.error(str(failure))
        variable = "atomchat"
        if args.compare_library:
            variable = "atomlib"
        if args.compare_submission:
            variable = "vulkan_submission_batch"
        if args.compare_shared_backdrop:
            variable = "vulkan_shared_backdrop"
        if args.compare_borrowed_backdrop:
            variable = "vulkan_borrowed_backdrop"
        if args.compare_shortcut_region:
            variable = "vulkan_shortcut_region"
        results = {"runs": results, "comparison_variable": variable,
                   "paired_p95": paired}
    summary = json.dumps(results, ensure_ascii=False, indent=2) + "\n"
    if args.out is None:
        print(summary, end="")
    else:
        args.out.write_text(summary, encoding="utf-8")


if __name__ == "__main__":
    main()
