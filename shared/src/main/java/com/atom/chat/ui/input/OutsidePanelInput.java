package com.atom.chat.ui.input;

import com.atom.chat.ui.UiLayout;

/** Dismisses the shell when a press and release both land in the exposed world area. */
public final class OutsidePanelInput implements InputHandler {
    public interface Host {
        UiLayout.Rect panelRect();
        float toPanelSpaceX(double guiX);
        float toPanelSpaceY(double guiY);
        void requestClose();
        default boolean panelContains(float x, float y) { return panelRect().contains(x, y); }
        default boolean dismissalAllowed() { return true; }
        /** Vanilla completion popups may extend past the panel boundary. */
        default boolean floatingUiAt(double guiX, double guiY) { return false; }
        default boolean clickFloatingUi(double guiX, double guiY, int button) { return false; }
    }

    private final Host host;

    public OutsidePanelInput(Host host) { this.host = host; }

    @Override public ClickTarget clickTarget(double x, double y, int button) {
        if (!freeWorldSpace(x, y, button)) return null;
        return ClickTarget.onRelease(this, (endX, endY) -> {
            if (freeWorldSpace(endX, endY, button)) host.requestClose();
        });
    }

    @Override public boolean onClick(double x, double y, int button) {
        return outside(x, y, button) && host.floatingUiAt(x, y) && host.clickFloatingUi(x, y, button);
    }

    private boolean freeWorldSpace(double x, double y, int button) {
        return host.dismissalAllowed() && outside(x, y, button) && !host.floatingUiAt(x, y);
    }

    private boolean outside(double x, double y, int button) {
        return button == 0 && Double.isFinite(x) && Double.isFinite(y)
                && !host.panelContains(host.toPanelSpaceX(x), host.toPanelSpaceY(y));
    }
}
