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

## Short same-package HUD timing

Use the same SHA-qualified AtomChat installer and the same released AtomLib, fixture, and probe in both arms. This separate route warms the production text HUD for two seconds, then measures ten seconds at 1279×719 and GUI scale 3. Seven messages arrive at one-second intervals. Both animation settings are enabled, and the probe requires the production row motion controller to report all seven animated arrivals. Neither arm seeds or reads pixels. The installation and launcher use the same settings except for the native HUD flag.

~~~powershell
python -B tools/probes/r3/gl1211-native-hud/timing.py --parent $parent --inventory $inventory --chat $chat --tag native-hud-short
~~~

The command defaults to offline probe compilation and validation of both JVM profiles. With an assigned GPU slot, add --launch and use a fresh tag. The two isolated clients run serially in off/on order. The runner compares actual normalized launch arguments, artifact hashes, config, JFR settings, and the OpenGL device. The output at build/r3-native-chat-hud/timing/<tag>/pair.json retains the p95 values and signed percentage changes. It provides row, full HUD, game tick/render, and frame interval timing for all painted frames, settled frames, arrival windows, and frames with moving or otherwise unsettled rows. The row witness uses the renderer's actual settled-text predicate in both arms. Native attempts, accepted host state, successful presents, original animated arrivals, and full HUD Skija passes are counted separately. Invocation counts for atlas preparation can include checks that reuse an existing packet. This first pair is an attribution run, with original timings in native-hud-frames.csv.

To run the inverse order, pass --reverse and pair --probe with --probe-sha256 from the first timing receipt. This reuses the probe without compiling it. Use a fresh output tag and keep the original receipt.

### First matched timing, 2026-12-07

The two ten-second pairs are in build/r3-native-chat-hud/timing/native-hud-short-1796653362263 and build/r3-native-chat-hud/timing/native-hud-reverse-1796653549119. All four clients used the same AtomChat, released AtomLib, probe, world, config, recording settings, and OpenGL device. JVM arguments were equivalent after normalizing output paths and the experimental flag. Each arm observed seven original animated entries.

| p95 in ms, always off to on | Off then on | On then off |
| --- | ---: | ---: |
| All chat rows | 0.7959 → 0.6227 | 1.0078 → 0.8883 |
| All HUD | 0.8847 → 0.6594 | 1.1191 → 0.9725 |
| Settled HUD | 0.5270 → 0.0936 | 0.6282 → 0.2239 |
| First 250 ms after entry, HUD | 1.0715 → 0.9050 | 1.5375 → 1.3130 |
| In-motion HUD | 1.0808 → 0.9315 | 1.5659 → 1.3154 |
| All frame intervals | 2.9238 → 2.6145 | 3.0385 → 2.9139 |

The on arms recorded zero full-HUD Skija passes on 3,357 of 3,364 eligible frames and 3,370 of 3,377 eligible frames. This covered 84.52% and 84.65% of painted frames. The other eligible frames were the seven first settled frames after new arrivals. All seven prepared their atlas and still used one Skija pass. Their full HUD median rose from 0.4196 to 0.5591 ms in the first pair and 0.4261 to 1.1173 ms in reverse order. Per-stage CSV files retain the 15.7083 ms in-motion HUD outlier in the first on arm, which used Skija without preparing an atlas. The short pairs provide attribution on the qualified test host and scenario. In-motion differences include run variation in the unchanged Skija route.

### State hardening qualification

The results above are for the original, pre-hardening installer. The hardened path rejects live additional draw outputs and enabled clip distances. The context limits are cached, while the mutable draw and clip state is checked on each attempt. GL names belong to their GLFW context even if its LWJGL wrapper changes. Switching to texture unit zero is inside the restoration guard. Restoration uses that unit's old texture only if the query succeeded.

The odd raw replay at build/r3-native-chat-hud/runs/native-hud-hardened-odd-1796654410517 compared 44,140,848 bytes with zero differences using the same probe and released AtomLib bytes as the first raw replay. The complete HUD Skija counts remained 1/0/1 in each sequence. Five targeted tests passed, including live draw-buffer, clip-distance and polygon-mode rejection, same-context wrapper replacement, foreign-context release, and texture binding restoration on a normal draw. The hidden NVIDIA core context exposed a one-value polygon-mode query, which is covered by the fill and wireframe assertions. The exception path before a texture binding has been captured was reviewed from the restoration code. No post-hardening timing or additional vendor qualification was run.

