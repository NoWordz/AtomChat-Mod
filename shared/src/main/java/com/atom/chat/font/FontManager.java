package com.atom.chat.font;

import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatConfig;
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
    private static final Sizes CACHE = new Sizes();
    private static final Sizes MESSAGE_CACHE = new Sizes();
    private static final Sizes BOLD_CACHE = new Sizes();
    private static final java.util.Map<String, Font> MONOSPACE_CACHE = new java.util.HashMap<>();

    // Integer and quarter-point UI sizes dominate both HUD and screen paints. Index them without
    // formatting a key or rounding fractional editor sizes. Other sizes still use their exact value.
    private static final class Sizes {
        private final Font[] common = new Font[1024];
        private final java.util.Map<Float, Font> other = new java.util.HashMap<>();
        private final java.util.Map<Float, Font> systemOther = new java.util.HashMap<>();
        private int slot(float size, boolean system) {
            float scaled = size * 4;
            int index = (int) scaled;
            return scaled == index && index > 0 && index < 512 ? index + (system ? 512 : 0) : -1;
        }
        Font get(float size, boolean system) {
            int i = slot(size, system);
            return i < 0 ? (system ? systemOther : other).get(size) : common[i];
        }
        void put(float size, boolean system, Font font) {
            int i = slot(size, system);
            if (i < 0) (system ? systemOther : other).put(size, font);
            else common[i] = font;
        }
    }

    private FontManager() {
    }

    // Keep both sets alive: cached text runs can outlive the settings frame that changed the preference.
    private static final class SystemFaces {
        static final Typeface REGULAR = findSystemFace();
        static final Typeface BOLD = findSystemBold(REGULAR);
    }

    private static Typeface findSystemFace() {
        try {
            var manager = FontMgr.getDefault();
            // A number of UI labels are drawn directly, so the primary must cover Latin and Chinese.
            for (String name : new String[]{"Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC",
                    "sans-serif", "Noto Sans CJK SC", "Noto Sans SC", "WenQuanYi Micro Hei", null}) {
                var face = manager.matchFamilyStyle(name, FontStyle.NORMAL);
                if (face == null) continue;
                if (face.getUTF32Glyph('A') != 0 && face.getUTF32Glyph('中') != 0) {
                    AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("resource",
                            "Selected system font {}"), face.getFamilyName());
                    return face;
                }
                face.close();
            }
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource",
                    "No compatible system font, using bundled Noto"));
        } catch (RuntimeException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource",
                    "System font lookup failed, using bundled Noto"), failure);
        }
        return null;
    }

    private static Typeface findSystemBold(Typeface regular) {
        if (regular == null) return null;
        try {
            var face = FontMgr.getDefault().matchFamilyStyle(regular.getFamilyName(), FontStyle.BOLD);
            if (face != null) {
                if (face.isBold() && face.getUTF32Glyph('中') != 0 && face.getUTF32Glyph('A') != 0) return face;
                face.close();
            }
        } catch (RuntimeException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource",
                    "System bold font lookup failed, using synthetic bold"), failure);
        }
        return null;
    }

    public static boolean systemSelected() {
        return AtomChatConfig.systemFontActive() && SystemFaces.REGULAR != null;
    }

    public static Typeface getDefaultTypeface() {
        return systemSelected() ? SystemFaces.REGULAR : bundledTypeface();
    }

    public static Typeface bundledTypeface() {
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
            return getDefaultTypeface();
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
        return !systemSelected() && usingFallbackTypeface;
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
        return weight(face, 500);
    }

    private static Typeface weight(Typeface face, int value) {
        try {
            if (face.getVariations().length > 0) {
                return face.makeClone(new FontVariation("wght", value));
            }
        } catch (Throwable t) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Variable font weight clone failed, using default instance"), t);
        }
        return face;
    }

    private static final class MessageFace {
        static final Typeface REGULAR = weight(bundledTypeface(), 400);
    }

    /** Ordinary message and capsule ink only. Explicit rich-text bold stays on the bold face. */
    public static Font messageFont(float size) {
        if (systemSelected()) return font(size);
        Font cached = MESSAGE_CACHE.get(size, false);
        if (cached != null) return cached;
        Font regular = new Font(MessageFace.REGULAR, size);
        MESSAGE_CACHE.put(size, false, regular);
        return regular;
    }

    public static Font font(float size) {
        boolean system = systemSelected();
        Font cached = CACHE.get(size, system);
        if (cached != null) {
            return cached;
        }
        Font font = new Font(system ? SystemFaces.REGULAR : bundledTypeface(), size);
        if (!system && usingFallbackTypeface) {
            font.setEmboldened(true);
        }
        CACHE.put(size, system, font);
        return font;
    }

    /**
     * A separate cached bold face for headings and labels that need more weight
     * than the regular medium body. Prefers the bundled true-bold file —
     * {@code setEmboldened(true)} is a stroke smear that looks mushy at small
     * sizes — and only falls back to faux-bold when that file is absent.
     */
    public static Font boldFont(float size) {
        boolean system = systemSelected();
        Font cached = BOLD_CACHE.get(size, system);
        if (cached != null) {
            return cached;
        }
        Typeface bold = system ? SystemFaces.BOLD : getBoldTypeface();
        if (bold != null) {
            Font font = new Font(bold, size);
            BOLD_CACHE.put(size, system, font);
            return font;
        }
        Font font = new Font(system ? SystemFaces.REGULAR : bundledTypeface(), size);
        font.setEmboldened(true);
        BOLD_CACHE.put(size, system, font);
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
            return bundledTypeface();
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
