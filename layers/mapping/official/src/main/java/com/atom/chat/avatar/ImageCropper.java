package com.atom.chat.avatar;

import com.atom.chat.render.CornerGeometry;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.font.FontManager;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.ui.Animations;
import com.atom.lib.design.atomchat.AppIcons;
import com.atom.chat.ui.ConfirmationSurface;
import com.atom.chat.ui.PressScale;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.UiMotion;
import com.atom.chat.ui.PanelEditorModel.Handle;
import com.atom.chat.wallpaper.WallpaperComposition;
import com.atom.chat.wallpaper.WallpaperComposition.Direction;
import com.atom.chat.wallpaper.WallpaperImage;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.lib.design.atomchat.UiTokens;
import static com.atom.lib.design.atomchat.UiTokens.s;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.EncodedImageFormat;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.PaintStrokeJoin;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.util.function.Consumer;

/** Modal image editing for avatars, the profile banner and the active wallpaper source. */
public final class ImageCropper {
    private static final int OUT_MAX = 1024;
    private static final int AVATAR_OUT = 256;
    private static final long DOUBLE_CLICK_MS = 300L;

    /** Receives the cropped PNG; runs on the render thread. */
    public interface Callback {
        void onConfirm(String targetId, byte[] pngBytes);

        void onCancel(String targetId);
    }

    private final Callback callback;
    private Consumer<byte[]> publicAvatarCallback;
    private WallpaperCropEdit wallpaper;
    private WallpaperCommit wallpaperCommit;
    private String wallpaperFileName;
    private byte[] wallpaperBytes;
    private Handle heldGrip;
    private UiLayout.Rect gripStart;
    private UiLayout.Rect preparedArea;
    private boolean draggingZoom;

    @FunctionalInterface
    public interface WallpaperCommit {
        boolean save(byte[] bytes, String fileName, WallpaperComposition composition);
    }

    private int decodeGeneration;
    private volatile Image decoded;
    private volatile boolean decodeFailed;
    private int decodeW;
    private int decodeH;

    private boolean active;
    private boolean circle;
    private String targetId = "";
    /** Frame size (circle diameter) or aspect pair (rect mode). */
    private float frameW;
    private float frameH;
    private float anim;
    private boolean closing;
    private boolean transformReady;
    private long lastFrameMs = System.currentTimeMillis();

    private float scale;
    private float offX;
    private float offY;
    private boolean dragging;
    private float dragStartX;
    private float dragStartY;
    private float offStartX;
    private float offStartY;
    private long lastClickMs;

    private float btnHoverCheck;
    private float btnHoverClose;
    /** One bounce per round key. Each key follows its captured press. */
    private final PressScale cancelScale = PressScale.bounce();
    private final PressScale confirmScale = PressScale.bounce();
    private final ConfirmationSurface.Button portraitButton = new ConfirmationSurface.Button();
    private final ConfirmationSurface.Button landscapeButton = new ConfirmationSurface.Button();
    private Direction heldDirection;

    public ImageCropper(Callback callback) {
        this.callback = callback;
    }

    /**
     * Opens the cropper for a freshly picked file; decodes off-thread.
     *
     * @param circle true → circular frame sized {@code frameW} px
     * @param frameW circle mode: frame diameter; rect mode: aspect width
     * @param frameH rect mode: aspect height (ignored in circle mode)
     */
    private enum PointerAction { CONFIRM, CANCEL }
    private record PointerId(Object opening, PointerAction action) {}
    private Object opening = new Object();
    private PointerAction heldAction;
    private boolean pointerMoved;

    public void openPublicChatAvatar(java.nio.file.Path source, Consumer<byte[]> receive) {
        open(source, true, 1, 1, "", receive, null, null, null);
    }

    public void open(java.nio.file.Path source, boolean circle, float frameW, float frameH, String targetId) {
        open(source, circle, frameW, frameH, targetId, null, null, null, null);
    }

    public void openWallpaper(java.nio.file.Path source, Direction direction, WallpaperComposition composition,
                              WallpaperCommit commit) {
        open(source, false, 1, 1, "wallpaper", null, direction, composition, commit);
    }

