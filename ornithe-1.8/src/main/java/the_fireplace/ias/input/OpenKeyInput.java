package the_fireplace.ias.input;

import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import the_fireplace.ias.utils.MenuIntegration;

/** Handles the account-switcher open keybind on the 1.8.9 menus. */
public final class OpenKeyInput {
    private static boolean boundWasDown;

    private OpenKeyInput() {
        throw new AssertionError();
    }

    public static void tick(Minecraft minecraft) {
        int bound = IASKeyBindings.OPEN.getKeyCode();
        if (bound == Keyboard.KEY_NONE) {
            boundWasDown = false;
            return;
        }
        boolean down = bound >= 0 ? Keyboard.isKeyDown(bound) : Mouse.isButtonDown(bound + 100);
        if (down && !boundWasDown) {
            scheduleOpen(minecraft);
        }
        boundWasDown = down;
    }

    private static void scheduleOpen(final Minecraft minecraft) {
        if (minecraft == null) {
            return;
        }
        minecraft.executeTask(new Runnable() {
            @Override
            public void run() {
                MenuIntegration.tryOpenFromInput(minecraft);
            }
        });
    }
}