### Hardened timing and dirty-frame attribution

The hardened candidate's pairs are in build/r3-native-chat-hud/timing/native-hud-hardened-timing-1796654773291-first and build/r3-native-chat-hud/timing/native-hud-hardened-timing-1796654773291-reverse. The four inputs, driver and normalized JVM arguments match. Each run observed the original seven message entrances.

| p95 in ms, off to on | Off then on | On then off |
| --- | ---: | ---: |
| Full HUD, all frames | 0.9060 → 0.9510 | 0.9634 → 1.3487 |
| Full HUD, settled | 0.5525 → 0.2490 | 0.5697 → 0.4155 |
| Full HUD, first 250 ms after arrival | 1.1359 → 1.2500 | 1.2343 → 2.6809 |
| Full HUD, in motion | 1.1445 → 1.2500 | 1.2437 → 2.7150 |
| All frame intervals | 2.9433 → 2.8995 | 2.9412 → 3.4562 |

The enabled runs bypassed the full HUD pass on 3,369 of 3,376 eligible frames and 3,310 of 3,317 eligible frames. That covered 84.50% and 86.81% of all painted frames. No in-motion frame invoked atlas preparation or presented natively. The first eligible frame after each arrival did both the legacy paint and one atlas preparation. Its HUD median rose 0.4411 → 1.4369 ms and 0.5475 → 1.4164 ms across the pairs (seven frames in each arm). The next eligible frame, where the pending atlas uploads and the renderer presents natively, was 0.3870 → 0.2238 ms and 0.4407 → 0.3054 ms. This identifies the first settled paint as the direct preparation cost window. The CSV does not isolate GPU wait, CPU copy, or another Skija operation inside that frame. In-motion timing also moved without exercising the optimization.

### Owned GPU ink experiment

Production createInkSurface calls the existing host Skija surface's makeSurface with N32, premultiplied alpha and a null color space. In pinned Skija 0.143.18, N32 resolves to BGRA_8888 on Windows and Linux. The actual host uses an RGBA8 FBO, sRGB color space and BOTTOM_LEFT origin. The qualified native path requires zero multisampling on that host. makeSurface selects a compatible backing surface and exposes its resulting image information. The Java API does not expose the internal sample count or origin of that compatible surface, and Image does not export its GPU texture name. peekPixels supplies direct CPU storage only when CPU pixels exist. Production only creates a CPU raster if the compatible GPU allocation could not be used.

The current atlas preparation reads every visible Image into an RGBA Bitmap via the active DirectContext, copies every row again into a CPU atlas, and uploads the result on the following native hit. This includes unchanged rows. Do not change the normal compatible renderer to a CPU raster solely to gain access to bytes. CPU fallback bytes can later use Pixmap with the actual RGBA/BGRA layout and rowBytes, but that does not address the regular GPU-backed cache.

NativeChatHudOwnedInkTest is a compile-only discriminator. It uses the production compatible row factory and captures its actual fractional inset. It then renders the same ordered rows into owned single-sample RGBA8 FBOs, wrapped with BOTTOM_LEFT and the reference image's color type and color space. It compares the full row bytes in a common top-first orientation, then borrows both owned textures and repeats the ordered source-over draws on a nonuniform six-alpha RGBA host. The raw readbacks belong only to this test. An unsupported original color type or any nonzero byte difference blocks this producer. The test intentionally leaves production unchanged.

If the wrapper passes, allocate the row targets outside the active Skija pass and hold a tile per existing ink key and physical phase. Bake only a missed tile as part of the original Skija draw. Publish it to the native presenter after the same-context producer work is submitted. Borrow the owned texture with its proven color type and origin if Skija still needs an Image. Both consumers must release the tile before recycling it. Keep the existing GLFW owner, draw-buffer and clip checks, and present each tile in the original order onto the live host. If the wrapped producer fails, keep the existing compatible row producer and test a same-context GPU-to-GPU SRC copy of its finished Image into an owned RGBA8 atlas. That keeps the shading producer fixed and still avoids CPU pixel readback. Obtain separate producer, compositor, and final RGBA equality before measuring either route.

