package com.atom.chat.example.session;

import com.atom.chat.api.ui.ChatHeader;
import com.atom.chat.api.ui.ComposerUi;
import com.atom.chat.api.ui.ConversationUi;
import com.atom.chat.api.ui.NavigationUi;
import com.atom.chat.api.ui.MessageActionUi;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.api.ui.UiContributions.Position;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Path;
import io.github.humbleui.types.Rect;

import java.util.List;

/** A client-only session model mounted in the production AtomChat panel. */
public final class SessionExample {
    public static final String MOD_ID = "atomchat_session_example";
    private static final String TEXT = MOD_ID + ".";
    private static final String CONTROL = MOD_ID + ":connection";
    private static final String CHANNEL = MOD_ID + ":channel";
    private static final String CONNECTION_GROUP = MOD_ID + ":connection_group";
    private static final String SESSION_GROUP = MOD_ID + ":session_group";

    private SessionExample() {}

    public static void register() {
        MessageActionUi.register(MOD_ID + ":copy_body", TEXT + "copy_body",
                MessageActionUi.Icon.COPY, MessageActionUi.Context::copyText);
        UiContributions.whenGraphicsReady(MOD_ID + ":icons", SessionExample::registerGraphics);
    }

    private static void registerGraphics() {
        var session = new LocalSession();
        // Path handles are borrowed by the host for the whole registration.
        var icon = Path.makeFromSVGString("M4 5h16v12H9l-5 4z M8 10h8 M8 13h6");

        NavigationUi.registerPage(CONTROL,
                new NavigationUi.Page(TEXT + "connection", () -> new SessionView(session, false)));
        NavigationUi.registerPage(CHANNEL,
                new NavigationUi.Page(TEXT + "channel", () -> new SessionView(session, true), session::canRead));

        var conversations = ConversationUi.items();
        conversations.add(CONNECTION_GROUP, new ConversationUi.Group(TEXT + "connection_group", icon, true),
                Position.after(ConversationUi.PUBLIC));
        conversations.add(SESSION_GROUP, new ConversationUi.Group(TEXT + "session_group", icon, false),
                Position.after(ConversationUi.PRIVATE));
        conversations.move(MOD_ID + ":sessions_before_private", SESSION_GROUP, Position.before(ConversationUi.PRIVATE));
        ConversationUi.members(CONNECTION_GROUP).add(CONTROL,
                new ConversationUi.Channel(TEXT + "connection", icon, CONTROL), Position.first());
        ConversationUi.members(SESSION_GROUP).add(CHANNEL,
                new ConversationUi.Channel(TEXT + "channel", icon, CHANNEL), Position.first());

        ComposerUi.buttons().add(MOD_ID + ":open", new ComposerUi.Button(icon,
                ctx -> ctx.openPage(CONTROL), ComposerUi.ButtonShape.SQUARE), Position.before(ComposerUi.SEND_BUTTON));
        ChatHeader.buttons().add(MOD_ID + ":status", new ChatHeader.Button((canvas, w, h, hover, pressed) -> {
            try (var paint = new Paint().setAntiAlias(true)) {
                paint.setColor(session.canRead() ? 0xff29ac79 : 0xff8796a4);
                canvas.drawCircle(w/2, h/2, Math.min(w,h) * .23f, paint);
            }
        }, () -> session.set(session.canRead() ? Status.GUEST : Status.MEMBER)), Position.last());
        ComposerUi.menu().add(CONTROL, new ComposerUi.MenuItem(TEXT + "connection", icon, ctx -> ctx.openPage(CONTROL)),
                Position.last());
    }

    private enum Status {
        GUEST("guest"), MEMBER("member"), READ_ONLY("read_only"), DISCONNECTED("disconnected");

        final String key;

        Status(String key) { this.key = key; }
    }

    private static final class LocalSession {
        private Status status = Status.GUEST;
        private int sent;

        boolean canRead() { return status == Status.MEMBER || status == Status.READ_ONLY; }

