package com.atom.chat.compat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IMBlockerCompatTest {
    @Test
    void commandsUseEnglishAndRemovingTheSlashRestoresNativeInputOnBothApis() {
        class FieldState {
            boolean english;
            public void setPreferredEnglishState(boolean english) {
                this.english = english;
            }
        }
        class OldField extends FieldState implements io.github.reserveword.imblocker.common.gui.MinecraftTextFieldWidget {}
        class NewField extends FieldState implements io.github.reserveword.imblocker.common.gui.mc.MinecraftTextFieldWidget {}

        for (FieldState field : new FieldState[] {new OldField(), new NewField()}) {
            IMBlockerCompat.setCommandMode(field, true);
            assertTrue(field.english, field.getClass().getSimpleName());
            IMBlockerCompat.setCommandMode(field, false);
            assertFalse(field.english, field.getClass().getSimpleName());
        }

        var unmodifiedField = new FieldState();
        IMBlockerCompat.setCommandMode(unmodifiedField, true);
        assertFalse(unmodifiedField.english);
    }
}
