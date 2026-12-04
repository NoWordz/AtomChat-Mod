package atomchatprobe;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.api.auth.AccountForms;
import com.atom.chat.nav.AppPage;
import com.atom.chat.net.AccountFormClient;
import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.notification.NotificationHudEditorLayout;
import com.atom.chat.notification.NotificationHudEditorModel;
import com.atom.chat.notification.NotificationHudEditorScreen;
import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.AccountFormScreen;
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
    private static FixtureAccount account;
    private static final long STEP = 650_000_000L;

    private R2VisualReplay() {}

    static boolean tick(class_310 client, String scene, long elapsed, long now) {
        if (!ENABLED || !scene.equals("appearance") || step >= 9) return false;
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
                    var banner = (NotificationHudEditorModel) get(get(editor, "editor"), "model");
                    var bar = NotificationHudEditorLayout.of(width, height, chatModel().bounds(width, height).rect(),
                            banner.bounds(width, height).rect(), true);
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
                    client.field_1724.field_3944.method_45729("HUD 玩家消息 ABC 123");
                }
                case 5 -> {
                    capture(client, "r2-hud-gameplay-right");
                    account = new FixtureAccount(client);
                    account.start();
                }
                case 6 -> {
                    capture(client, "r2-account-login");
                    account.type("OfflineProbe");
                    account.screen.method_25404(258, 0, 0);
                    account.type("bad");
                    account.screen.method_25404(257, 0, 0);
                    if (account.session.state() != AccountFormClient.State.REJECTED) {
                        throw new AssertionError("The form did not show the rejected credential result");
                    }
                }
                case 7 -> {
                    capture(client, "r2-account-rejected");
                    account.type("ok");
                    account.screen.method_25404(257, 0, 0);
                }
                case 8 -> {
                    if (client.field_1755 instanceof AccountFormScreen || account.attempts != 2) {
                        throw new AssertionError("Successful retry did not dismiss the account form");
                    }
                    AccountForms.disconnected(account.player);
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

    /** Exercises the public secure-transport adapter locally without a production credential. */
    private static final class FixtureAccount implements AccountFormClient.Port, AccountForms.Transport {
        final class_310 client;
        final AccountFormClient forms = new AccountFormClient();
        final Object player = new Object();
        final Object connection = new Object();
        AccountFormClient.Session session;
        AccountFormScreen screen;
        int attempts;

        FixtureAccount(class_310 client) { this.client = client; }

        void start() {
            forms.install(this);
            if (!AccountForms.openSecured(player, AccountForms.Mode.LOGIN, (username, password) -> {
                attempts++;
                return "OfflineProbe".equals(username) && java.util.Arrays.equals(password, new char[]{'o','k'});
            }, this)) {
                throw new AssertionError("The optional account extension did not open a request");
            }
        }

        void type(String value) { for (char c : value.toCharArray()) screen.method_25400(c, 0); }

        @Override public Object connection() { return connection; }
        @Override public String serverName() { return "r2 loopback fixture"; }
        @Override public boolean available() { return true; }
        @Override public boolean available(Object player) { return this.player == player; }
        @Override public void send(byte[] packet) { AccountForms.receiveSecured(player, packet, this); }
        @Override public void send(Object player, byte[] packet) { forms.receive(packet, connection); }
        @Override public boolean present(AccountFormClient.Session value) {
            session = value;
            screen = new AccountFormScreen(value);
            client.method_1507(screen);
            return true;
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
