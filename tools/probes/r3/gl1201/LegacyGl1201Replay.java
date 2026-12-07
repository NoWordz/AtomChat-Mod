package atomchatreplay;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import org.lwjgl.opengl.GL11C;

/** Bounded production replay for the packaged, intermediary-named Fabric 1.20.1 client. */
public final class LegacyGl1201Replay {
    private static final long MS = 1_000_000L;
    private static final String ROUTE = System.getProperty("atomchat.replay.gl1201.route", "steady");
    private static final boolean EXTENDED = ROUTE.equals("extended");
    private static final boolean SMOKE = ROUTE.equals("smoke");
    private static final int DRAG_STEPS = 18;
    private static final int GESTURES = 6;
    private static final String PANEL = "com.atom.chat.screen.AtomChatScreen";

    private enum Phase {
        WARM_WORLD, COLD_OPEN, TEXT_WARM, STEADY, NAVIGATION, EDITOR_WARM, EDITOR,
        HUD_WARM, HUD, HOT_OPEN, DONE;

        boolean measured() {
            return switch (this) {
                case COLD_OPEN, STEADY, NAVIGATION, EDITOR, HUD, HOT_OPEN -> true;
                default -> false;
            };
        }
    }

    private static final EnumMap<Phase, Integer> panelSamples = new EnumMap<>(Phase.class);
    private static final EnumMap<Phase, Integer> frameSamples = new EnumMap<>(Phase.class);
    private static final EnumMap<Phase, Integer> intervalSamples = new EnumMap<>(Phase.class);
    private static final EnumMap<Phase, Integer> hudSamples = new EnumMap<>(Phase.class);
    private static Phase phase = Phase.WARM_WORLD;
    private static Phase lastFramePhase;
    private static Bindings bindings;
    private static Object panel;
    private static long phaseAt, nextAction, frameAt, lastFrameAt;
    private static long requestedOpen;
    private static boolean panelSettledThisFrame, openComplete, dragThisFrame;
    private static int actions, hudMessages, editorDragSamples;
    private static Editor editor;

    private LegacyGl1201Replay() {}

    public static void tickStart(Object client) {
        frameAt = 0;
        panelSettledThisFrame = false;
        dragThisFrame = false;
        try {
            if (bindings == null) bindings = new Bindings(client.getClass());
            if (bindings.player.get(client) == null || bindings.level.get(client) == null) return;
            long now = System.nanoTime();
            if (phaseAt == 0) {
                require(SMOKE || EXTENDED || ROUTE.equals("steady"), "unknown route " + ROUTE);
                phaseAt = now;
                String renderer = GL11C.glGetString(GL11C.GL_RENDERER);
                String driver = GL11C.glGetString(GL11C.GL_VERSION);
                require(renderer != null && driver != null, "no live OpenGL context");
                System.out.printf("ATOMCHAT_R3_DEVICE backend=OpenGL name=%s driver=%s%n", renderer, driver);
                Object window = bindings.window.invoke(client);
                System.out.printf("ATOMCHAT_GL1201_FRAMEBUFFER %sx%s scale=%s%n",
                        bindings.frameWidth.invoke(window), bindings.frameHeight.invoke(window), bindings.guiScale.invoke(window));
            }
            advance(client, now);
            if (!phase.measured()) return;
            frameAt = System.nanoTime();
            if (phase == lastFramePhase && lastFrameAt != 0) {
                event("frame_interval", lastFrameAt, frameAt);
                increment(intervalSamples);
            }
            lastFrameAt = frameAt;
            lastFramePhase = phase;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Legacy Fabric replay could not bind a production entry point", failure);
        }
    }

    public static void tickEnd() {
        if (frameAt == 0) return;
        long end = System.nanoTime();
        event("game_tick_and_render", frameAt, end);
        increment(frameSamples);
        if (panelSettledThisFrame && !openComplete && (phase == Phase.COLD_OPEN || phase == Phase.HOT_OPEN)) {
            event("settled_panel_after_key", requestedOpen, end);
            openComplete = true;
        }
        frameAt = 0;
    }

    public static long panelStart(Object screen) {
        if (frameAt == 0 || phase == Phase.HUD) return 0;
        if (panel == null && (phase == Phase.COLD_OPEN || phase == Phase.HOT_OPEN)) panel = screen;
        return panel == screen ? System.nanoTime() : 0;
    }