    private void open(java.nio.file.Path source, boolean circle, float frameW, float frameH,
                      String targetId, Consumer<byte[]> receive, Direction direction,
                      WallpaperComposition composition, WallpaperCommit commit) {
        release();
        publicAvatarCallback = receive;
        if (commit != null) {
            wallpaper = new WallpaperCropEdit(direction, composition);
            wallpaperCommit = commit;
            wallpaperFileName = source == null ? null : source.getFileName().toString();
        }
        opening = new Object();
        heldAction = null;
        heldDirection = null;
        active = true;
        this.circle = circle;
        this.targetId = targetId != null ? targetId : "";
        this.frameW = frameW;
        this.frameH = circle ? frameW : frameH;
        dragging = false;
        anim = 0.0F;
        transformReady = false;
        if (source == null || !Files.isRegularFile(source)) {
            decodeFailed = true;
            return;
        }

        final int generation = decodeGeneration;
        Thread worker = new Thread(() -> {
            Image result = null;
            byte[] bytes = null;
            try {
                if (commit != null) {
                    bytes = WallpaperStore.readCropSource(source);
                    result = WallpaperImage.downscale(Image.makeFromEncoded(bytes), WallpaperImage.MAX_DIM);
                } else {
                    result = downscale(Image.makeFromEncoded(Files.readAllBytes(source)));
                }
            } catch (java.io.IOException | RuntimeException | LinkageError failure) {
                com.atom.chat.AtomChat.LOGGER.warn(
                        com.atom.chat.diagnostics.AtomChatLog.message("resource", "Could not decode crop image"), failure);
                // Report failure on the render thread, where the modal and its owner live.
            }
            publishDecode(generation, result, bytes);
        }, "AtomChat-CropDecode");
        worker.setDaemon(true);
        worker.start();
    }

    private synchronized void publishDecode(int generation, Image result, byte[] bytes) {
        if (generation != decodeGeneration) {
            if (result != null) result.close();
            return;
        }
        if (result == null) {
            decodeFailed = true;
            return;
        }
        decodeW = result.getWidth();
        decodeH = result.getHeight();
        wallpaperBytes = bytes;
        decoded = result;
    }

    public boolean isActive() {
        return active;
    }

    /** The server form takes back keyboard input as soon as its avatar crop ends. */
    public boolean capturesKeyboard() {
        return active && (!closing || publicAvatarCallback == null);
    }

    public void cancel() {
        if (closing) {
            return;
        }
        // Retain the bitmap through the fade and mark the request complete before notifying its owner.
        beginClose();
        if (publicAvatarCallback != null) publicAvatarCallback.accept(null);
        else callback.onCancel(targetId);
    }

    private void beginClose() {
        closing = true;
        dragging = false;
    }

    /**
     * Screen teardown: close the decoded bitmap even if the closing animation
     * never got to run (closing the screen mid-crop used to leave up to 4 MB
     * of pixels to the finalizer).
     */
    public void release() {
        Consumer<byte[]> pending = active && !closing ? publicAvatarCallback : null;
        finishClose();
        if (pending != null) pending.accept(null);
    }

    private void finishClose() {
        publicAvatarCallback = null;
        wallpaper = null;
        wallpaperCommit = null;
        wallpaperFileName = null;
        preparedArea = null;
        endDrag();
        active = false;
        closing = false;
        dragging = false;
        discardDecode();
    }

    private synchronized void discardDecode() {
        decodeGeneration++;
        wallpaperBytes = null;
        if (decoded != null) {
            decoded.close();
            decoded = null;
        }
        decodeFailed = false;
    }

    private void resetToBase(UiLayout.Rect panel) {
        scale = baseScaleAt(panel);
        offX = frameCx(panel);
        offY = frameCy(panel);
    }

    /**
     * Base (minimum cover) scale computed from the frame as actually rendered
     * (circle diameter / panel-fitted rect), never from the raw stored aspect —
     * the two diverge for the avatar (circle ignores the stored size) and the
     * wallpaper (the stored 440x780 is fitted into 62% of the panel), and a
     * mismatch either hides the image entirely (scale 0) or pins the zoom to a
     * level that only shows a small slice of it.
     */
    private float baseScaleAt(UiLayout.Rect panel) {
        return CropMath.baseScale(decodeW, decodeH, 2.0F * frameRx(panel), 2.0F * frameRy(panel));
    }

