package com.atom.chat.render;

import java.util.ArrayList;
import java.util.List;

/** An ordered description of immutable row images actually drawn by Skija. */
record ChatHudRetainedStamp(float density, Bounds clip, Bounds deviceClip, List<Ink> ink) {
    record Bounds(float left, float top, float right, float bottom) {
        boolean valid() {
            return Float.isFinite(left) && Float.isFinite(top) && Float.isFinite(right)
                    && Float.isFinite(bottom) && right > left && bottom > top;
        }
    }

    record RowTraits(boolean systemText, boolean settled, boolean opaque, boolean avatar,
                     boolean mediaOrItems, boolean animatedText, boolean supplementalInk) {
        boolean eligible() {
            return systemText && settled && opaque && !avatar && !mediaOrItems && !animatedText && !supplementalInk;
        }
    }

    private record RasterVersion(Object token) {
        @Override public boolean equals(Object other) {
            return other instanceof RasterVersion version && token == version.token;
        }

        @Override public int hashCode() {
            return System.identityHashCode(token);
        }
    }

    private record Ink(RasterVersion version, Bounds destination) {}

    static final class Builder {
        private final float density;
        private final Bounds clip;
        private final Bounds deviceClip;
        private final int expectedRows;
        private final ArrayList<Ink> painted = new ArrayList<>();
        private boolean incomplete;

        Builder(float density, Bounds clip, Bounds deviceClip, int expectedRows) {
            this.density = density;
            this.clip = clip;
            this.deviceClip = deviceClip;
            this.expectedRows = expectedRows;
        }

        void drawn(Object version, float left, float top, float right, float bottom) {
            var destination = new Bounds(left, top, right, bottom);
            if (version == null || !destination.valid()) {
                incomplete = true;
                return;
            }
            painted.add(new Ink(new RasterVersion(version), destination));
        }

        ChatHudRetainedStamp finish() {
            if (incomplete || !Float.isFinite(density) || density <= 0F || !clip.valid() || !deviceClip.valid()
                    || expectedRows == 0 || painted.size() != expectedRows) return null;
            return new ChatHudRetainedStamp(density, clip, deviceClip, List.copyOf(painted));
        }
    }
}
