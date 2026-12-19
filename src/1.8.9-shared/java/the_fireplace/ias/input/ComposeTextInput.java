package the_fireplace.ias.input;

import java.lang.reflect.Method;

/**
 * Optional OneConfig hook used by OneClient: Compose search bars are not
 * Minecraft text-field widgets, so the open key must ask OneConfig whether
 * the player is currently typing.
 */
public final class ComposeTextInput {
    private static Boolean available;
    private static Method isTyping;
    private static Object instance;

    private ComposeTextInput() {
        throw new AssertionError();
    }

    /**
     * @return {@code true} if OneConfig reports that a Compose text field is focused
     */
    public static boolean isTyping() {
        if (Boolean.FALSE.equals(available)) {
            return false;
        }
        try {
            if (isTyping == null && !resolve()) {
                return false;
            }
            Object value = instance == null ? isTyping.invoke(null) : isTyping.invoke(instance);
            return Boolean.TRUE.equals(value);
        } catch (Throwable ignored) {
            // Keep the resolved hook and retry on the next key press. A transient
            // invoke failure must not disable the typing guard for the session.
            return false;
        }
    }

    private static boolean resolve() {
        try {
            Class<?> type = Class.forName("org.polyfrost.oneconfig.api.ui.v1.keybind.TextInputFocus");
            try {
                isTyping = type.getMethod("isTyping");
                instance = null;
                isTyping.invoke(null);
            } catch (Throwable ignored) {
                instance = type.getField("INSTANCE").get(null);
                isTyping = type.getMethod("isTyping");
            }
            available = Boolean.TRUE;
            return true;
        } catch (ClassNotFoundException ignored) {
            available = Boolean.FALSE;
            isTyping = null;
            instance = null;
            return false;
        } catch (Throwable ignored) {
            isTyping = null;
            instance = null;
            return false;
        }
    }
}
