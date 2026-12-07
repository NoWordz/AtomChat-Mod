package com.atom.chat.font;

import com.atom.chat.AtomChat;
import com.atom.lib.font.FontSource;
import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontVariation;
import io.github.humbleui.skija.FontStyle;
import io.github.humbleui.skija.FontMgr;
import io.github.humbleui.skija.Typeface;

import java.io.IOException;
import java.util.Locale;

/**
 * Loads and caches Skia fonts. Prefers a bundled open-source CJK font when present,
 * otherwise falls back to a system font so development can proceed without assets.
 */
public final class FontManager {
    /** Resource inside the locked AtomLib dependency. */
    private static final String BUNDLED_FONT = "/com/atom/lib/fonts/bundled-default.otf";
    /** True-bold face (same character set as the bundled regular) for headings. */
    private static final String BUNDLED_BOLD_FONT = "/com/atom/lib/fonts/bundled-default-bold.otf";
    /** Faux-bold for thin system fallback fonts; a real bundled font makes this redundant. */
    private static volatile boolean usingFallbackTypeface;
    /**
     * Published once, by whichever thread wins the load. {@code volatile} is the
     * hand-off: the background prewarm writes it, the render thread reads it on
     * the first frame without a lock. The actual decode is guarded by
     * {@link #LOAD_LOCK} so the two threads never decode two copies.
     */
    private static volatile Typeface defaultTypeface;
    private static volatile boolean boldLookupDone;
    private static volatile Typeface boldTypeface;
    private static final Object LOAD_LOCK = new Object();
    private static final java.util.concurrent.atomic.AtomicInteger SYNC_LOADS =
            new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.Map<String, Font> CACHE = new java.util.HashMap<>();
    private static final java.util.Map<String, Font> BOLD_CACHE = new java.util.HashMap<>();
    private static final java.util.Map<String, Font> MONOSPACE_CACHE = new java.util.HashMap<>();

    private FontManager() {
    }

    public static Typeface getDefaultTypeface() {
        Typeface cached = defaultTypeface;
        if (cached != null) {
            return cached;
        }
        synchronized (LOAD_LOCK) {
            cached = defaultTypeface;
            if (cached != null) {
                return cached;
            }
            // This is the cold, render-thread path: no prewarm finished in time.
            // It is deliberately still here so a slow/absent prewarm degrades to
            // exactly the previous behaviour instead of an empty or broken face.
            SYNC_LOADS.incrementAndGet();
            long started = com.atom.chat.diagnostics.FirstOpenBudget.active()
                    ? System.nanoTime() : 0L;
            cached = loadDefaultTypefaceLocked();
            defaultTypeface = cached;
            if (started != 0L) {
                com.atom.chat.diagnostics.FirstOpenBudget.addFont(System.nanoTime() - started);
            }
            return cached;
        }
    }

    /**
     * Loads the regular and bold bundled faces ahead of the first panel frame.
     *
     * <p>Safe to call from any thread: the work is file IO + Skia CPU typeface
     * decoding, no GL and no Skija {@code DirectContext}. The render thread may
     * call it too (tests, or a platform without a background scheduler); it is
     * idempotent and returns the published instance.
     *
     * @return the regular face, or null only when even the system-font fallback
     *         failed (the previous code would return null there as well)
     */
    public static Typeface prewarmBlocking() {
        synchronized (LOAD_LOCK) {
            if (defaultTypeface == null) {
                defaultTypeface = loadDefaultTypefaceLocked();
            }
            if (!boldLookupDone) {
                boldLookupDone = true;
                boldTypeface = loadBoldTypefaceLocked();
            }
            return defaultTypeface;
        }
    }

    /** The single bundled-first / system-fallback decode, callers hold {@link #LOAD_LOCK}. */
    private static Typeface loadDefaultTypefaceLocked() {
        // Bundled font first.
        try {
            Typeface face = mediumWeight(decodeTypeface(bundledSource(BUNDLED_FONT).read()));
            usingFallbackTypeface = false;
            AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Loaded bundled font {}"), BUNDLED_FONT);
            return face;
        } catch (Exception e) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Failed to load bundled font, falling back to system font"), e);
        }