    public static void panelEnd(Object screen, long start) {
        if (start == 0 || screen != panel || frameAt == 0) return;
        long end = System.nanoTime();
        event("atomchat_layer", start, end);
        increment(panelSamples);
        if (phase == Phase.EDITOR && dragThisFrame) {
            event("editor_resize_layer", start, end);
            editorDragSamples++;
        }
        if (phase == Phase.COLD_OPEN || phase == Phase.HOT_OPEN) {
            try {
                panelSettledThisFrame = (float) bindings.shortcutVisibility.invoke(screen) == 0F;
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not verify the real opened panel", failure);
            }
        }
    }

    public static long hudStart() {
        return frameAt != 0 && phase == Phase.HUD ? System.nanoTime() : 0;
    }

    public static void hudEnd(long start, boolean accepted) {
        if (start != 0 && accepted) {
            event("atomchat_layer", start, System.nanoTime());
            increment(hudSamples);
        }
    }

    private static void advance(Object client, long now) throws ReflectiveOperationException {
        Object screen = bindings.screen.get(client);
        long elapsed = now - phaseAt;
        switch (phase) {
            case WARM_WORLD -> {
                if (elapsed < 2_500 * MS) return;
                if (screen != null) {
                    require(elapsed < 10_000 * MS, "a foreign screen owns the warm-world fixture");
                    return;
                }
                open(Phase.COLD_OPEN, now);
            }
            case COLD_OPEN, HOT_OPEN -> {
                if (!openComplete) {
                    require(elapsed < 8_000 * MS, "the real open key did not paint a settled panel");
                    return;
                }
                require(screen == panel && count(panelSamples) > 0, "opened panel was not retained");
                complete(phase);
                if (phase == Phase.HOT_OPEN) {
                    finish(client);
                } else {
                    seedText();
                    bindings.openWorldChat.invoke(panel);
                    enter(Phase.TEXT_WARM, now);
                }
            }
            case TEXT_WARM -> {
                require(screen == panel, "the text panel disappeared during warm-up");
                if (SMOKE && elapsed >= 700 * MS) {
                    verifyVisibleText();
                    finish(client);
                } else if (!SMOKE && elapsed >= 2_000 * MS) {
                    enter(Phase.STEADY, now);
                }
            }
            case STEADY -> {
                require(screen == panel, "the production text panel disappeared");
                if (elapsed < 5_000 * MS) return;
                require(count(panelSamples) >= 30 && count(intervalSamples) >= 30, "too few steady frame samples");
                verifyVisibleText();
                complete(phase);
                if (EXTENDED) enter(Phase.NAVIGATION, now);
                else finish(client);
            }
            case NAVIGATION -> {
                require(screen == panel, "navigation closed the production panel");
                if (actions < 6 && now >= nextAction) {
                    bindings.switchRoot.invoke(panel, bindings.settingsApp);
                    Object section = (actions & 1) == 0 ? bindings.about : bindings.appearance;
                    bindings.openSettingsSection.invoke(panel, section);
                    require(bindings.section.invoke(bindings.nav.invoke(panel)) == section,
                            "the real settings page refused its navigation target");
                    actions++;
                    nextAction = now + 850 * MS;
                }
                if (actions == 6 && elapsed >= 5_800 * MS) {
                    require(count(panelSamples) >= 30, "too few navigation frame samples");
                    complete(phase);
                    enter(Phase.EDITOR_WARM, now);
                }
            }
            case EDITOR_WARM -> {
                require(screen == panel, "the editor host panel disappeared");
                if (actions == 0) {
                    editor = new Editor(client, panel);
                    actions = 1;
                }
                if (elapsed >= 550 * MS) enter(Phase.EDITOR, now);
            }
            case EDITOR -> {
                require(screen == panel, "the editor host disappeared during dragging");
                if (now < nextAction) return;
                if (actions < GESTURES * (DRAG_STEPS + 2)) {
                    dragThisFrame = editor.step(actions++);
                    nextAction = now + (dragThisFrame ? 16 : 35) * MS;
                } else {
                    require(editorDragSamples >= 30 && editor.gestures == GESTURES, "editor resize route did not finish");
                    System.out.println("ATOMCHAT_GL1201_EDITOR_RESIZE_FRAMES " + editorDragSamples);
                    complete(phase);
                    bindings.setScreen.invoke(client, new Object[]{null});
                    enter(Phase.HUD_WARM, now);
                }
            }
            case HUD_WARM -> {
                require(screen == null, "the HUD cannot be sampled over an open screen");
                if (elapsed < 1_000 * MS) return;
                Object hud = bindings.gui.get(client);
                Object chat = bindings.chat.invoke(hud);
                for (int i = 0; i < 8; i++) {
                    bindings.nativeAddMessage.invoke(chat, bindings.literal.invoke(null, "Replay HUD row " + i + " — 中文"));
                    hudMessages++;
                }
                if (hudMessages == 8) enter(Phase.HUD, now);
            }
            case HUD -> {
                require(screen == null, "another screen claimed the HUD fixture");
                if (elapsed < 4_000 * MS) return;
                require(count(hudSamples) >= 30 && count(intervalSamples) >= 30, "too few real AtomChat HUD samples");
                complete(phase);
                open(Phase.HOT_OPEN, now);
            }
            case DONE -> { }
        }
    }