    private boolean showsZoom() { return circle || wallpaper != null; }

    private UiLayout.Rect frameArea(UiLayout.Rect panel) {
        return showsZoom() ? CropControls.workArea(panel, wallpaper != null) : panel;
    }

    private void prepareTransform(UiLayout.Rect panel) {
        var area = frameArea(panel);
        if (!transformReady || !area.equals(preparedArea)) {
            if (preparedArea != null) endDrag();
            if (wallpaper != null) wallpaper.layout(area, decodeW, decodeH, CropControls.aspectFor(panel, wallpaper.direction()));
            else if (!transformReady || circle) {
                if (transformReady && preparedArea != null) {
                    float oldCx = preparedArea.x() + preparedArea.w() / 2;
                    float oldCy = preparedArea.y() + preparedArea.h() / 2;
                    float resize = Math.min(area.w(), area.h()) / Math.min(preparedArea.w(), preparedArea.h());
                    scale *= resize;
                    offX = frameCx(panel) + (offX - oldCx) * resize;
                    offY = frameCy(panel) + (offY - oldCy) * resize;
                } else resetToBase(panel);
            }
            transformReady = true;
            preparedArea = area;
        }
    }

    private float frameCx(UiLayout.Rect panel) {
        if (wallpaper != null && wallpaper.frame() != null) return wallpaper.frame().x() + wallpaper.frame().w() / 2;
        var area = frameArea(panel);
        return area.x() + area.w() / 2;
    }

    private float frameCy(UiLayout.Rect panel) {
        if (wallpaper != null && wallpaper.frame() != null) return wallpaper.frame().y() + wallpaper.frame().h() / 2;
        var area = frameArea(panel);
        return area.y() + area.h() / 2;
    }

    /** Circle radius, or the rect frame's half width. */
    private float frameRx(UiLayout.Rect panel) {
        if (wallpaper != null && wallpaper.frame() != null) return wallpaper.frame().w() / 2;
        if (circle) {
            var area = frameArea(panel);
            return Math.min(area.w(), area.h()) * CropControls.AVATAR_RADIUS_FRACTION;
        }
        float maxW = panel.w() * 0.62F;
        float maxH = panel.h() * 0.62F;
        float w = Math.min(maxW, maxH * frameW / frameH);
        return w / 2.0F;
    }

    /** Circle radius, or the rect frame's half height. */
    private float frameRy(UiLayout.Rect panel) {
        if (wallpaper != null && wallpaper.frame() != null) return wallpaper.frame().h() / 2;
        if (circle) {
            return frameRx(panel);
        }
        return frameRx(panel) * frameH / frameW;
    }

    private float buttonRadius(UiLayout.Rect panel) {
        return showsZoom() ? Math.min(s(24), Math.min(panel.w(), panel.h()) * .085F) : s(24);
    }

    private float btnCy(UiLayout.Rect panel) {
        float bottom = showsZoom() ? Math.min(s(wallpaper != null ? 48 : 56), panel.h() * .12F) : s(56);
        return panel.bottom() - bottom;
    }

    private float buttonOffset(UiLayout.Rect panel) {
        return showsZoom() ? Math.min(s(36), panel.w() * .19F) : s(36);
    }

    private float confirmCx(UiLayout.Rect panel) {
        return panel.x() + panel.w() / 2 + buttonOffset(panel);
    }

    private float cancelCx(UiLayout.Rect panel) {
        return panel.x() + panel.w() / 2 - buttonOffset(panel);
    }

    private boolean inButton(float vmx, float vmy, float bxCx, UiLayout.Rect panel) {
        float r = buttonRadius(panel);
        float cy = btnCy(panel);
        float dx = vmx - bxCx;
        float dy = vmy - cy;
        return dx * dx + dy * dy <= r * r;
    }

