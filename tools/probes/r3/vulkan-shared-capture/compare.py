"""Compare the actual native bytes and independently validate layer coverage."""
import argparse
import hashlib
import json
from pathlib import Path

SCENES = ("steady", "resize-a", "resize-b", "ink-only", "host-write", "recovered")
PLANES = ("input", "blur", "ink", "final")
ALPHAS = (0, 1, 63, 127, 254, 255)


def host_rgba(x, y, revised=False):
    rgba = (17 + (37*x + 19*y) % 239, 11 + (5*x + 103*y) % 245,
            29 + (71*x + 53*y) % 227, ALPHAS[(x + 3*y) % len(ALPHAS)])
    if revised:
        return (255 - rgba[0], rgba[1] ^ 0x55, rgba[2] ^ 0xAA, 255 - rgba[3])
    return rgba


def exact(before, after, width, label):
    if len(before) != len(after):
        raise ValueError(f"{label}: length {len(before)} != {len(after)}")
    if before == after:
        return
    index = next(i for i, (a, b) in enumerate(zip(before, after)) if a != b)
    pixel, channel = divmod(index, 4)
    count = sum(a != b for a, b in zip(before, after))
    raise ValueError(f"{label}: {count} differing bytes; first at ({pixel % width},"
                     f"{pixel // width}) {'RGBA'[channel]} {before[index]} -> {after[index]}")


def composite(host, blur, ink):
    b = (255 - blur[3]) / 255
    i = (255 - ink[3]) / 255
    return tuple(min(255, round(ink[c] + i * (blur[c] + host[c] * b))) for c in range(3)) + (
        min(255, round(ink[3] + i * host[3])),)


def witnesses(scene, images, width, height, minimum=16):
    # GPU readbacks are raw texture order. The replacement shader samples host
    # with a vertical inversion relative to both Skija surfaces. The native
    # output convention is resolved using untouched seeded pixels.
    host, blur, ink, final = (memoryview(images[p]) for p in PLANES)
    expected = bytes(c for y in range(height) for x in range(width) for c in host_rgba(x, y, revised=scene == "host-write"))
    exact(expected, host, width, f"{scene}/upload")
    blur_pixels = sum(a > 0 for a in blur[3::4])
    ink_pixels = sum(a > 0 for a in ink[3::4])
    blank_blur = scene == "ink-only"
    if ink_pixels < minimum or (any(blur) if blank_blur else blur_pixels < minimum):
        raise ValueError(f"{scene}: bad coverage blur={blur_pixels} ink={ink_pixels}")

    def sample(flip_overlay):
        empty = (0, 0, 0, 0)
        zero, zero_controls, b_seen, i_seen = 0, 0, 0, 0
        for y in range(height):
            for x in range(width):
                f_index = (y*width+x)*4
                s_index = (((height-1-y) if flip_overlay else y)*width+x)*4
                # The host and overlay have opposite texture Y axes. Keep
                # alpha and RGB together, even when host alpha is zero.
                h_index = f_index if flip_overlay else ((height-1-y)*width+x)*4
                h, b, i, f = [tuple(plane[offset:offset+4]) for plane, offset in (
                    (host, h_index), (blur, s_index), (ink, s_index), (final, f_index))]
                if h[3] == 0 and any(h[:3]) and b == empty and i == empty:
                    zero_controls += 1
                    zero += int(h == f)
                if not (b[3] or i[3]):
                    continue
                full = composite(h, b, i)
                # This margin is solely for the independent shader-influence
                # witness. The A/B equality check uses exact bytes everywhere.
                if max(abs(a-z) for a, z in zip(full, f)) > 1:
                    continue
                if b[3] and max(abs(a-z) for a, z in zip(f, composite(h, empty, i))) > 2:
                    b_seen += 1
                if i[3] and max(abs(a-z) for a, z in zip(f, composite(h, b, empty))) > 2:
                    i_seen += 1
        return zero, zero_controls, b_seen, i_seen

    possibilities = [sample(flip) for flip in (True, False)]
    # A few pixels can match accidentally in the reflected field. The untouched
    # zero-alpha controls must all read back byte-exact under one orientation.
    valid = [entry for entry in possibilities
             if entry[0] == entry[1] and entry[0] >= minimum and entry[3] >= minimum
             and (blank_blur or entry[2] >= minimum)]
    if len(valid) != 1:
        raise ValueError(f"{scene}: expected one native orientation with independent "
                         f"zero-alpha/blur/ink witnesses; got {possibilities}")
    return {"blur_alpha_pixels": blur_pixels, "ink_alpha_pixels": ink_pixels,
            "zero_alpha_rgb_unchanged": valid[0][0], "blur_in_composite": valid[0][2],
            "ink_in_composite": valid[0][3]}


