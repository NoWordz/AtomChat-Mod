"""Check same-process A/B/A raw RGBA and whole Skija submission avoidance."""
import argparse
from collections import Counter
from pathlib import Path
import json

ALPHAS = (0, 1, 63, 127, 254, 255)


def exact(label, a, b, width):
    if len(a) != len(b):
        raise ValueError(f"{label}: unequal byte lengths")
    if a != b:
        first = next(i for i, (x, y) in enumerate(zip(a, b)) if x != y)
        pixel, channel = divmod(first, 4)
        different = Counter("RGBA"[i % 4] for i, (x, y) in enumerate(zip(a, b)) if x != y)
        raise ValueError(f"{label}: {dict(different)}, first ({pixel % width},{pixel // width}) "
                         f"{'RGBA'[channel]} {a[first]}->{b[first]}")


def seed(w, h, slot):
    pattern = slot % 2
    variation = pattern * 19
    return bytes(c for y in range(h) for x in range(w) for c in (
        17 + (37*x + 19*y + variation) % 239, 11 + (5*x + 103*y + variation) % 245,
        29 + (71*x + 53*y + variation) % 227, ALPHAS[(x + 3*y + pattern) % len(ALPHAS)]
    ))


def trace(frame, fallback, gate=False):
    arm, slot = frame["arm"], frame["slot"]
    retained = arm == "b" and not fallback and (not gate or slot in (1, 2, 4, 5))
    if gate and frame["deferred"] != int(retained):
        raise ValueError(f"{arm}-{slot}: unexpected deferred reservation")
    if retained:
        hit_slots = (2, 5) if gate else (1, 3)
        expected = (1, 0, 0, 0, 0) if slot in hit_slots else (1, 0, 1, 1, 1)
    else:
        expected = (1, 1, 0, 1, 1)
    observed = tuple(frame[key] for key in ("copies", "surfaceSubmits", "checkedSubmits", "acquired", "returned"))
    if observed != expected:
        raise ValueError(f"{arm}-{slot}: expected copy and real submit/handoff counts {expected}, got {observed}")


def compare(run, fallback):
    root = run / "retained-text-hud-rgba"
    meta = json.loads((run / "run.json").read_bytes())
    capture = json.loads((root / "capture.json").read_bytes())
    if (meta["requested_backend"] != "vulkan" or capture["backend"].lower() != "vulkan"
            or capture["retainedApi"] == fallback):
        raise ValueError("wrong actual renderer or retained capability")
    w, h, scale = (capture[key] for key in ("width", "height", "scale"))
    if (w, h, scale) != (meta["width"], meta["height"], meta["scale"]):
        raise ValueError("actual viewport differs from the fixture")
    arms = ("a1", "b", "a2")
    gate = capture.get("reservationGate", False)
    slots = range(7 if gate else 4)
    expected = [(arm, slot) for arm in arms for slot in slots]
    if [(frame["arm"], frame["slot"]) for frame in capture["frames"]] != expected:
        raise ValueError("missing, repeated or out-of-order production chat HUD frames")
    for frame in capture["frames"]:
        trace(frame, fallback, gate)
        if frame["copyArea"] != w*h:
            raise ValueError("chat HUD did not take its full fresh host copy")

    controls = []
    baselines = []
    for slot in slots:
        original = seed(w, h, slot)
        final = None
        ordered = None
        for arm in arms:
            directory = root / f"{arm}-{slot}"
            host = (directory / "host.rgba").read_bytes()
            painted = (directory / "final.rgba").read_bytes()
            after_chat = (directory / "after-chat.rgba").read_bytes()
            exact(f"{arm}-{slot} original host", original, host, w)
            if len(painted) != len(original) or len(after_chat) != len(original):
                raise ValueError(f"{arm}-{slot} incomplete native plane")
            if after_chat == host or after_chat == painted:
                raise ValueError(f"{arm}-{slot} one of the ordered chat/shortcut layers is missing")
            if final is None:
                final, ordered = painted, after_chat
            else:
                exact(f"{arm}-{slot} after chat before shortcut", ordered, after_chat, w)
                exact(f"{arm}-{slot} native final", final, painted, w)
        baselines.append(ordered)
        changed = set()
        untouched_zero = 0
        for i in range(0, len(original), 4):
            a, b = original[i:i+4], final[i:i+4]
            if a != b:
                changed.add(a[3])
            elif a[3] == 0 and any(a[:3]):
                untouched_zero += 1
        if not untouched_zero or not set(ALPHAS).issubset(changed):
            raise ValueError(f"slot {slot}: missing colored zero-alpha or hint coverage: {changed}")
        controls.append({"slot": slot, "unchanged_colored_zero_alpha": untouched_zero,
                         "painted_alpha_levels": sorted(changed), "zero_diff_rgba_bytes": len(final)})
    new_message = (baselines[0], baselines[4]) if gate else (baselines[0], baselines[2])
    new_message_odd = (baselines[1], baselines[3])
    if new_message[0] == new_message[1] or new_message_odd[0] == new_message_odd[1]:
        raise ValueError("the new message changed no native chat ink on the matched host")
    if gate and baselines[4] == baselines[6]:
        raise ValueError("the changed layout had no native effect on the matched host")
    return {"backend": capture["backend"], "device": capture["device"], "driver": capture["driver"],
            "frames": capture["frames"], "alpha_and_pixels": controls, "fallback": fallback}


def self_test():
    hit = {"arm":"b","slot":1,"copies":1,"surfaceSubmits":0,"checkedSubmits":0,"acquired":0,"returned":0}
    trace(hit, False)
    miss = {**hit, "slot":2, "checkedSubmits":1, "acquired":1, "returned":1}
    trace(miss, False)
    trace({**hit, "surfaceSubmits":1, "acquired":1, "returned":1}, True)
    early = {**hit, "slot":3, "deferred":0, "surfaceSubmits":1, "acquired":1, "returned":1}
    trace(early, False, True)
    trace({**early, "slot":6}, False, True)
    trace({**hit, "slot":5, "deferred":1}, False, True)
    for action, error in (
            (lambda: trace({**hit, "checkedSubmits":1}, False), "counts"),
            (lambda: trace({**early, "deferred":1}, False, True), "deferred reservation"),
            (lambda: trace({**miss, "checkedSubmits":0}, False), "counts"),
            (lambda: exact("RGB under zero alpha", b"\x10\x21\x33\x00", b"\x11\x21\x33\x00", 1), "(0,0) R")):
        try:
            action()
        except ValueError as failure:
            assert error in str(failure)
        else:
            raise AssertionError(f"accepted missing evidence: {error}")
    print("Retained hits, forced miss, fallback and exact alpha-zero RGB checks passed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", nargs="?", type=Path)
    parser.add_argument("--fallback", action="store_true")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
    elif args.run:
        print(json.dumps(compare(args.run, args.fallback), indent=2))
    else:
        parser.error("supply one A/B/A run or --self-test")