    public com.atom.chat.ui.input.ClickTarget clickTarget(float x, float y, int button, UiLayout.Rect panel) {
        if (!isActive()) return null;
        if (button != 0 || closing) return com.atom.chat.ui.input.ClickTarget.blocked();
        PointerAction action;
        if (inButton(x, y, confirmCx(panel), panel)) action = PointerAction.CONFIRM;
        else if (inButton(x, y, cancelCx(panel), panel)) action = PointerAction.CANCEL;
        else return null;
        return new com.atom.chat.ui.input.ClickTarget(new PointerId(opening, action),
                () -> heldAction = action, () -> heldAction = null,
                action == PointerAction.CONFIRM ? () -> confirm(panel) : this::cancel);
    }

    /** A press on the crop canvas arms continuous panning. */
    public void onClick(float vmx, float vmy, UiLayout.Rect panel) {
        if (closing || !panel.contains(vmx, vmy) || decoded == null || !transformReady) return;
        if (wallpaper != null) {
            for (Direction direction : Direction.values()) {
                if (CropControls.directionButton(panel, direction).contains(vmx, vmy)) {
                    endDrag();
                    heldDirection = direction;
                    wallpaper.select(direction, CropControls.aspectFor(panel, direction));
                    return;
                }
            }
        }
        if (showsZoom() && CropControls.onZoomTrack(panel, wallpaper != null, vmx, vmy)) {
            draggingZoom = true;
            lastClickMs = 0;
            updateZoom(panel, vmy);
            return;
        }
        if (wallpaper != null) {
            heldGrip = wallpaper.handle(vmx, vmy);
            gripStart = wallpaper.frame();
        }
        dragging = true;
        pointerMoved = false;
        dragStartX = vmx;
        dragStartY = vmy;
        offStartX = wallpaper == null ? offX : wallpaper.imageX();
        offStartY = wallpaper == null ? offY : wallpaper.imageY();
    }

    /** Continues a pan; coordinates are virtual UI space. */
    public void onDrag(float vmx, float vmy, UiLayout.Rect panel) {
        if (closing || decoded == null || !transformReady) return;
        if (draggingZoom) {
            updateZoom(panel, vmy);
            return;
        }
        if (!dragging) return;
        pointerMoved = true;
        if (wallpaper != null) {
            if (heldGrip != null) wallpaper.resize(heldGrip, gripStart, vmx - dragStartX, vmy - dragStartY);
            else wallpaper.pan(offStartX + vmx - dragStartX, offStartY + vmy - dragStartY);
            return;
        }
        float[] p = CropMath.clampCover(decodeW, decodeH, scale,
                frameCx(panel), frameCy(panel), frameRx(panel), frameRy(panel),
                offStartX + (vmx - dragStartX), offStartY + (vmy - dragStartY));
        offX = p[0];
        offY = p[1];
    }

    public void endDrag() {
        heldDirection = null;
        heldGrip = null;
        draggingZoom = false;
        dragging = false;
        pointerMoved = false;
        lastClickMs = 0;
    }

    public void releasePointer(UiLayout.Rect panel) {
        if (draggingZoom || heldGrip != null || heldDirection != null) {
            endDrag();
            return;
        }
        if (!dragging) return;
        dragging = false;
        if (pointerMoved || closing || decoded == null || !transformReady) {
            lastClickMs = 0;
            return;
        }
        long now = System.currentTimeMillis();
        if (lastClickMs != 0 && now - lastClickMs < DOUBLE_CLICK_MS) {
            lastClickMs = 0;
            if (wallpaper != null) wallpaper.reset(CropControls.aspectFor(panel, wallpaper.direction()));
            else resetToBase(panel);
        } else {
            lastClickMs = now;
        }
    }

    /** Wheel zoom anchored at the frame centre; consumes the event. */
    public void onScroll(UiLayout.Rect panel, double verticalAmount) {
        if (closing || decoded == null || !transformReady) {
            return;
        }
        if (verticalAmount == 0 || (showsZoom() && (dragging || draggingZoom))) return;
        zoom(panel, verticalAmount > 0 ? CropMath.WHEEL_STEP : 1F / CropMath.WHEEL_STEP);
    }

    private void updateZoom(UiLayout.Rect panel, float y) {
        float base = wallpaper != null ? wallpaper.baseScale() : baseScaleAt(panel);
        float current = wallpaper != null ? wallpaper.scale() : scale;
        zoom(panel, CropControls.zoomAt(panel, wallpaper != null, y, base) / current);
    }

