package atomchatprobe;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.nav.AppPage;
import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.notification.NotificationHudEditorLayout;
import com.atom.chat.notification.NotificationHudEditorModel;
import com.atom.chat.notification.NotificationHudEditorScreen;
import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.ui.UiLayout;
import net.minecraft.class_2561;
import net.minecraft.class_310;
import net.minecraft.class_318;
import net.minecraft.class_437;
import net.minecraft.client.gui.screen.AtomChatScreen;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Exercises the painted UI with the same coordinates a player would use. */
final class R2VisualReplay {
    static final boolean ENABLED = Boolean.getBoolean("atomchat.replay.r2Visual");
    private static AtomChatScreen original;
    private static int step;
    private static long readyAt;
    private static NotificationHudEditorScreen editor;
    private static final long STEP = 650_000_000L;

    private R2VisualReplay() {}

    static boolean tick(class_310 client, String scene, long elapsed, long now) {
        if (!ENABLED || !scene.equals("appearance") || step >= 6) return false;
        if (elapsed < 2_000_000_000L || now < readyAt) return true;
        try {
            float xScale = ScreenMetrics.toVirtualX(client.method_22683(), 1D);
            float yScale = ScreenMetrics.toVirtualY(client.method_22683(), 1D);
            float width = ScreenMetrics.vw(client.method_22683());
            float height = ScreenMetrics.vh(client.method_22683());
            switch (step) {
                case 0 -> {
                    original = (AtomChatScreen) client.field_1755;
                    original.switchRoot(AppPage.SETTINGS);
                    original.openSettingsSection(SettingsSection.CHAT);
                }
                case 1 -> {
                    var layout = panelLayout(original);
                    var page = (SettingsSectionPage) get(original, "settingsSectionPage");
                    for (float y = layout.list.y(); y < layout.list.bottom(); y += 1F) {
                        float x = layout.list.x() + layout.list.w() / 2F;
                        var row = page.hit(x, y, layout, SettingsSection.CHAT, 0F);
                        if (row != null && "chat_hud_edit".equals(row.row().actionId())) {
                            click(original, x / xScale, (row.y() + row.h() / 2F) / yScale);
                            break;
                        }
                    }
                    if (!(client.field_1755 instanceof NotificationHudEditorScreen screen)) {
                        throw new AssertionError("Chat settings shortcut did not open the HUD editor");
                    }
                    editor = screen;
                }
                case 2 -> {
                    capture(client, "r2-hud-editor-left");
                    var model = chatModel();
                    var box = model.bounds(width, height).rect();
                    double fromX = (box.x() + box.w() / 2F) / xScale;
                    double fromY = (box.y() + box.h() / 2F) / yScale;
                    double toX = (width - box.w() / 2F - 12F) / xScale;
                    editor.method_25402(fromX, fromY, 0);
                    editor.method_25403(toX, fromY, 0, toX - fromX, 0D);
                    editor.method_25406(toX, fromY, 0);
                    if (!ChatHudPlacement.forBounds(model.bounds(width, height).rect(), width).mirrored()) {
                        throw new AssertionError("Dragging the live editor did not move chat to the right");
                    }
                }
                case 3 -> {
                    capture(client, "r2-hud-editor-right");
                    var bar = NotificationHudEditorLayout.of(width, height, chatModel().bounds(width, height).rect(), true);
                    var save = bar.save();
                    click(editor, (save.x() + save.w() / 2F) / xScale, (save.y() + save.h() / 2F) / yScale);
                }
                case 4 -> {
                    if (client.field_1755 != original || AtomChatConfig.get().chatHudPosition == null) {
                        throw new AssertionError("HUD position was not saved and applied");
                    }
                    var panel = panelLayout(original).rect();
                    double outside = Math.max(1F, panel.x() - 30F) / xScale;
                    double inside = (panel.x() + panel.w() / 2F) / xScale;
                    double y = (panel.y() + panel.h() / 2F) / yScale;
                    original.method_25402(outside, y, 0);
                    original.method_25403(inside, y, 0, inside - outside, 0D);
                    original.method_25406(inside, y, 0);
                    if (client.field_1755 != original) throw new AssertionError("Releasing inside dismissed the panel");
                    original.method_25402(outside, y, 0);
                    if (client.field_1755 != original) throw new AssertionError("An outside press dismissed the panel");
                    original.method_25406(outside, y, 0);
                    if (client.field_1755 == original) throw new AssertionError("An outside release did not dismiss the panel");
                    client.field_1705.method_1743().method_1812(class_2561.method_43470("HUD · 中文 ABC 123"));
                }
                case 5 -> {
                    capture(client, "r2-hud-gameplay-right");
                    original = new AtomChatScreen("");
                    client.method_1507(original);
                    original.switchRoot(AppPage.SETTINGS);
                    original.openSettingsSection(SettingsSection.ABOUT);
                    System.out.println("ATOMCHAT_R2_VISUAL_REPLAY_COMPLETE");
                }
                default -> throw new AssertionError(step);
            }
            step++;
            readyAt = now + STEP;
            return true;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot access replay geometry", failure);
        }
    }

    private static NotificationHudEditorModel chatModel() throws ReflectiveOperationException {
        return (NotificationHudEditorModel) get(get(editor, "editor"), "chatModel");
    }

    private static UiLayout panelLayout(AtomChatScreen panel) throws ReflectiveOperationException {
        var method = panel.getClass().getDeclaredMethod("layout");
        method.setAccessible(true);
        return (UiLayout) method.invoke(panel);
    }

    private static Object get(Object host, String name) throws ReflectiveOperationException {
        var field = host.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(host);
    }

    private static void click(class_437 screen, double x, double y) {
        screen.method_25402(x, y, 0);
        screen.method_25406(x, y, 0);
    }

    private static void capture(class_310 client, String name) {
        try (var screenshot = class_318.method_1663(client.method_1522())) {
            var directory = Path.of("probe-screenshots");
            Files.createDirectories(directory);
            screenshot.method_4314(directory.resolve(name + ".png"));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
