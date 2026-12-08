"""Check the actual animated HUD workload and summarize complete per-frame samples."""
from collections import Counter
from math import ceil

ARRIVALS = (1, 2, 3, 4)
METRICS = {
    "rows": "rows_ns", "hud_extract": "extract_ns", "native_hud_draw": "draw_ns",
    "hud_extract_plus_draw": "hud_total_ns", "game": "game_ns",
    "whole_frame_interval": "interval_ns", "insertion_to_first_visible": "arrival_to_visible_ns",
}


def p95(frames):
    result = {}
    for metric, field in METRICS.items():
        values = sorted(row[field] for row in frames if row[field] > 0)
        if values:
            result[metric] = {"n": len(values), "p95_ms": round(values[ceil(len(values) * .95) - 1] / 1e6, 6)}
    return result


def profile_frames(frames, enabled, *, early_reject=False):
    if len(frames) < 100:
        raise ValueError("too few complete measured HUD frames")
    for index, row in enumerate(frames):
        if early_reject and (row["deferred"] and
                (row["animation_begins"] or index > 0 and not frames[index - 1]["eligible"])):
            raise ValueError("Deferred reservation bypassed early rejection for a new or unsettled row")
        if "deferred" in row and not (row["attempts"] <= row["deferred"] <= int(enabled)):
            raise ValueError("Unexpected deferred reservation or unreserved retention attempt")
        if row["painted"] != 1 or row["animated"] != 1 or any(row[k] <= 0 for k in ("extract_ns", "draw_ns", "rows_ns", "game_ns")):
            raise ValueError("Incomplete HUD frame or production entrance animation disabled")
        row["hud_total_ns"] = row["extract_ns"] + row["draw_ns"]
        if row["copies"] != 1 or row["hits"] not in (0, 1) or row["attempts"] not in (0, 1):
            raise ValueError("Unexpected native host copy or retention selection count")
        if row["hits"]:
            if not (enabled and row["eligible"] and row["attempts"] and not row["ordinary"] and not row["checked"]):
                raise ValueError("A retained frame was ineligible or still submitted Skija")
        elif (row["ordinary"] + row["checked"] != 1
                or (row["checked"] and not (enabled and row["eligible"] and row["attempts"]))):
            raise ValueError("A painted miss did not produce one expected Skija submission")
        if not enabled and row["attempts"]:
            raise ValueError("Off arm reached the retained route")
        if row["attempts"] and not row["eligible"]:
            raise ValueError("Production attempted retention on an ineligible HUD frame")

    first = [row for row in frames if row["first_visible"]]
    if tuple(row["first_visible"] for row in first) != ARRIVALS:
        raise ValueError("Not all four real new rows reached a witnessed first drawable HUD frame")
    starts = Counter(row["arrival"] for row in frames for _ in range(row["animation_begins"]))
    if starts != Counter(ARRIVALS):
        raise ValueError(f"Not all real arrivals started one production entrance: {dict(starts)}")
    if any(row["first_visible"] != row["arrival"] or row["arrival_to_visible_ns"] <= 0
           or row["eligible"] or row["hits"] for row in first):
        raise ValueError("First visible frames lack latency or were treated as settled")
    hits = sum(row["hits"] for row in frames)
    if enabled and not hits:
        raise ValueError("On arm produced no real no-submit hits")
    settled = [row for row in frames if row["eligible"]]
    moving = [row for row in frames if not row["eligible"]]
    if not settled or not moving:
        raise ValueError("Expected both the stable and changing production HUD")
    return {
        "counts": {"all_hud_frames": len(frames), "settled_eligible_frames": len(settled),
                   "ineligible_frames": len(moving), "retain_attempts": sum(r["attempts"] for r in frames),
                   "deferred_reservations": sum(r["deferred"] for r in frames) if "deferred" in frames[0] else None,
                   "retained_no_submit_frames": hits, "ordinary_submits": sum(r["ordinary"] for r in frames),
                   "checked_submits": sum(r["checked"] for r in frames), "host_copies": sum(r["copies"] for r in frames),
                   "animated_arrivals": list(ARRIVALS), "first_visible_frames": len(first)},
        "p95": {"all_hud_frames": p95(frames), "first_visible_after_insertion": p95(first),
                "settled_eligible": p95(settled), "ineligible": p95(moving)},
        "first_visible": [{field: row[field] for field in ("arrival", "arrival_to_visible_ns", "hud_total_ns",
                         "extract_ns", "draw_ns", "rows_ns", "ordinary", "checked", "deferred")
                           if field in row} for row in first],
    }
