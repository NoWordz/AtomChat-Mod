"""Compare native RGBA after one indexed-capture frame bracketed by default frames."""
import argparse
import hashlib
import json
from pathlib import Path
import re


def compare(run):
    capture_dir = run / "probe-rgba"
    log = (run / "launcher.log").read_text(encoding="utf-8", errors="replace")
    pattern = r"ATOMCHAT_GL_PIXEL_CAPTURE scene=(\w+) mode=(\w+) size=(\d+)x(\d+)"
    captures = {}
    for scene, mode, width, height in re.findall(pattern, log):
        variants = captures.setdefault(scene, {})
        if mode in variants:
            raise ValueError(f"Duplicate capture {scene} {mode}")
        variants[mode] = int(width), int(height)

    scenes = {"text", "media", "closed_end"}
    if set(captures) != scenes:
        raise ValueError(f"Expected {sorted(scenes)}, captured {sorted(captures)}")

    report = {}
    for scene, variants in captures.items():
        if set(variants) != {"A1", "B", "A2"} or len(set(variants.values())) != 1:
            raise ValueError(f"Mismatched native inputs for {scene}: {variants}")
        width, height = variants["A1"]
        frames = {variant: (capture_dir / f"{scene}-{variant}.rgba").read_bytes() for variant in variants}
        if width <= 0 or height <= 0 or any(len(frame) != width * height * 4 for frame in frames.values()):
            raise ValueError(f"Invalid capture size for {scene}")
        if not any(frames["A1"]) or len(set(frames["A1"])) < 8:
            raise ValueError(f"Flat or empty framebuffer capture for {scene}")
        report[scene] = {
            "size": [width, height],
            "native_bytes": len(frames["A1"]),
            "default_repeated_equal": frames["A1"] == frames["A2"],
            "indexed_equal": frames["A1"] == frames["B"],
            "sha256": {key: hashlib.sha256(frame).hexdigest() for key, frame in frames.items()},
        }
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("run", type=Path)
    args = parser.parse_args()
    results = compare(args.run)
    summary = json.dumps(results, indent=2)
    (args.run / "indexed-texture-rgba.json").write_text(summary + "\n", encoding="utf-8")
    print(summary)
    if any(not (scene["default_repeated_equal"] and scene["indexed_equal"]) for scene in results.values()):
        raise SystemExit("An exact comparison requires a stable default frame and byte-identical indexed capture")


if __name__ == "__main__":
    main()