        void set(Status next) {
            boolean previousReadAccess = canRead();
            status = next;
            if (previousReadAccess != canRead()) NavigationUi.invalidatePage(CHANNEL);
            if (!canRead()) sent = 0;
        }

        void send() {
            if (status == Status.MEMBER) sent++;
        }
    }

    private record Action(String key, Runnable run) {}

    private static final class SessionView implements NavigationUi.View {
        private static final float PAD = 12;
        private static final float ROW = 28;
        private static final float GAP = 5;

        private final LocalSession session;
        private final boolean channel;

        SessionView(LocalSession session, boolean channel) {
            this.session = session;
            this.channel = channel;
        }

        private List<Action> actions(NavigationUi.Context context) {
            return switch (session.status) {
                case GUEST -> channel ? List.of()
                        : List.of(new Action("login", () -> session.set(Status.MEMBER)));
                case DISCONNECTED -> channel ? List.of()
                        : List.of(new Action("reconnect", () -> session.set(Status.GUEST)));
                case MEMBER -> activeActions(context, new Action("make_read_only", () -> session.set(Status.READ_ONLY)));
                case READ_ONLY -> activeActions(context, new Action("restore_write", () -> session.set(Status.MEMBER)));
            };
        }

        private List<Action> activeActions(NavigationUi.Context context, Action permission) {
            var revoke = new Action("revoke", () -> session.set(Status.GUEST));
            var disconnect = new Action("disconnect", () -> session.set(Status.DISCONNECTED));
            if (!channel) return List.of(new Action("open", () -> context.open(CHANNEL)), permission, revoke, disconnect);
            if (session.status == Status.MEMBER) return List.of(new Action("send", session::send), permission, revoke, disconnect);
            return List.of(permission, revoke, disconnect);
        }

        @Override
        public float contentHeight(NavigationUi.Viewport viewport, NavigationUi.Context context) {
            return rowsAboveActions() * ROW + actions(context).size() * (ROW + GAP) + PAD * 2;
        }

        private int rowsAboveActions() { return channel ? 2 : 1; }

        private Rect actionBounds(NavigationUi.Viewport view, int index) {
            float y = view.y() + PAD + rowsAboveActions() * ROW + index * (ROW + GAP) - view.scrollY();
            return Rect.makeXYWH(view.x() + PAD, y, Math.max(0, view.width() - PAD * 2), ROW);
        }

        @Override
        public void render(Canvas canvas, NavigationUi.Viewport view, NavigationUi.Context context) {
            if (channel && !session.canRead()) return;
            float x = view.x() + PAD;
            float y = view.y() + PAD + ROW / 2 - view.scrollY();
            context.drawLabel(canvas, context.translate(TEXT + session.status.key), x, y);
            if (channel) {
                context.drawLabel(canvas, context.translate(TEXT + "sent") + " " + session.sent, x, y + ROW);
            }
            var actions = actions(context);
            try (var paint = new Paint()) {
                for (int i = 0; i < actions.size(); i++) {
                    var rect = actionBounds(view, i);
                    int alpha = contains(rect, view) ? 0x30000000 : 0x18000000;
                    paint.setColor(alpha | (context.foregroundColor() & 0xFFFFFF));
                    canvas.drawRect(rect, paint);
                    context.drawLabel(canvas, context.translate(TEXT + actions.get(i).key()),
                            rect.getLeft() + GAP, rect.getTop() + 19);
                }
            }
        }

        @Override
        public boolean clicked(NavigationUi.Viewport view, NavigationUi.Context context, int button) {
            if (button != 0 || (channel && !session.canRead())) return false;
            var actions = actions(context);
            for (int i = 0; i < actions.size(); i++) {
                if (contains(actionBounds(view, i), view)) {
                    actions.get(i).run().run();
                    return true;
                }
            }
            return false;
        }

        private static boolean contains(Rect rect, NavigationUi.Viewport view) {
            float x = view.mouseX(), y = view.mouseY();
            return x >= rect.getLeft() && x < rect.getRight() && y >= rect.getTop() && y < rect.getBottom();
        }
    }
}
