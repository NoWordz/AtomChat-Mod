package com.atom.chat;

import com.atom.chat.api.ui.NavigationUi;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

final class AddonPanelScreen extends Screen {
    private final NavigationUi.Panel panel;
    private final List<Runnable> updates = new ArrayList<>();

    AddonPanelScreen(NavigationUi.Panel panel) {
        super(Component.translatable(panel.title()));
        this.panel = panel;
    }

    private static Component label(String value) {
        int split = value.indexOf('|');
        if (split < 0) return Component.literal(value);
        return Component.translatable(value.substring(0, split)).append(value.substring(split + 1));
    }

    @Override protected void init() {
        updates.clear();
        var controls = panel.controls();
        int rows = controls.stream().mapToInt(NavigationUi.Control::row).max().orElse(0) + 1;
        int w = Math.min(300, width - 16);
        int step = Math.min(25, height / rows);
        for (var control : controls) {
            int cell = w / control.columns();
            int x = (width - w) / 2 + cell * control.column();
            int y = (height - step * rows) / 2 + step * control.row();
            var button = Button.builder(label(control.label().get()), b -> {
                if (control.click() != null) control.click().run();
            }).bounds(x + 2, y, cell - 4, Math.min(20, step - 2)).build();
            button.active = control.click() != null;
            addRenderableWidget(button);
            updates.add(() -> {
                var label = label(control.label().get());
                if (!label.equals(button.getMessage())) button.setMessage(label);
            });
        }
    }

    @Override public void tick() { updates.forEach(Runnable::run); }
    @Override public void removed() { panel.close(); }
}