### Fabric 1.20.1 portability

Fabric 1.20.1 uses Mojang mappings, Java 17, and compiles the Forge 1.20.1 ChatHudMixin from its reference source tree. Its gameplay route already uses the shared ChatHudRenderer and GuiGraphics.flush at the native boundary. The AtomLib 1.20.1 bridge confirms the matching target fields frameBufferId, getColorTextureId(), width and height. A Fabric-specific provider or loader adapter can supply those fields without enabling the Forge route. Retain the existing texture ownership and live state checks. The separate shortcut fast path must be accounted for when qualifying the full-HUD pass count. Start with a Java 17 intermediary probe against the archived Fabric profile, then qualify odd native RGBA and actual row/full HUD counts on released AtomLib 0.8.2. Keep 0.8.0 as the compile and compatibility floor. No 1.20.1 native HUD port has been built or run here.

### GPU-only producer discriminator

Both modes of NativeChatHudOwnedInkTest passed in the Windows NVIDIA OpenGL 3.2 core context. The first bakes the original compatible-surface color type directly into owned RGBA8 framebuffer tiles. The second uses the existing GPU row images and a one-to-one SRC draw into owned RGBA8 tiles. The producer flushes both surfaces and calls submit(false) before the native texelFetch draws. There is no CPU pixel readback between producer submission and native composition. The diagnostic reads happen after composition and compare each tile, the native ordered blend, and the original Skija borrow-and-blend reference. These are hidden-GL fixture results, with production code unchanged.

The bounded production integration can start by materializing the existing GPU cache entries. This preserves the real row baker and permits the old renderer to draw misses. Use owner-context GL textures allocated outside the Skija pass, retain the row cache's exact phase and order, and publish a tile only after the producer has submitted. Reuse unchanged row textures across arrivals. Porting direct row baking can follow a production pixel proof of the resource lifetime and color contract.

### Production GPU-only experiment

Fabric 1.21.1 can opt in with both atomchat.experimental.nativeChatHud and atomchat.experimental.nativeChatHudGpuInk. Both default off. The second option keeps Skija's compatible row producer and the native row blend order. Owned RGBA8 tiles are allocated outside the Skija paint under the current GLFW context. An unchanged cache Image keeps its tile even when its physical destination changes. A stale plan cannot publish after a newer plan or a raster-cache invalidation. The first legacy paint supplies missing original ink, and a subsequent eligible legacy paint materializes missing GPU tiles with SRC. Native presents start only after checked Skija submission. The GPU producer does not call readPixels or upload an atlas from the CPU.

Run the correctness probe at the proven odd size with --gpu-ink using the new packaged candidate. It compares off/on/off using the genuine HUD, then shifts the same rows by one physical pixel and injects a new message. The shifted frame must publish reused tiles with zero writes before the following native hit. The new message must add real GPU writes before its following native hit. The probe intercepts Image.readPixels in the actual row route, including warm-up, and rejects any such read in GPU-only mode. It checks the raw host, chat-layer, and full HUD RGBA in all pairs. It also requires the full-HUD pass count to reach zero on each warm enabled stage. The hidden GPU row-lifetime test checks reuse, stale plans, generation invalidation and owner release.

Any later extended timing can set inactivityFpsLimit:minimized in the replay's copied options.txt to keep one-minute periods of injected input from lowering the frame cap. Apply it to every arm and leave the player's options untouched.

The 1279×719 production correctness run at build/r3-native-chat-hud/runs/gpu-ink-hud-odd-1796657430885 passed seven A/B comparisons over the host, chat layer, and final framebuffer. All 77,246,484 bytes agreed. The production route reported zero Image.readPixels calls, including warm-up. The one-pixel reposition published five reused tiles and wrote none. The message replacement wrote five tiles and reused none for that specific changed row set. Its first legacy frame filled the original cache and its next eligible legacy frame published the GPU tiles. The subsequent stable frame used no full-HUD Skija pass. The exact installer SHA and released AtomLib SHA are in native-chat-hud-inputs.json. This correctness fixture disables decorative motion to compare identical frames. Entry-animation timings and a minimum-version native launch remain separate checks. The package still declares AtomLib 0.8.0 as its minimum.

