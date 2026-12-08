"""Compare the real Vulkan shortcut captures, including colored zero-alpha RGB."""
import argparse
from collections import Counter
from pathlib import Path
import json

ALPHAS = (0, 1, 63, 127, 254, 255)
REGIONAL = ("full", "partial", "left-clipped", "right-mirrored", "chat-stack")
FALLBACK = ("banner-fallback", "unknown-pose", "viewport-fallback")


def exact(label, a, b, width):
    if len(a) != len(b):
        raise ValueError(f"{label}: byte lengths differ ({len(a)} and {len(b)})")
    if a != b:
        first = next(i for i, (x, y) in enumerate(zip(a, b)) if x != y)
        pixel, channel = divmod(first, 4)
        differences = Counter("RGBA"[i % 4] for i, (x, y) in enumerate(zip(a, b)) if x != y)
        raise ValueError(f"{label}: {dict(differences)}; first at ({pixel % width}, {pixel // width}) "
                         f"{'RGBA'[channel]} {a[first]} -> {b[first]}")


def expected_copy(bounds, width, height, scale):
    if bounds is None:
        return (0, 0, width, height)
    left, top, right, bottom = (bounds[k] for k in ("left", "top", "right", "bottom"))
    if not (0 <= left < right <= (width + scale - 1) // scale
            and 0 <= top < bottom <= (height + scale - 1) // scale):
        raise ValueError(f"Invalid requested GUI bounds: {bounds}")
    x = left * scale
    y = height - min(height, bottom * scale)
    return x, y, min(width, right * scale) - x, height - y - top * scale


def trace_copy(scene, trace, width, height, scale, requested, api):
    bounded = requested and api and scene in REGIONAL
    forced = requested and api and scene == "viewport-fallback"
    if not trace["viewportMatches"]:
        raise ValueError(f"{scene}: native viewport mismatch, no validated copy savings")
    if trace["forcedViewportMismatch"] != forced:
        raise ValueError(f"{scene}: expected reservation mismatch={forced}")
    if (trace.get("bounds") is not None) != (bounded or forced):
        raise ValueError(f"{scene}: unexpected requested-region path")
    if trace["precedingChatPainted"] != (scene == "chat-stack"):
        raise ValueError(f"{scene}: chat stack did not paint before the shortcut copy")
    copy = trace["copy"]
    box = tuple(copy[key] for key in ("sx", "sy", "width", "height"))
    expected = expected_copy(trace.get("bounds") if bounded else None, width, height, scale)
    if copy["mip"] != 0 or (copy["dx"], copy["dy"]) != box[:2] or box != expected:
        raise ValueError(f"{scene}: actual native copy {copy}, expected {expected}")
    if bounded and (box[2] * box[3] >= width * height or min(box[2:]) <= 0):
        raise ValueError(f"{scene}: no bounded area savings")
    if bounded and ((scene == "left-clipped" and box[0] != 0)
                    or (scene == "right-mirrored" and box[0] + box[2] != width)):
        raise ValueError(f"{scene}: copy did not reach the requested native edge")
    return box


def seed(width, height):
    return bytes(c for y in range(height) for x in range(width) for c in (
        17 + (37*x + 19*y) % 239, 11 + (5*x + 103*y) % 245,
        29 + (71*x + 53*y) % 227, ALPHAS[(x + 3*y) % len(ALPHAS)]
    ))


def load(directory, requested, api):
    metadata = json.loads((directory / "run.json").read_bytes())
    root = directory / "shortcut-region-rgba"
    receipt = json.loads((root / "capture.json").read_bytes())
    if (metadata["requested_backend"] != "vulkan" or receipt["backend"].lower() != "vulkan"
            or receipt["requested"] != requested or receipt["api"] != api):
        raise ValueError(f"{directory}: incorrect backend, API availability, or opt-in")
    if any(metadata[key] != receipt[key] for key in ("width", "height", "scale")):
        raise ValueError(f"{directory}: physical viewport differs from request")
    if set(receipt["scenes"]) != set(REGIONAL + FALLBACK):
        raise ValueError(f"{directory}: incomplete correctness matrix")
    return metadata, receipt, root


def compare(a, b, fallback=False):
    ma, aa, ar = load(a, False, not fallback)
    mb, ba, br = load(b, True, not fallback)
    if ma != mb or (aa["device"], aa["driver"]) != (ba["device"], ba["driver"]):
        raise ValueError("paired inputs or native driver differ")
    w, h, scale = (aa[k] for k in ("width", "height", "scale"))
    original = seed(w, h)
    details = {}
    for scene in REGIONAL + FALLBACK:
        if len(aa["scenes"][scene]) != 2 or len(ba["scenes"][scene]) != 2:
            raise ValueError(f"{scene}: missing deterministic repeat")
        expected_alpha = {"partial": .41, "left-clipped": .63}.get(scene, 1)
        first = None
        copies = []
        for repetition in range(2):
            traces = [item["scenes"][scene][repetition] for item in (aa, ba)]
            if any(trace["alpha"] != expected_alpha for trace in traces):
                raise ValueError(f"{scene}: wrong opacity")
            box_a = trace_copy(scene, traces[0], w, h, scale, False, not fallback)
            box_b = trace_copy(scene, traces[1], w, h, scale, True, not fallback)
            copies.append((box_a, box_b))
            ap, bp = [tuple((root / scene / str(repetition) / f"{plane}.rgba").read_bytes()
                            for plane in ("host", "final")) for root in (ar, br)]
            if any(len(plane) != len(original) for plane in (*ap, *bp)):
                raise ValueError(f"{scene}: incomplete native plane")
            for plane, before, after in zip(("host", "final"), ap, bp):
                exact(f"{scene}/{plane}/{repetition}", before, after, w)
            if first is None:
                first = ap
            else:
                for plane, before, after in zip(("host", "final"), first, ap):
                    exact(f"{scene}/{plane}/repeat", before, after, w)
        host, final = first
        if scene == "chat-stack":
            if host == original:
                raise ValueError("the preceding chat stack left the original host untouched")
        else:
            exact(f"{scene}/seeded host", original, host, w)
        unchanged_zero = 0
        changed_alphas = set()
        for i in range(0, len(host), 4):
            original_pixel, final_pixel = host[i:i+4], final[i:i+4]
            if original_pixel != final_pixel:
                changed_alphas.add(host[i+3])
            elif host[i+3] == 0 and any(original_pixel[:3]):
                unchanged_zero += 1
        if not unchanged_zero or (scene in REGIONAL and not set(ALPHAS).issubset(changed_alphas)):
            raise ValueError(f"{scene}: missing raw alpha coverage; unchanged colored zero {unchanged_zero}, drawn {changed_alphas}")
        details[scene] = {"compared_native_bytes": 4 * len(host), "actual_copies_each_repeat": copies,
                          "unchanged_colored_alpha_zero_pixels": unchanged_zero,
                          "host_alpha_levels_at_changed_pixels": sorted(changed_alphas)}
    return details


def self_test():
    # Odd framebuffer, one physical pixel in the last GUI column and row.
    assert expected_copy(dict(left=319, top=179, right=320, bottom=180), 1279, 719, 4) == (1276, 0, 3, 3)
    trace = {"bounds": {"left": 319, "top": 179, "right": 320, "bottom": 180},
             "viewportMatches": True, "forcedViewportMismatch": True, "precedingChatPainted": False,
             "copy": {"mip": 0, "dx": 0, "dy": 0, "sx": 0, "sy": 0, "width": 1279, "height": 719}}
    assert trace_copy("viewport-fallback", trace, 1279, 719, 4, True, True) == (0, 0, 1279, 719)
    try:
        exact("colored zero alpha", b"\x91\x30\x50\x00", b"\x90\x30\x50\x00", 1)
    except ValueError as failure:
        assert "first at (0, 0) R" in str(failure)
    else:
        raise AssertionError("comparator accepted an altered alpha-zero RGB channel")
    print("Raw byte, viewport fallback, and odd-edge copy checks passed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", nargs="?", type=Path)
    parser.add_argument("candidate", nargs="?", type=Path)
    parser.add_argument("--fallback", action="store_true")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
    elif args.baseline and args.candidate:
        print(json.dumps(compare(args.baseline, args.candidate, args.fallback), indent=2))
    else:
        parser.error("supply both run directories or --self-test")
