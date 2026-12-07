package com.atom.chat.wallpaper;

/** Crop frames in oriented source-image coordinates, independent of decode and viewport sizes. */
public record WallpaperComposition(Frame portrait, Frame landscape) {
    public enum Direction {
        PORTRAIT, LANDSCAPE;

        public static Direction of(float width, float height, Direction previous) {
            if (width > height) return LANDSCAPE;
            if (height > width) return PORTRAIT;
            return previous == null ? PORTRAIT : previous;
        }
    }

    public record Frame(double left, double top, double right, double bottom) {
        public static final Frame FULL = new Frame(0, 0, 1, 1);

        public Frame {
            if (!Double.isFinite(left) || !Double.isFinite(top) || !Double.isFinite(right)
                    || !Double.isFinite(bottom) || left < 0 || top < 0 || right > 1 || bottom > 1
                    || right <= left || bottom <= top) {
                throw new IllegalArgumentException("Wallpaper crop must have positive area within the source");
            }
        }

        public double width() { return right - left; }

        public double height() { return bottom - top; }

        public Frame cover(int sourceW, int sourceH, double viewportAspect) {
            double sourceAspect = (double) sourceW / sourceH;
            double targetWidth = height() * viewportAspect / sourceAspect;
            if (targetWidth < width()) {
                double inset = (width() - targetWidth) / 2;
                return new Frame(left + inset, top, right - inset, bottom);
            }
            double targetHeight = width() * sourceAspect / viewportAspect;
            double inset = Math.max(0, (height() - targetHeight) / 2);
            return new Frame(left, top + inset, right, bottom - inset);
        }
    }

    public WallpaperComposition with(Direction direction, Frame frame) {
        return direction == Direction.LANDSCAPE ? new WallpaperComposition(portrait, frame)
                : new WallpaperComposition(frame, landscape);
    }

    public Frame frame(Direction direction) {
        Frame frame = direction == Direction.LANDSCAPE ? landscape : portrait;
        return frame == null ? Frame.FULL : frame;
    }
}