    private static void open(Phase opening, long now) throws ReflectiveOperationException {
        panel = null;
        openComplete = false;
        enter(opening, now);
        requestedOpen = System.nanoTime();
        // The runtime intermediary equivalent of KeyMapping.click(defaultKey).
        bindings.clickKey.invoke(null, bindings.defaultKey.invoke(bindings.openKey));
    }

    private static void seedText() throws ReflectiveOperationException {
        bindings.reset.invoke(null);
        Object chat = bindings.store.invoke(null);
        var seeded = new ArrayList<>(120);
        for (int i = 0; i < 120; i++) {
            var component = bindings.literal.invoke(null,
                    "Replay " + i + " — fixed public chat body for wrapping and layout / 长聊天列表");
            var message = bindings.row.newInstance(component, i % 3 == 0);
            bindings.addMessage.invoke(chat, message);
            seeded.add(message);
        }
        var stored = (List<?>) bindings.rawSnapshot.invoke(chat);
        require(stored.equals(seeded), "the real public feed did not retain the fixture rows");
        System.out.println("ATOMCHAT_GL1201_TEXT_ROWS " + stored.size());
    }

    private static void verifyVisibleText() throws ReflectiveOperationException {
        require((boolean) bindings.worldChat.invoke(panel), "steady panel is not on the world chat page");
        Object list = bindings.messageList.get(panel);
        var hits = (List<?>) bindings.visibleHits.invoke(list);
        int textRows = 0;
        for (var hit : hits) {
            if (!((List<?>) bindings.textLines.invoke(list, hit)).isEmpty()) textRows++;
        }
        require(textRows > 0, "steady panel produced no real visible text rows");
        System.out.println("ATOMCHAT_GL1201_VISIBLE_TEXT_ROWS " + textRows);
    }

    private static void enter(Phase next, long now) {
        phase = next;
        phaseAt = now;
        nextAction = now;
        actions = 0;
    }

    private static int count(EnumMap<Phase, Integer> counts) {
        return counts.getOrDefault(phase, 0);
    }

    private static void increment(EnumMap<Phase, Integer> counts) {
        counts.merge(phase, 1, Integer::sum);
    }

    private static void complete(Phase completed) {
        System.out.printf("ATOMCHAT_GL1201_PHASE %s panel=%d hud=%d frames=%d intervals=%d actions=%d%n",
                completed, count(panelSamples), count(hudSamples), count(frameSamples), count(intervalSamples), actions);
    }

    private static void finish(Object client) throws ReflectiveOperationException {
        phase = Phase.DONE;
        var bridge = type("com.atom.lib.client.render.SkijaRenderBridge");
        var flag = bridge.getDeclaredMethod("fastState");
        var mask = bridge.getDeclaredMethod("lastResetFlags");
        flag.setAccessible(true);
        mask.setAccessible(true);
        boolean requested = Boolean.getBoolean("atomlib.bridge.fastState");
        boolean active = (boolean) flag.invoke(null);
        int lastFastMask = (int) mask.invoke(null);
        System.out.printf("ATOMCHAT_GL1201_BRIDGE route=%s requested=%s active=%s last_fast_mask=%d%n",
                ROUTE, requested, active, lastFastMask);
        require(active == requested && lastFastMask == (requested ? 2047 : 0),
                "the released AtomLib bridge did not execute the requested state path");
        var scope = type("com.atom.lib.client.render.GlStateScope");
        var unitsField = privateField(scope, "SLIM_TEXTURE_UNITS");
        var slimMethod = scope.getDeclaredMethod("slimSnapshot");
        var verifyMethod = scope.getDeclaredMethod("verifySlimEnabled");
        slimMethod.setAccessible(true);
        verifyMethod.setAccessible(true);
        int units = unitsField.getInt(null);
        boolean slim = (boolean) slimMethod.invoke(null);
        boolean verify = (boolean) verifyMethod.invoke(null);
        int max = GL11C.glGetInteger(org.lwjgl.opengl.GL20C.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS);
        System.out.printf("ATOMCHAT_GL1201_SCOPE units=%d slim=%s verify=%s max_units=%d%n", units, slim, verify, max);
        require(slim && units == Integer.getInteger("atomlib.glscope.units", 0)
                && verify == Boolean.getBoolean("atomlib.glscope.verify"),
                "the released AtomLib scope does not match the requested settings");
        require(units == 0 || max > 13, "the hardware has no units to omit in the 12-unit tier");
        System.out.println("ATOMCHAT_GL1201_PHASE_REPLAY_COMPLETE");
        System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
        bindings.stop.invoke(client);
    }