### Arrival phase check and shared GPU atlas candidate

The per-row GPU-only timing is recorded in build/r3-native-chat-hud/timing/gpu-ink-timing-1796657787289-first and the matching -reverse directory. Both enabled runs recorded zero readPixels, seven GPU publications and 35 source writes. Their complete HUD p95 changed 0.9203 → 0.9635 ms and 1.2013 → 0.9546 ms. Publication-frame p95 was 2.4582 and 2.4934 ms across the seven samples in each enabled run.

Ordinary appends retain earlier entries and their measured layouts. NativeMessageSync.revision tracks deletion and session changes. The old messages are still arranged newest first, so an arrival moves surviving rows by the new system row's height and gap. The raw settled host/layer planes show consecutive row bands starting at framebuffer rows 45, 71, 96, 122 and 147. The alternating 26/25-pixel pitch is consistent with changed physical Y phase. ChatHudRasterCache only reuses the same raster when both phases match. Every captured arrival also actually entered the animation controller with compatible layout and nonempty preceding rows. The one-integer-pixel horizontal move retained all five images. The evidence supports phase-sensitive rebakes on this arrival fixture. The trace does not expose the exact floating phase of each row.

The shared atlas keeps the same source Image identity and phase contract. It uses one owner-context RGBA8 texture and FBO bounded by the existing pixel budget. Each hit keeps its Y slot. Misses fit into free vertical spans and write with strict 1:1 SRC on one BOTTOM_LEFT Skija surface. One flush and checked submit publish all of that frame's writes. The presenter uses the same ordered quad offsets, flipping Y only for the GPU atlas. It draws the original Skija rows if the requested set does not fit or a source cannot use the atlas. It does not move a live hit to recover space.

For the atlas candidate use --gpu-ink --shared-atlas on the same raw HUD replay. This requires one actual submit for each batch with writes and none for the position-only reuse case. The previously verified examples and timings apply to the per-row GPU targets. The shared atlas must pass its own raw replay and subsequent independently coordinated timing.

### Shared atlas native qualification and animated timing

The exact candidate (SHA-256 0c33cfe997b773d452c36ff53d0b5ade833b58e4203e123e457d5ce5345c92d9) passed the odd raw capture at build/r3-native-chat-hud/runs/gpu-shared-atlas-odd-1796658981505. Seven comparisons over the host, row layer and complete HUD covered 77,246,484 RGBA bytes with zero differences. A new message wrote five rows in one submit. Repositioning reused five rows with no writes or submit. The entire row route recorded zero readPixels.

The matched devices, JVM arguments and artifacts for the subsequent animated ten-second pairs are recorded in build/r3-native-chat-hud/timing/shared-atlas-timing-clean-1796705252676-first and -reverse. All four independent clients received seven real messages through the original animated HUD route.

| p95 in ms, off to on | Off then on | On then off |
| --- | ---: | ---: |
| Full HUD, all frames | 0.9146 → 0.9528 | 1.1348 → 0.9685 |
| Full HUD, settled | 0.5606 → 0.2309 | 0.6325 → 0.2436 |
| Full HUD, first 250 ms after arrival | 1.1272 → 1.1591 | 1.4225 → 1.2276 |
| Full HUD, in motion | 1.1541 → 1.1736 | 1.4357 → 1.2526 |
| All frame intervals | 2.9193 → 2.8694 | 3.0397 → 2.9350 |

The enabled runs bypassed the full HUD pass on 3,371 of 3,380 and 3,360 of 3,368 eligible frames. Both recorded 35 row writes in seven submissions and zero readbacks, including warm-up. The seven publication frames per arm peaked at 0.8266 and 0.6818 ms for the full HUD. In the earlier independent per-row GPU runs, that cohort peaked at 2.4582 and 2.4934 ms. This comparison across versions is observational. The exact same-package atlas pairs show that the all-frame HUD gain is still order-dependent.

In the retained local candidate directory, run-animated-timing.ps1 validates both arms by default. With an assigned GPU slot, pass -Launch. It uses the frozen candidate and existing probe without compiling either.