def order(events, first, second):
    if first not in events or second not in events or events.index(first) >= events.index(second):
        raise ValueError(f"expected {first} before {second}, got {events}")


def trace(scene, details, expected_batch, shared, borrowed=False):
    events = details["events"]
    has_blur = scene != "ink-only"
    batching = expected_batch and has_blur
    split = scene == "host-write"
    shared = shared and has_blur
    copies = [(index, event) for index, event in enumerate(events) if event.startswith("main-copy:")]
    expected_copies = ["main-copy:input"]
    if shared and split:
        expected_copies.insert(0, "main-copy:input")
    if has_blur and not shared:
        expected_copies.insert(0, "main-copy:scratch")
    if [event for _, event in copies] != expected_copies:
        raise ValueError(f"{scene}: expected native main-color copies {expected_copies}, got {events}")
    if details["resizing"] != scene.startswith("resize-"):
        raise ValueError(f"{scene}: wrong editor capture state")
    ink = details["ink_surface"]
    blur = details["blur_surface"]
    if not ink or (has_blur and (not blur or blur == ink)) or (not has_blur and blur):
        raise ValueError(f"{scene}: expected distinct native Surface handles where blur runs")
    if events.count("batch-enter") != int(batching) or events.count("batch-return") != int(batching):
        raise ValueError(f"{scene}: experimental wrapper mismatch {events}")
    submits = [event for event in events if event.startswith("output-submit:")]
    expected_count = 1 if (batching and not split) or not has_blur else 2
    if len(submits) != expected_count:
        raise ValueError(f"{scene}: output submissions {submits}; expected {expected_count}, "
                         f"trace={events}")
    order(events, "ink-paint", "native-readback")
    order(events, submits[-1], "native-readback")
    ink_index = events.index("ink-paint")
    if copies[-1][0] >= ink_index:
        raise ValueError(f"{scene}: native base copy must precede ink, got {events}")
    if has_blur:
        capture = [event for event in events if event.startswith("capture-submit:")]
        if borrowed:
            if capture:
                raise ValueError(f"{scene}: borrowed blur still submits an independent capture")
            order(events, copies[0][1], "acquire:input")
            order(events, "acquire:input", "blur-paint")
            order(events, submits[0], "release:input")
            order(events, "release:input", "ink-paint")
            if "host-submit" not in events[events.index("release:input") + 1:ink_index]:
                raise ValueError(f"{scene}: borrowed input was not returned before ink")
        elif len(capture) != 1:
            raise ValueError(f"{scene}: expected one independent Skija capture submit, got {events}")
        else:
            order(events, copies[0][1], capture[0])
            order(events, capture[0], "blur-paint")
        order(events, "blur-paint", "ink-paint")
        if shared and not borrowed:
            order(events, copies[0][1], "acquire:input")
            order(events, "acquire:input", capture[0])
            order(events, capture[0], "release:input")
            order(events, "release:input", "blur-paint")
            after_release = events[events.index("release:input") + 1:events.index("blur-paint")]
            if "host-submit" not in after_release:
                raise ValueError(f"{scene}: captured replacement input was not returned to native")
        if split:
            order(events, "blur-paint", "host-write-enter")
            order(events, "host-write-enter", "host-write-return")
            order(events, "release:blur", "host-write-return")
            order(events, submits[0], "host-write-return")
            write_interval = events[events.index("host-write-enter") + 1:events.index("host-write-return")]
            if "host-submit" not in write_interval or copies[-1][0] <= events.index("host-write-return"):
                raise ValueError(f"{scene}: expected submitted mutation then native base re-copy, got {events}")
        elif batching:
            order(events, "ink-paint", submits[0])
        if batching:
            order(events, submits[-1], "batch-return")
        else:
            order(events, "blur-paint", submits[0])
            order(events, submits[0], "ink-paint")
    for plane in ("blur", "ink") if has_blur else ("ink",):
        acquire, release = f"acquire:{plane}", f"release:{plane}"
        painted = f"{plane}-paint"
        order(events, acquire, painted)
        plane_submit = submits[-1] if (batching and not split) or plane == "ink" else submits[0]
        order(events, plane_submit, release)
        if batching:
            order(events, painted, f"flush:{plane}")
            order(events, f"flush:{plane}", plane_submit)
        elif borrowed and plane == "blur":
            if not plane_submit.endswith(":submit-sync-argument"):
                raise ValueError(f"{scene}: expected a checked submission for borrowed blur")
        elif not plane_submit.endswith((":surface", ":surface-nosync")):
            raise ValueError(f"{scene}: expected baseline per-Surface flushAndSubmit")
        order(events, release, "native-readback")
        acquire_interval = events[events.index(acquire)+1:events.index(painted)]
        release_interval = events[events.index(release)+1:events.index("native-readback")]
        if "host-submit" not in acquire_interval or "host-submit" not in release_interval:
            raise ValueError(f"{scene}: {plane} ownership handoff was not submitted: {events}")

    return [event.removeprefix("main-copy:") for _, event in copies]


