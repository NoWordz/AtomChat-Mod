package com.atom.chat.avatar;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CropMathTest {

    @Test
    void previewAspectTracksTheSelectedOrientationAndKeepsSquarePanelsSquare() {
        var portrait = com.atom.chat.wallpaper.WallpaperComposition.Direction.PORTRAIT;
        var landscape = com.atom.chat.wallpaper.WallpaperComposition.Direction.LANDSCAPE;
        var phone = new com.atom.chat.ui.UiLayout.Rect(0, 0, 300, 600);
        var square = new com.atom.chat.ui.UiLayout.Rect(0, 0, 500, 500);
        assertEquals(0.5, CropControls.aspectFor(phone, portrait), 0.0001);
        assertEquals(2.0, CropControls.aspectFor(phone, landscape), 0.0001);
        assertEquals(1.0, CropControls.aspectFor(square, portrait), 0.0001);
        assertEquals(1.0, CropControls.aspectFor(square, landscape), 0.0001);
    }

    @Test
    void addingTheRightHandZoomControlPreservesTheNormalAvatarComposition() {
        var phone = new com.atom.chat.ui.UiLayout.Rect(30, 20, 600, 1048);
        assertEquals(phone, CropControls.workArea(phone, false));
        var narrow = new com.atom.chat.ui.UiLayout.Rect(30, 20, 75, 300);
        var limited = CropControls.workArea(narrow, false);
        assertTrue(limited.w() < narrow.w());
        assertEquals(narrow.x() + narrow.w() / 2, limited.x() + limited.w() / 2, 0.0001);
    }
    private static final float EPS = 1e-4F;

    @Test
    void baseScaleCoversFrameWithShortSide() {
        // 800x400 image, 200x200 frame: short side 400 must span the frame.
        assertEquals(0.5F, CropMath.baseScale(800, 400, 200, 200), EPS);
        assertEquals(1.0F, CropMath.baseScale(200, 400, 200, 200), EPS);
        // 400x400 image over a 400x200 frame: scale 1 already covers both axes.
        assertEquals(1.0F, CropMath.baseScale(400, 400, 400, 200), EPS);
    }

    @Test
    void clampScaleBoundsZoomRange() {
        float base = 1.0F;
        assertEquals(1.0F, CropMath.clampScale(0.1F, base), EPS);
        assertEquals(4.0F, CropMath.clampScale(99.0F, base), EPS);
        assertEquals(2.5F, CropMath.clampScale(2.5F, base), EPS);
    }

    @Test
    void clampCoverConfinesPan() {
        // 400x400 image at scale 1 (half=200), frame r=100 at (200,200):
        // the centre may slide within [c+r-half, c-r+half] = [100, 300].
        float[] p = CropMath.clampCover(400, 400, 1.0F, 200, 200, 100, 100, 999, -999);
        assertEquals(300.0F, p[0], EPS);
        assertEquals(100.0F, p[1], EPS);
    }

    @Test
    void clampCoverRectFrameConstrainsPerAxis() {
        // 800x400 image (hw=400/hh=200), frame halfW=200 / halfH=100 at
        // (200,200): X slides to 400, Y clamps to 300 (= c - ry + hh).
        float[] p = CropMath.clampCover(800, 400, 1.0F, 200, 200, 200, 100, 400, 999);
        assertEquals(400.0F, p[0], EPS);
        assertEquals(300.0F, p[1], EPS);
    }

    @Test
    void zoomAtCentreKeepsPointUnderCentrePinned() {
        float[] p = CropMath.zoomAtCentre(400, 400, 1.0F, 0, 0, 100, 100,
                100, 0, 2.0F, 0.5F);
        assertEquals(2.0F, p[0], EPS);
        // ux was -100 image px; new centre = 0 - (-100 * 2) = 200.
        assertEquals(200.0F, p[1], EPS);
        assertEquals(0.0F, p[2], EPS);
    }

    @Test
    void zoomClampsToRange() {
        float[] p = CropMath.zoomAtCentre(400, 400, 4.0F, 0, 0, 100, 100,
                0, 0, 2.0F, 1.0F);
        assertEquals(4.0F, p[0], EPS);
    }

    @Test
    void visibleRectMatchesGeometry() {
        // 400x400 image centred on the frame, scale 1, frame 200x200:
        // the frame sees image px (100..300) on both axes.
        float[] sq = CropMath.visibleRect(400, 400, 1.0F, 0, 0, 100, 100, 0, 0);
        assertEquals(100.0F, sq[0], EPS);
        assertEquals(100.0F, sq[1], EPS);
        assertEquals(200.0F, sq[2], EPS);
        assertEquals(200.0F, sq[3], EPS);
    }

    @Test
    void visibleRectClampsToImageBounds() {
        float[] sq = CropMath.visibleRect(400, 400, 4.0F, 0, 0, 100, 100, 700, 700);
        assertEquals(0.0F, sq[0], EPS);
        assertEquals(0.0F, sq[1], EPS);
        assertEquals(50.0F, sq[2], EPS);
        assertEquals(50.0F, sq[3], EPS);
        assertTrue(sq[0] + sq[2] <= 400 + EPS);
    }

    @Test
    void dragPositionIsContinuousAndUsesTheSameCoverBoundsAsWheelZoom() {
        float base = .37F;
        assertEquals(base, CropMath.scaleForPosition(-.1F, base), EPS);
        assertEquals(base * 4, CropMath.scaleForPosition(1.1F, base), EPS);
        assertEquals(base * 2.11F, CropMath.scaleForPosition(.37F, base), EPS);
        assertEquals(.37F, CropMath.positionForScale(base * 2.11F, base), EPS);
        assertEquals(1.12F, CropMath.WHEEL_STEP, EPS);
    }

    @Test
    void allEightWallpaperGripsCaptureAndKeepTheOpposingSidesAnchored() {
        var area = new com.atom.chat.ui.UiLayout.Rect(0, 0, 400, 300);
        var landscape = com.atom.chat.wallpaper.WallpaperComposition.Direction.LANDSCAPE;
        var portrait = com.atom.chat.wallpaper.WallpaperComposition.Direction.PORTRAIT;
        for (var handle : com.atom.chat.ui.PanelEditorModel.Handle.values()) {
            if (handle == com.atom.chat.ui.PanelEditorModel.Handle.MOVE) continue;
            var edit = new WallpaperCropEdit(landscape, null);
            edit.layout(area, 800, 600, 4.0 / 3);
            var start = edit.frame();
            var grip = com.atom.chat.ui.PanelEditorGeometry.grips(start).stream()
                    .filter(g -> g.handle() == handle).findFirst().orElseThrow();
            assertEquals(handle, edit.handle(grip.x(), grip.y()));

            boolean west = handle.name().contains("WEST");
            boolean east = handle.name().contains("EAST");
            boolean north = handle.name().contains("NORTH");
            boolean south = handle.name().contains("SOUTH");
            edit.resize(handle, start, west ? 20 : -20, north ? 20 : -20);
            var resized = edit.frame();
            assertEquals(start.x() + (west ? 20 : 0), resized.x(), EPS);
            assertEquals(start.right() - (east ? 20 : 0), resized.right(), EPS);
            assertEquals(start.y() + (north ? 20 : 0), resized.y(), EPS);
            assertEquals(start.bottom() - (south ? 20 : 0), resized.bottom(), EPS);

            var saved = edit.composition().landscape();
            edit.select(portrait, 9.0 / 16);
            edit.zoom(1.12F);
            assertEquals(saved, edit.composition().landscape());
            assertTrue(edit.composition().portrait().height() < 1);
            edit.select(landscape, 16.0 / 9);
            assertEquals(saved.width(), edit.sourceFrame().width(), EPS);
            assertEquals(saved.height(), edit.sourceFrame().height(), EPS);
        }
    }
}
