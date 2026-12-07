# Fabric 1.21.1 native chat HUD correctness

The native rows experiment defaults off. It is wired only by the Fabric 1.21.1 chat HUD mixin. It accepts an opaque HUD group with settled built-in text rows, unmirrored identity pose, one-to-one physical pixels, and the usual linear RGBA8 single-sample OpenGL main framebuffer. Any unsupported row or host state keeps the existing paint route. GPU ink stays in the existing Skija cache. The experiment reads the eligible pixels once for the ordered atlas when that set changes, so the miss path needs separate timing.

Use the same prototype installer and released 1.21.1 Fabric AtomLib 0.8.2 in all stages. The parent supplies the archived intermediary client, fixture, and isolated launcher. With no launch flag this command only compiles the probe.

~~~powershell
$parent = 'C:/Users/NIUQU/.codex/worktrees/atomchat-preview-r3/AtomChat-Main'
$inventory = 'C:/Users/NIUQU/.codex/worktrees/atomchat-r3-render/AtomChat-Main/build/r3-perf/inventory.json'
$chat = '<prototype installer in this checkout>'
python -B tools/probes/r3/gl1211-native-hud/run.py --parent $parent --inventory $inventory --chat $chat --tag native-hud-odd
~~~

For an assigned GPU slot, add --launch with a fresh tag. The default viewport is 1279×719, GUI scale 3. Use --width 1280 --height 720 for an even comparison. The probe uses the genuine chat HUD and counts actual Skija draw passes across the rows and the complete vanilla HUD. It seeds a nonuniform RGBA host with six alpha values including zero-alpha RGB and reads the original native bytes at the host, row, and complete HUD boundaries. The order is off/on/off, then a first on-frame after a new message, a warm on-frame, and repaint off. The first changed frame must draw through Skija. Both warmed on-frames must have zero Skija passes. The comparator rejects any nonzero byte mismatch and preserves the raw captures and a JSON receipt, even when a comparison fails.

## Verified scope and remaining evidence

The 2026-12-07 correctness run is preserved at build/r3-native-chat-hud/runs/native-hud-odd-retry-1796652660155. On the RTX 5060 Laptop test host with NVIDIA 617.42, four paired comparisons of the host, chat layer and complete HUD at 1279×719 covered 44,140,848 raw RGBA bytes with zero differences. The complete HUD Skija counts were 1/0/1 before invalidation and 1/0/1 for the repaint sequence. The first launcher attempt exposed a probe package error. The successful retry used the same AtomChat installer and an updated probe only. See comparison.json and native-chat-hud-inputs.json for the observed gates and exact hashes.

- **Versions.** The opt-in wiring exists only in Fabric 1.21.1. Fabric and Forge 1.20.1 and NeoForge 1.21.1 retain their current entry points. A port needs to use each loader's real HUD and flush order and confirm the main target format, viewport, scissor, and shortcut path. Each target needs its own raw RGBA and whole-HUD pass qualification. Later layered 1.21.x backends have a separate output contract and need their own integration.
- **Measured performance.** The qualified run measured correctness and draw-pass counts. Real p95 for the prototype is pending. Use the same prototype JAR, the same released AtomLib, and the normal gameplay HUD route with only atomchat.experimental.nativeChatHud toggled. Keep readback and diagnostics out of timing. Record chat-layer p95, full HUD p95, and whole-frame interval p95 in each direction, plus warm-hit coverage and the initial/repaint cost of reading and uploading the atlas. Use several messages arriving on the actual cadence to expose atlas churn.
- **GPU and display coverage.** Exact bytes currently cover one NVIDIA driver, one OpenGL host configuration, and the odd viewport. Qualify AMD and Intel before broader enablement because texture reads and fixed-function blending are driver-visible. Also check an even viewport and real resource-pack/shader configurations. For an ineligible host state or row, prove that the original path draws, including after resize, font/resource reload, and graphics-context changes.