def load(root):
    receipt = json.loads((root / "run.json").read_text(encoding="utf-8"))
    requested_batch = receipt["vulkan_submission_batch"]
    base = root / "vulkan-shared-rgba"
    capture = json.loads((base / "capture.json").read_text(encoding="utf-8"))
    for key in ("width", "height", "scale"):
        if receipt[key] != capture[key]:
            raise ValueError(f"{root}: actual renderer {key} differs from matrix")
    if receipt["requested_backend"] != "vulkan" or capture["backend"].lower() != "vulkan":
        raise ValueError(f"{root}: actual Vulkan renderer required")
    if (requested_batch != capture["requested_batch"]
            or receipt["vulkan_shared_backdrop"] != capture["requested_shared_capture"]):
        raise ValueError(f"{root}: feature switch mismatch")
    if list(capture["scenes"]) != list(SCENES):
        raise ValueError(f"{root}: missing, extra or reordered cases")
    return receipt, capture, base


def compare(before, after, fallback=False, borrowed=False):
    a, ac, ad = load(before)
    b, bc, bd = load(after)
    paired = ("version", "width", "height", "scale", "fixture_sha256", "profile_sha256", "client_sha256",
              "chat_sha256", "config_sha256", "world_level_sha256", "atomlib_sha256")
    for key in paired:
        if a[key] != b[key]:
            raise ValueError(f"pair differs in {key}")
    for key in ("backend", "device", "driver"):
        if ac[key] != bc[key]:
            raise ValueError(f"pair differs in actual {key}")
    if a["vulkan_submission_batch"] != b["vulkan_submission_batch"]:
        raise ValueError("submission batching must be fixed across both arms")
    batching = a["vulkan_submission_batch"] and not fallback
    if borrowed:
        if a.get("vulkan_borrowed_backdrop") or not b.get("vulkan_borrowed_backdrop") or batching:
            raise ValueError("expected borrowed capture A off and B on with batching off")
    elif ac["requested_shared_capture"] or not bc["requested_shared_capture"]:
        raise ValueError("expected shared capture A off and B on")
    for capture in (ac, bc):
        if (capture["shared_capture_api"], capture["batch_api"]) != (not fallback, not fallback):
            raise ValueError("optional API availability differs from the expected installed library")
    if a["mods"] != b["mods"]:
        raise ValueError("pair differs in mod set, including the test driver")

    width, height = ac["width"], ac["height"]
    expected_length = width * height * 4
    evidence, blur_hashes = {}, {}
    for scene in SCENES:
        ai, bi = {}, {}
        for plane in PLANES:
            ai[plane] = (ad / scene / f"{plane}.rgba").read_bytes()
            bi[plane] = (bd / scene / f"{plane}.rgba").read_bytes()
            if len(ai[plane]) != expected_length or len(bi[plane]) != expected_length:
                raise ValueError(f"{scene}/{plane}: expected {expected_length} native bytes per arm")
            exact(ai[plane], bi[plane], width, f"{scene}/{plane}")
        copies_a = trace(scene, ac["scenes"][scene], batching, shared=False)
        copies_b = trace(scene, bc["scenes"][scene], batching, shared=not fallback, borrowed=borrowed)
        shape_a = ac["scenes"][scene]["panel"]
        shape_b = bc["scenes"][scene]["panel"]
        if shape_a != shape_b:
            raise ValueError(f"{scene}: unequal panel geometry {shape_a} vs {shape_b}")
        blur_hashes[scene] = hashlib.sha256(ai["blur"]).hexdigest()
        evidence[scene] = {"identical_native_bytes": 4 * expected_length,
                           "panel": shape_a, "main_copies_a": copies_a, "main_copies_b": copies_b,
                           **witnesses(scene, ai, width, height)}
    if (evidence["resize-a"]["panel"] == evidence["resize-b"]["panel"]
            or blur_hashes["resize-a"] == blur_hashes["resize-b"]):
        raise ValueError("continuous resize did not change both panel geometry and blur image")
    if (evidence["host-write"]["panel"] != evidence["recovered"]["panel"]
            or blur_hashes["host-write"] != blur_hashes["recovered"]):
        raise ValueError("a late host write must not change the already painted blur at the same bounds")
    return evidence