        // System fallbacks. Windows first (unchanged), then the CJK fonts Linux
        // distributions ship, so a dev run without the bundled asset still gets
        // a readable face instead of the process default.
        usingFallbackTypeface = true;
        String[] candidates = {"Microsoft YaHei", "PingFang SC", "Noto Sans CJK SC", "Noto Sans SC",
                "WenQuanYi Micro Hei", "WenQuanYi Zen Hei", "Arial", "DejaVu Sans"};
        for (String name : candidates) {
            Typeface tf = FontMgr.getDefault().matchFamilyStyle(name, FontStyle.NORMAL);
            if (tf != null && !tf.getFamilyName().toLowerCase(Locale.ROOT).contains("arial") || tf != null && tf.getFamilyName().toLowerCase(Locale.ROOT).contains("yahei")) {
                AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Using system font {}"), tf.getFamilyName());
                return tf;
            }
            if (tf != null) {
                AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Using system font {}"), tf.getFamilyName());
                return tf;
            }
        }
        return FontMgr.getDefault().matchFamilyStyle(null, FontStyle.NORMAL);
    }

    /** True when the bundled face was unavailable and text is faux-bolded. */
    public static boolean usesSystemFallback() {
        return usingFallbackTypeface;
    }

    /** Synchronous (render-thread) loads so far. Test seam for the prewarm boundary. */
    static int syncLoadCount() {
        return SYNC_LOADS.get();
    }

    /** Test seam: zero the counter without touching the loaded face. */
    static void resetLoadCountersForTest() {
        SYNC_LOADS.set(0);
    }

    /** Older compatible AtomLib builds may not expose the resource factory. */
    private static FontSource bundledSource(String name) throws IOException {
        try {
            return FontSource.resource(name);
        } catch (NoSuchMethodError missingResourceFactory) {
            throw new IOException("Installed AtomLib does not expose the bundled font source", missingResourceFactory);
        }
    }

    /** Skija 0.143 returns null for rejected data; preserve the caller's fallback path. */
    public static Typeface decodeTypeface(byte[] bytes) throws IOException {
        try (Data data = Data.makeFromBytes(bytes)) {
            Typeface face = FontMgr.getDefault().makeFromData(data);
            if (face == null) {
                throw new IOException("Skija could not decode the bundled font");
            }
            return face;
        }
    }

    /** Variable fonts are cloned at Medium (wght 500) so text is not too thin. */
    static Typeface mediumWeight(Typeface face) {
        try {
            if (face.getVariations().length > 0) {
                return face.makeClone(new FontVariation("wght", 500));
            }
        } catch (Throwable t) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Variable font weight clone failed, using default instance"), t);
        }
        return face;
    }

    public static Font font(float size) {
        String key = size + "px";
        Font cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Font font = new Font(getDefaultTypeface(), size);
        if (usingFallbackTypeface) {
            font.setEmboldened(true);
        }
        CACHE.put(key, font);
        return font;
    }

    /**
     * A separate cached bold face for headings and labels that need more weight
     * than the regular medium body. Prefers the bundled true-bold file —
     * {@code setEmboldened(true)} is a stroke smear that looks mushy at small
     * sizes — and only falls back to faux-bold when that file is absent.
     */
    public static Font boldFont(float size) {
        String key = size + "px-bold";
        Font cached = BOLD_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Typeface bold = getBoldTypeface();
        if (bold != null) {
            Font font = new Font(bold, size);
            BOLD_CACHE.put(key, font);
            return font;
        }
        Font font = new Font(getDefaultTypeface(), size);
        font.setEmboldened(true);
        BOLD_CACHE.put(key, font);
        return font;
    }

    private static final class MonospaceFace {
        static final Typeface INSTANCE = load();

        private static Typeface load() {
            var manager = FontMgr.getDefault();
            for (String family : new String[]{"Consolas", "Menlo", "DejaVu Sans Mono", "Liberation Mono", "monospace"}) {
                var face = manager.matchFamilyStyle(family, FontStyle.NORMAL);
                if (face == null) continue;
                if (face.isFixedPitch()) return face;
                face.close();
            }
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource",
                    "No system monospace font for Markdown code, using the bundled font"));
            return getDefaultTypeface();
        }
    }

    public static Font monospaceFont(float size, boolean bold) {
        String key = size + "px-mono" + (bold ? "-bold" : "");
        return MONOSPACE_CACHE.computeIfAbsent(key,
                ignored -> new Font(MonospaceFace.INSTANCE, size).setEmboldened(bold));
    }

    /** Bundled true-bold typeface, or {@code null} when the file is missing. */
    private static Typeface getBoldTypeface() {
        if (boldLookupDone) {
            return boldTypeface;
        }
        synchronized (LOAD_LOCK) {
            if (boldLookupDone) {
                return boldTypeface;
            }
            long started = com.atom.chat.diagnostics.FirstOpenBudget.active()
                    ? System.nanoTime() : 0L;
            boldTypeface = loadBoldTypefaceLocked();
            boldLookupDone = true;
            if (started != 0L) {
                com.atom.chat.diagnostics.FirstOpenBudget.addFont(System.nanoTime() - started);
            }
            return boldTypeface;
        }
    }

    /** Callers hold {@link #LOAD_LOCK}. */
    private static Typeface loadBoldTypefaceLocked() {
        try {
            Typeface face = decodeTypeface(bundledSource(BUNDLED_BOLD_FONT).read());
            AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Loaded bundled bold font {}"), BUNDLED_BOLD_FONT);
            return face;
        } catch (Exception e) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Failed to load bundled bold font, falling back to faux bold"), e);
            return null;
        }
    }
}