    private void zoom(UiLayout.Rect panel, float factor) {
        if (wallpaper != null) {
            wallpaper.zoom(factor);
            return;
        }
        float base = baseScaleAt(panel);
        float[] p = CropMath.zoomAtCentre(decodeW, decodeH, scale,
                frameCx(panel), frameCy(panel), frameRx(panel), frameRy(panel),
                offX, offY, factor, base);
        scale = p[0];
        offX = p[1];
        offY = p[2];
    }

    private void confirm(UiLayout.Rect panel) {
        if (decoded == null || !transformReady) {
            return;
        }
        if (wallpaper != null) {
            if (wallpaperCommit.save(wallpaperBytes, wallpaperFileName, wallpaper.composition())) beginClose();
            return;
        }
        float rx = frameRx(panel);
        float ry = frameRy(panel);
        float[] sq = CropMath.visibleRect(decodeW, decodeH, scale,
                frameCx(panel), frameCy(panel), rx, ry, offX, offY);
        int outW;
        int outH;
        if (publicAvatarCallback != null) {
            outW = com.atom.chat.pack.PublicChatAvatar.SIZE;
            outH = outW;
        } else if (circle) {
            outW = AVATAR_OUT;
            outH = AVATAR_OUT;
        } else {
            float down = Math.min(1.0F, (float) OUT_MAX / Math.max(sq[2], sq[3]));
            outW = Math.max(1, Math.round(sq[2] * down));
            outH = Math.max(1, Math.round(sq[3] * down));
        }
        byte[] bytes;
        try (Surface surface = Surface.makeRasterN32Premul(outW, outH)) {
            Canvas canvas = surface.getCanvas();
            try (Paint paint = new Paint().setAntiAlias(true)) {
                canvas.drawImageRect(decoded,
                        Rect.makeXYWH(sq[0], sq[1], sq[2], sq[3]),
                        Rect.makeXYWH(0, 0, outW, outH),
                        SamplingMode.LINEAR, paint, false);
            }
            try (Image snapshot = surface.makeImageSnapshot();
                 io.github.humbleui.skija.Data data = snapshot.encodeToData(EncodedImageFormat.PNG)) {
                bytes = data.getBytes();
            }
        } catch (RuntimeException | LinkageError ignored) {
            cancel();
            return;
        }
        beginClose();
        if (publicAvatarCallback != null) publicAvatarCallback.accept(bytes);
        else callback.onConfirm(targetId, bytes);
    }