def self_test():
    w = h = 8
    data = {key: bytearray() for key in PLANES}
    for y in range(h):
        for x in range(w):
            data["input"].extend(host_rgba(x, y))
            data["blur"].extend((95, 2, 12, 160) if x < 4 and y < 4 else (0, 0, 0, 0))
            data["ink"].extend((7, 132, 35, 200) if x >= 4 and y < 4 else (0, 0, 0, 0))
    for y in range(h):
        for x in range(w):
            j = ((h-1-y)*w+x)*4
            data["final"].extend(composite(host_rgba(x, y), data["blur"][j:j+4], data["ink"][j:j+4]))
    witnesses("steady", data, w, h, minimum=1)
    exact(data["final"], data["final"].copy(), w, "identical")
    zero_index = next(i for i in range(0, len(data["final"]), 4) if data["final"][i+3] == 0)
    altered = data["final"].copy()
    altered[zero_index] ^= 1

    def reject(action, expected_message):
        try:
            action()
        except ValueError as e:
            if expected_message not in str(e):
                raise
            print(e)
        else:
            raise AssertionError(f"comparator accepted {expected_message}")

    reject(lambda: exact(data["final"], altered, w, "mutated alpha-zero RGB"), "1 differing bytes")
    for removed in ("blur", "ink"):
        reject(lambda: witnesses("steady", {**data, removed: bytearray(w*h*4)}, w, h, minimum=1),
               "bad coverage")
        other = "ink" if removed == "blur" else "blur"
        revised = bytearray()
        for y in range(h):
            for x in range(w):
                j = ((h-1-y)*w+x)*4
                active = data[other][j:j+4]
                empty = (0, 0, 0, 0)
                b, i = (empty, active) if removed == "blur" else (active, empty)
                revised.extend(composite(host_rgba(x, y), b, i))
        reject(lambda: witnesses("steady", {**data, "final": revised}, w, h, minimum=1),
               "independent zero-alpha/blur/ink witnesses")
    combined = [
        "host-seeded", "batch-enter", "capture-enter", "main-copy:input", "acquire:input", "host-submit",
        "capture-submit:1:context", "release:input", "host-submit", "capture-return", "acquire:blur", "host-submit",
        "blur-paint", "flush:blur", "acquire:ink", "host-submit", "ink-paint",
        "flush:ink", "output-submit:1:submit-sync-argument", "release:blur", "release:ink",
        "host-submit", "batch-return", "native-readback",
    ]
    case = {"events": combined, "blur_surface": 31, "ink_surface": 92, "resizing": False}
    trace("steady", case, True, shared=True)
    unbatched = [
        "host-seeded", "capture-enter", "main-copy:input", "acquire:input", "host-submit",
        "capture-submit:1:context", "release:input", "host-submit", "capture-return",
        "acquire:blur", "host-submit", "blur-paint", "output-submit:1:surface",
        "release:blur", "host-submit", "acquire:ink", "host-submit", "ink-paint",
        "output-submit:2:surface", "release:ink", "host-submit", "native-readback",
    ]
    trace("steady", {**case, "events": unbatched}, False, shared=True)
    reject(lambda: trace("steady", {**case, "ink_surface": 31}, True, shared=True), "distinct native Surface")
    repeated_copy = combined.copy()
    repeated_copy.insert(repeated_copy.index("ink-paint"), "main-copy:input")
    reject(lambda: trace("steady", {**case, "events": repeated_copy}, True, shared=True),
           "expected native main-color copies")
    reject(lambda: trace("host-write", case, True, shared=True), "expected native main-color copies")
    reject(lambda: witnesses("host-write", data, w, h, minimum=1), "host-write/upload")
    out_of_order = combined.copy()
    out_of_order.remove("release:blur")
    out_of_order.insert(out_of_order.index("output-submit:1:submit-sync-argument"), "release:blur")
    reject(lambda: trace("steady", {**case, "events": out_of_order}, True, shared=True),
           "before release:blur")
    print("Comparator self-test passed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before", nargs="?", type=Path)
    parser.add_argument("after", nargs="?", type=Path)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--self-test", action="store_true")
    modes.add_argument("--fallback", action="store_true")
    modes.add_argument("--borrowed", action="store_true")
    args = parser.parse_args()
    if args.self_test:
        self_test()
    elif args.before and args.after:
        print(json.dumps(compare(args.before, args.after, args.fallback, args.borrowed), indent=2))
    else:
        parser.error("provide both run directories or --self-test")