    private static void event(String scope, long start, long end) {
        var event = new Sample();
        event.mode = phase.name();
        event.scope = scope;
        event.endedAt = end;
        event.sceneAge = end - phaseAt;
        event.elapsedNanos = end - start;
        event.commit();
    }

    @Name("bench.AtomChatR3Replay")
    @StackTrace(false)
    static final class Sample extends Event {
        String mode;
        String scope;
        long endedAt;
        long sceneAge;
        long elapsedNanos;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException("Fabric 1.20.1 OpenGL replay: " + reason);
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name);
    }

    private static Field privateField(Class<?> owner, String name) throws ReflectiveOperationException {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static final class Bindings {
        final Field player, level, screen, gui, messageList;
        final Object openKey, settingsApp, about, appearance;
        final Method window, frameWidth, frameHeight, guiScale, stop, setScreen;
        final Method openWorldChat, switchRoot, openSettingsSection, shortcutVisibility;
        final Method worldChat, visibleHits, textLines, nav, section;
        final Method literal, store, addMessage, rawSnapshot, reset, clickKey, defaultKey, chat, nativeAddMessage;
        final Constructor<?> row;

        Bindings(Class<?> client) throws ReflectiveOperationException {
            var panel = type(PANEL);
            var screenType = type("net.minecraft.class_437");
            var keyType = type("net.minecraft.class_304");
            var inputKeyType = type("net.minecraft.class_3675$class_306");
            var windowType = type("net.minecraft.class_1041");
            var text = type("net.minecraft.class_2561");
            var message = type("com.atom.chat.chat.ChatMessage");
            var storeType = type("com.atom.chat.chat.ChatStore");
            var messageListType = type("com.atom.chat.page.MessageListView");
            var pages = type("com.atom.chat.nav.AppPage");
            var sections = type("com.atom.chat.settings.SettingsSection");
            player = client.getField("field_1724");
            level = client.getField("field_1687");
            screen = client.getField("field_1755");
            gui = client.getField("field_1705");
            window = client.getMethod("method_22683");
            frameWidth = windowType.getMethod("method_4489");
            frameHeight = windowType.getMethod("method_4506");
            guiScale = windowType.getMethod("method_4495");
            stop = client.getMethod("method_1592");
            setScreen = client.getMethod("method_1507", screenType);
            openKey = type("com.atom.chat.AtomChatClient").getField("OPEN_ATOMCHAT_KEY").get(null);
            clickKey = keyType.getMethod("method_1420", inputKeyType);
            defaultKey = keyType.getMethod("method_1429");
            settingsApp = pages.getField("SETTINGS").get(null);
            about = sections.getField("ABOUT").get(null);
            appearance = sections.getField("APPEARANCE").get(null);
            switchRoot = panel.getMethod("switchRoot", pages);
            openSettingsSection = panel.getMethod("openSettingsSection", sections);
            openWorldChat = panel.getMethod("openWorldChat");
            shortcutVisibility = panel.getMethod("shortcutVisibility");
            worldChat = panel.getDeclaredMethod("isWorldChatPage");
            worldChat.setAccessible(true);
            messageList = privateField(panel, "messageListView");
            visibleHits = messageListType.getMethod("hits");
            textLines = messageListType.getMethod("textLinesForHit", type("com.atom.chat.page.MessageListView$MessageHit"));
            nav = panel.getDeclaredMethod("topNav");
            nav.setAccessible(true);
            section = type("com.atom.chat.nav.NavPage").getMethod("section");
            literal = text.getMethod("method_43470", String.class);
            row = message.getConstructor(text, boolean.class);
            store = storeType.getMethod("get");
            addMessage = storeType.getMethod("add", message);
            rawSnapshot = storeType.getMethod("rawSnapshot");
            reset = storeType.getMethod("reset");
            chat = type("net.minecraft.class_329").getMethod("method_1743");
            nativeAddMessage = type("net.minecraft.class_338").getMethod("method_1812", text);
        }
    }

    /** Adapts the shared EditorRoute to the legacy pointer input signatures. */
    private static final class Editor {
        final Object target, owner;
        final Field modelField;
        final Method x, y, width, height, dragging, grips, press, drag, release;
        final Constructor<?> rect;
        final double vx, vy;
        float startWidth;
        double startX, startY, lastX, distance;
        int gestures;

        Editor(Object client, Object screen) throws ReflectiveOperationException {
            target = screen;
            Class<?> screenType = screen.getClass();
            var settingsActions = privateField(screenType, "settingsActions").get(screen);
            settingsActions.getClass().getMethod("handleSettingsAction", String.class).invoke(settingsActions, "panel_edit");
            owner = privateField(screenType, "panelEditor").get(screen);
            require(owner != null, "the settings action did not open the real panel editor");
            modelField = privateField(owner.getClass(), "model");
            var model = modelField.get(owner);
            var geometry = type("com.atom.chat.ui.PanelEditorGeometry");
            var bounds = type("com.atom.chat.ui.UiLayout$Rect");
            rect = bounds.getConstructor(float.class, float.class, float.class, float.class);
            grips = geometry.getMethod("grips", bounds);
            var metrics = type("com.atom.chat.screen.ScreenMetrics");
            var windowType = type("net.minecraft.class_1041");
            var window = bindings.window.invoke(client);
            vx = (float) metrics.getMethod("toVirtualX", windowType, double.class).invoke(null, window, 1D);
            vy = (float) metrics.getMethod("toVirtualY", windowType, double.class).invoke(null, window, 1D);
            require(vx > 0 && vy > 0, "bad pointer coordinates");
            x = model.getClass().getMethod("x");
            y = model.getClass().getMethod("y");
            width = model.getClass().getMethod("width");
            height = model.getClass().getMethod("height");
            dragging = model.getClass().getMethod("dragging");
            press = screenType.getMethod("method_25402", double.class, double.class, int.class);
            drag = screenType.getMethod("method_25403", double.class, double.class, int.class, double.class, double.class);
            release = screenType.getMethod("method_25406", double.class, double.class, int.class);
        }

        boolean step(int action) throws ReflectiveOperationException {
            // followPanel replaces the model during idle rendering. Read the one
            // the editor actually hit-tests, even between completed gestures.
            Object model = modelField.get(owner);
            int stage = action % (DRAG_STEPS + 2);
            if (stage == 0) {
                startWidth = (float) width.invoke(model);
                var box = rect.newInstance(x.invoke(model), y.invoke(model), startWidth, height.invoke(model));
                var choices = (List<?>) grips.invoke(null, box);
                Object grip = null;
                for (var candidate : choices) {
                    var handle = (Enum<?>) candidate.getClass().getMethod("handle").invoke(candidate);
                    if (handle.name().equals("EAST")) {
                        grip = candidate;
                        break;
                    }
                }
                require(grip != null, "east grip is unavailable");
                startX = (float) grip.getClass().getMethod("x").invoke(grip) / vx;
                startY = (float) grip.getClass().getMethod("y").invoke(grip) / vy;
                lastX = startX;
                distance = (gestures % 2 == 0 ? 42F : -42F) / vx;
                require((boolean) press.invoke(target, startX, startY, 0) && (boolean) dragging.invoke(model),
                        "the real editor did not capture its east grip");
                return false;
            }
            if (stage <= DRAG_STEPS) {
                double nextX = startX + distance * stage / DRAG_STEPS;
                require((boolean) drag.invoke(target, nextX, startY, 0, nextX - lastX, 0D),
                        "the real editor rejected the held resize");
                lastX = nextX;
                return true;
            }
            release.invoke(target, lastX, startY, 0);
            require(!(boolean) dragging.invoke(model)
                            && Math.signum(distance) * ((float) width.invoke(model) - startWidth) > 2F,
                    "the editor did not apply the intended width change");
            gestures++;
            return false;
        }
    }
}