    public void render(Canvas canvas, UiLayout.Rect panel, float vmx, float vmy) {
        if (!active) {
            return;
        }
        if (decodeFailed && !closing) cancel();
        long now = System.currentTimeMillis();
        float dt = Math.min(50.0F, Math.max(1.0F, now - lastFrameMs));
        lastFrameMs = now;
        // Symmetric fade-out (0.1.10 audit): the close request reverses the
        // open curve; the overlay stays active so it keeps swallowing input
        // until the fade has fully played.
        anim = UiMotion.approach(anim, closing ? 0.0F : 1.0F, dt, Animations.ms(UiMotion.POPUP_MS));
        if (closing && anim <= 0.02F) {
            finishClose();
            return;
        }
        if (anim < 0.01F) {
            return;
        }

        Image image = decoded;
        if (image != null) prepareTransform(panel);
        float panelW = panel.w();
        float panelH = panel.h();
        float cx = frameCx(panel);
        float cy = frameCy(panel);
        float rx = frameRx(panel);
        float ry = frameRy(panel);
        int alpha = (int) (255.0F * anim);

        canvas.save();
        try {
            com.atom.chat.ui.PanelBackground.clipInterior(canvas, panel);
            CornerGeometry.drawRoundedRect(canvas, panel.x(), panel.y(), panelW, panelH,
                    UiTokens.modalBackdropRadius(AtomChatAppearance.theme()), Color.makeARGB((int) (200.0F * anim), 8, 9, 14));

            if (image != null) {
                float imageScale = wallpaper == null ? scale : wallpaper.scale();
                float imageX = wallpaper == null ? offX : wallpaper.imageX();
                float imageY = wallpaper == null ? offY : wallpaper.imageY();
                // offX/offY is the image centre in absolute virtual coords.
                float left = imageX - decodeW * imageScale / 2.0F;
                float top = imageY - decodeH * imageScale / 2.0F;
                canvas.save();
                CornerGeometry.clip(canvas, panel.x(), panel.y(), panelW, panelH, UiTokens.modalBackdropRadius(AtomChatAppearance.theme()));
                try (Paint paint = new Paint().setAntiAlias(true)) {
                    canvas.drawImageRect(image,
                            Rect.makeXYWH(0, 0, decodeW, decodeH),
                            Rect.makeXYWH(left, top, decodeW * imageScale, decodeH * imageScale),
                            SamplingMode.LINEAR, paint, false);
                } finally {
                    canvas.restore();
                }

                // Use the same contour for the dimmer and the visible crop ring.
                var cropBounds = Rect.makeXYWH(cx - rx, cy - ry, 2F * rx, 2F * ry);
                canvas.save();
                try (Paint dim = new Paint().setColor(Color.makeARGB((int) (150F * anim), 0, 0, 0))) {
                    RRect opening = circle ? RRect.makeOvalXYWH(cropBounds.getLeft(), cropBounds.getTop(),
                            cropBounds.getWidth(), cropBounds.getHeight())
                            : RRect.makeXYWH(cropBounds.getLeft(), cropBounds.getTop(), cropBounds.getWidth(), cropBounds.getHeight(), wallpaper == null ? s(12) : 0);
                    CornerGeometry.clipRRect(canvas, opening, io.github.humbleui.skija.ClipMode.DIFFERENCE, true);
                    canvas.drawRect(Rect.makeXYWH(panel.x(), panel.y(), panelW, panelH), dim);
                } finally {
                    canvas.restore();
                }
            }

            if (wallpaper == null) try (Paint ring = new Paint().setColor(Color.makeARGB(alpha, 255, 255, 255))
                    .setMode(PaintMode.STROKE).setStrokeWidth(s(2)).setAntiAlias(true)) {
                if (circle) {
                    canvas.drawOval(Rect.makeXYWH(cx - rx, cy - ry, 2.0F * rx, 2.0F * ry), ring);
                } else {
                    CornerGeometry.drawRRect(canvas, RRect.makeXYWH(cx - rx, cy - ry, 2.0F * rx, 2.0F * ry, s(12)), ring);
                }
            }

            if (image != null && showsZoom()) {
                float zoomLevel = wallpaper == null ? scale / baseScaleAt(panel) : wallpaper.scale() / wallpaper.baseScale();
                CropControls.drawZoom(canvas, panel, wallpaper != null, zoomLevel, alpha);
                if (wallpaper != null) {
                    CropControls.drawWallpaperGuides(canvas, image, wallpaper, panel, alpha);
                    for (Direction direction : Direction.values()) {
                        String key = direction == Direction.PORTRAIT ? "atomchat.crop.portrait" : "atomchat.crop.landscape";
                        var button = direction == Direction.PORTRAIT ? portraitButton : landscapeButton;
                        var bounds = CropControls.directionButton(panel, direction);
                        button.hold(heldDirection == direction);
                        button.drawModal(canvas, bounds, Component.translatable(key).getString(), wallpaper.direction() == direction,
                                false, false, bounds.contains(vmx, vmy), dt, anim);
                    }
                }
            }
            float cxCancel = cancelCx(panel);
            float cxConfirm = confirmCx(panel);
            float cyButtons = btnCy(panel);
            // The scaled shapes are the s(24)-radius round keys themselves.
            cancelScale.update(inButton(vmx, vmy, cxCancel, panel), heldAction == PointerAction.CANCEL, dt, Animations.enabled(),
                    buttonRadius(panel) * 2.0F);
            confirmScale.update(inButton(vmx, vmy, cxConfirm, panel), heldAction == PointerAction.CONFIRM, dt, Animations.enabled(),
                    buttonRadius(panel) * 2.0F);
            cancelScale.begin(canvas, cxCancel, cyButtons);
            try {
                drawRoundButton(canvas, cxCancel, cyButtons,
                        AppIcons.ICON_CLOSE_PATH, btnHoverClose, alpha, buttonRadius(panel));
            } finally {
                canvas.restore();
            }
            confirmScale.begin(canvas, cxConfirm, cyButtons);
            try {
                drawRoundButton(canvas, cxConfirm, cyButtons,
                        AppIcons.ICON_CHECK_PATH, btnHoverCheck, alpha, buttonRadius(panel));
            } finally {
                canvas.restore();
            }

            if (image == null) {
                Font font = FontManager.font(UiTokens.PROFILE_ROW_FONT);
                SkiaFontRenderer.drawTextCentered(canvas, font,
                        Component.translatable("atomchat.profile.crop.loading").getString(),
                        cx, cy, Color.makeARGB(alpha, 255, 255, 255));
            }
        } finally {
            canvas.restore();
        }

        btnHoverCheck = UiMotion.approach(btnHoverCheck,
                inButton(vmx, vmy, confirmCx(panel), panel) ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
        btnHoverClose = UiMotion.approach(btnHoverClose,
                inButton(vmx, vmy, cancelCx(panel), panel) ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
    }

    private void drawRoundButton(Canvas canvas, float cx, float cy, Path icon, float hover, int alpha, float r) {
        float radius = UiTokens.radius(r / UiTokens.SCALE, AtomChatAppearance.theme());
        com.atom.chat.render.SoftShadow.drawRounded(canvas, cx - r, cy - r, 2.0F * r, 2.0F * r, radius, s(6),
                // The button fades itself (no alpha layer above it),
                // so the shadow rides the same fade instead of
                // hard-cutting at the last frame.
                UiTokens.withAlpha(UiTokens.CHROME_SHADOW, 100.0F * alpha / 255.0F));
        CornerGeometry.drawRoundedRect(canvas, cx - r, cy - r, 2.0F * r, 2.0F * r, radius,
                Color.makeARGB((int) (0.92F * alpha), 35, 39, 47));
        if (hover > 0.01F) {
            CornerGeometry.drawRoundedRect(canvas, cx - r, cy - r, 2.0F * r, 2.0F * r, radius,
                    Color.makeARGB((int) (60.0F * hover), 255, 255, 255));
        }
        float size = r;
        Rect b = icon.getBounds();
        if (b == null || b.isEmpty()) {
            return;
        }
        float sc = size / Math.max(b.getWidth(), b.getHeight());
        canvas.save();
        try {
            canvas.translate(cx - (b.getLeft() + b.getRight()) / 2.0F * sc,
                    cy - (b.getTop() + b.getBottom()) / 2.0F * sc);
            canvas.scale(sc, sc);
            try (Paint paint = new Paint().setColor(Color.makeARGB(alpha, 255, 255, 255))
                    .setAntiAlias(true).setMode(PaintMode.STROKE)
                    .setStrokeWidth(1.5F / sc)
                    .setStrokeCap(PaintStrokeCap.ROUND)
                    .setStrokeJoin(PaintStrokeJoin.ROUND)) {
                canvas.drawPath(icon, paint);
            }
        } finally {
            canvas.restore();
        }
    }

    /** Longest side capped at 1024 — plenty for a 256px output at 4x zoom. */
    private static Image downscale(Image source) {
        if (source == null) {
            return null;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        float sc = Math.min(1.0F, Math.min(1024.0F / w, 1024.0F / h));
        if (sc >= 0.999F) {
            return source;
        }
        int tw = Math.max(1, Math.round(w * sc));
        int th = Math.max(1, Math.round(h * sc));
        try (source; Surface surface = Surface.makeRasterN32Premul(tw, th)) {
            Canvas canvas = surface.getCanvas();
            try (Paint paint = new Paint().setAntiAlias(true)) {
                canvas.drawImageRect(source,
                        Rect.makeXYWH(0, 0, w, h),
                        Rect.makeXYWH(0, 0, tw, th),
                        SamplingMode.LINEAR, paint, false);
            }
            return surface.makeImageSnapshot();
        }
    }
}
