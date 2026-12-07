package atomchatreplay;

import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.settings.SettingsActions;
import com.atom.chat.ui.PanelEditor;
import com.atom.chat.ui.PanelEditorGeometry;
import com.atom.chat.ui.PanelEditorModel;
import com.atom.chat.ui.UiLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

final class EditorRoute {
    private static final int DRAG_STEPS = 18;
    private static final int EVENTS_PER_GESTURE = DRAG_STEPS + 2;
    static final int EVENT_COUNT = EVENTS_PER_GESTURE * 10;
    private static final MouseButtonInfo LEFT = new MouseButtonInfo(0, 0);
    private static double x;
    private static double y;
    private static double targetX;
    private static double targetY;
    private static double previousX;
    private static double previousY;

    private EditorRoute() {}

    static void open(AtomChatScreen panel) {
        read(panel, "settingsActions", SettingsActions.class).handleSettingsAction("panel_edit");
        read(panel, "panelEditor", PanelEditor.class);
    }

    static String moveOrResize(Minecraft client, AtomChatScreen panel, int count) {
        int gesture = count / EVENTS_PER_GESTURE;
        int stage = count % EVENTS_PER_GESTURE;
        if (stage == 0) {
            var editor = read(panel, "panelEditor", PanelEditor.class);
            var model = read(editor, "model", PanelEditorModel.class);
            var bounds = new UiLayout.Rect(model.x(), model.y(), model.width(), model.height());
            var window = client.getWindow();
            if (gesture == 0) {
                var move = PanelEditorGeometry.moveHandle(bounds, ScreenMetrics.vw(window));
                setPositions(client, move.x() + move.w() / 2, move.y() + move.h() / 2, 15, 11);
            } else {
                boolean narrow = gesture == 9;
                var grip = PanelEditorGeometry.grips(bounds).get(narrow ? 4 : gesture - 1);
                float dx = Math.signum(grip.x() - (bounds.x() + bounds.w() / 2));
                float dy = Math.signum(grip.y() - (bounds.y() + bounds.h() / 2));
                float change = grip.handle() == PanelEditorModel.Handle.EAST ? ScreenMetrics.vw(window) / 3 : 9F;
                setPositions(client, grip.x(), grip.y(), dx * (narrow ? -change : change), dy * 9F);
            }
            if (!panel.mouseClicked(new MouseButtonEvent(x, y, LEFT), false) || !model.dragging()) {
                throw new IllegalStateException("Panel editor did not capture gesture " + gesture);
            }
        } else if (stage <= DRAG_STEPS) {
            double position = stage / (double) DRAG_STEPS;
            double nextX = x + (targetX - x) * position;
            double nextY = y + (targetY - y) * position;
            if (!panel.mouseDragged(new MouseButtonEvent(nextX, nextY, LEFT), nextX - previousX, nextY - previousY)) {
                throw new IllegalStateException("Panel editor did not drag gesture " + gesture);
            }
            previousX = nextX;
            previousY = nextY;
            return gesture == 0 ? "editor_move_layer" : "editor_resize_layer";
        } else {
            panel.mouseReleased(new MouseButtonEvent(targetX, targetY, LEFT));
            if (gesture == 5 || gesture == 9) {
                var editor = read(panel, "panelEditor", PanelEditor.class);
                var model = read(editor, "model", PanelEditorModel.class);
                boolean landscape = model.width() > model.height();
                if (landscape != (gesture == 5)) {
                    throw new IllegalStateException("Panel editor did not reach the expected orientation at gesture " + gesture);
                }
            }
        }
        return null;
    }

    private static void setPositions(Minecraft client, float fromX, float fromY, float dx, float dy) {
        var window = client.getWindow();
        float sx = ScreenMetrics.toVirtualX(window, 1D);
        float sy = ScreenMetrics.toVirtualY(window, 1D);
        x = fromX / sx;
        y = fromY / sy;
        previousX = x;
        previousY = y;
        targetX = (fromX + dx) / sx;
        targetY = (fromY + dy) / sy;
    }

    private static <T> T read(Object owner, String name, Class<T> type) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            var value = field.get(owner);
            if (value == null) throw new IllegalStateException("Missing live editor field " + name);
            return type.cast(value);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot bind panel editor replay", failure);
        }
    }
}
