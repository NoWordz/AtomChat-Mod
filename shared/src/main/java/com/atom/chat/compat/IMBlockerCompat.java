package com.atom.chat.compat;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;

import java.lang.reflect.Method;

/**
 * Port of e33chat's IMBlocker bridge (2.3.6). IMBlocker normally flips the
 * IME to English while a command is being typed by listening to vanilla
 * ChatScreen's chat-field change listener — a hook that never fires here
 * because the hidden EditBox drives the Skia composer instead.
 *
 * <p>The bridge mirrors the same effect by reflection: it calls
 * {@code MinecraftTextFieldWidget#setPreferredEnglishState(boolean)} on the
 * chat field whenever the text gains or loses its leading "/". Nothing
 * compiles against IMBlocker classes. The bridge looks up the interface
 * implemented by the field and caches the result for its class.
 */
public final class IMBlockerCompat {
    private IMBlockerCompat() {
    }

    private static final String[] FIELD_INTERFACES = {
            "io.github.reserveword.imblocker.common.gui.mc.MinecraftTextFieldWidget",
            "io.github.reserveword.imblocker.common.gui.MinecraftTextFieldWidget"
    };

    private static final ClassValue<Method> BOUNDS_CHANGED = new ClassValue<>() {
        @Override
        protected Method computeValue(Class<?> type) {
            try {
                return type.getMethod("imblocker$onBoundsChanged");
            } catch (NoSuchMethodException absent) {
                return null;
            }
        }
    };

    public static boolean tracksBounds(Object field) {
        return field != null && BOUNDS_CHANGED.get(field.getClass()) != null;
    }

    public static void boundsChanged(Object field) {
        Method notify = BOUNDS_CHANGED.get(field.getClass());
        if (notify == null) return;
        try {
            notify.invoke(field);
        } catch (ReflectiveOperationException | LinkageError failure) {
            AtomChat.LOGGER.debug(AtomChatLog.message("compat", "IMBlocker bounds refresh failed: {}"), failure.toString());
        }
    }

    private static final ClassValue<Method> COMMAND_MODE = new ClassValue<>() {
        @Override
        protected Method computeValue(Class<?> fieldType) {
            for (String name : FIELD_INTERFACES) {
                try {
                    Class<?> fieldInterface = Class.forName(name, false, fieldType.getClassLoader());
                    if (fieldInterface.isAssignableFrom(fieldType)) {
                        return fieldInterface.getMethod("setPreferredEnglishState", boolean.class);
                    }
                } catch (ClassNotFoundException absent) {
                    // Other IMBlocker versions use the other package.
                } catch (ReflectiveOperationException | LinkageError error) {
                    AtomChat.LOGGER.debug(AtomChatLog.message("compat", "IMBlocker interface lookup failed: {}"), error.toString());
                }
            }
            return null;
        }
    };

    /**
     * Asks IMBlocker (if installed) to set the IME conversion state of the
     * chat field: English while typing a command, native otherwise. No-op
     * when IMBlocker is absent or the call fails.
     */
    public static void setCommandMode(Object textField, boolean command) {
        if (textField == null) return;
        Method setPreferredEnglishState = COMMAND_MODE.get(textField.getClass());
        if (setPreferredEnglishState == null) return;
        try {
            setPreferredEnglishState.invoke(textField, command);
        } catch (ReflectiveOperationException | LinkageError error) {
            AtomChat.LOGGER.debug(AtomChatLog.message("compat", "IMBlocker sync failed: {}"), error.toString());
        }
    }
}
