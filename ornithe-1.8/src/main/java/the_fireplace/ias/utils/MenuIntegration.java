package the_fireplace.ias.utils;

import com.github.mrebhan.ingameaccountswitcher.tools.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.locale.I18n;
import the_fireplace.ias.gui.GuiAccountSelector;
import the_fireplace.ias.gui.GuiButtonWithImage;
import the_fireplace.ias.input.ComposeTextInput;

import java.lang.reflect.Field;

/**
 * Menu/screen integration for the Ornithe build. This is the mixin-side
 * replacement for the Forge {@code ClientEvents} handler: the mixins call these
 * helpers, and the button ids, positions and guards are identical to the Forge
 * 1.8.9 build.
 *
 * @author The_Fireplace
 */
public final class MenuIntegration {
    /** Image button on the title and multiplayer screens. */
    public static final int BUTTON_ID = 20;
    /** Text shortcut on the title screen. */
    public static final int TEXT_BUTTON_ID = 21;
    /** Offline-mode warning color on the multiplayer screen. */
    private static final int OFFLINE_NOTICE_COLOR = 16737380;
    /** Account status color below the title screen splash text. */
    private static final int ACCOUNT_STATUS_COLOR = 0xFFCC8888;

    private MenuIntegration() {
        throw new AssertionError("No instances.");
    }

    /**
     * Adds the account-switcher buttons to a screen that is being initialized.
     * Widgets are only ever added to menus: never while a world is loaded, so
     * pause/death screens stay untouched.
     */
    public static void addButtons(Screen screen) {
        if (screen == null) {
            return;
        }
        if (Minecraft.getInstance().player != null) {
            return;
        }
        // Screens re-init on resize; only add the widgets once.
        if (hasButton(screen, BUTTON_ID)) {
            return;
        }
        if (MainMenuScreens.isMainMenu(screen)) {
            screen.buttons.add(new GuiButtonWithImage(BUTTON_ID, screen.width / 2 + 104,
                    (screen.height / 4 + 48) + 72 + 12, 20, 20, ""));
            // A text shortcut is easier to find on custom title screens where the
            // image button can be hidden behind another mod's widgets.
            screen.buttons.add(new ButtonWidget(TEXT_BUTTON_ID, 8, 8, 90, 20,
                    I18n.translate("ias.accounts.button")));
        } else if (screen instanceof MultiplayerScreen) {
            // OneClient inits a hidden multiplayer screen to harvest extra mod buttons.
            if (Minecraft.getInstance().screen != screen) {
                return;
            }
            screen.buttons.add(new GuiButtonWithImage(BUTTON_ID, screen.width / 2 + 158,
                    screen.height - 30, 20, 20, ""));
        }
    }

    /**
     * Handles a raw mouse click on one of the injected buttons before a custom
     * screen's {@code buttonClicked} override can swallow it.
     *
     * @return whether the click was consumed.
     */
    public static boolean handleMouseClick(Screen screen, int mouseX, int mouseY, int mouseButton) {
        if (mouseButton != 0 || screen == null || screen.buttons == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player != null) {
            return false;
        }
        for (ButtonWidget button : screen.buttons) {
            if (button == null || (button.id != BUTTON_ID && button.id != TEXT_BUTTON_ID)) {
                continue;
            }
            if (button.mouseClicked(mc, mouseX, mouseY)) {
                if (handleClick(screen, button)) {
                    button.playClickSound(mc.getSoundManager());
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Handles a click on one of the injected buttons.
     *
     * @return whether the click was consumed and must not reach the vanilla handler.
     */
    public static boolean handleClick(Screen screen, ButtonWidget button) {
        if (button == null) {
            return false;
        }
        if (button.id != BUTTON_ID && button.id != TEXT_BUTTON_ID) {
            return false;
        }
        if (!canOpenFromScreen(screen)) {
            return false;
        }
        openAccountSwitcher();
        return true;
    }

    /**
     * Draws the account status line on main-menu screens and the offline-mode
     * warning on the multiplayer screen. Called from the {@code Screen.render}
     * hook, so custom main menus get the status line too.
     */
    public static void renderOverlay(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (screen == null || mc.player != null) {
            return;
        }
        if (MainMenuScreens.isTitleTextScreen(screen)) {
            screen.drawCenteredString(mc.textRenderer,
                    I18n.translate("ias.loggedinas") + mc.getSession().getUsername() + ".",
                    screen.width / 2, screen.height / 4 + 48 + 72 + 12 + 22, ACCOUNT_STATUS_COLOR);
        } else if (screen instanceof MultiplayerScreen) {
            if ("0".equals(mc.getSession().getAccessToken())) {
                screen.drawCenteredString(mc.textRenderer, I18n.translate("ias.offlinemode"),
                        screen.width / 2, 10, OFFLINE_NOTICE_COLOR);
            }
        }
    }

    /**
     * Entry point for keyboard handlers.
     */
    public static void tryOpenFromInput(Minecraft mc) {
        if (!canOpenAccountSwitcher(mc)) {
            return;
        }
        openAccountSwitcher();
    }

    private static void openAccountSwitcher() {
        Minecraft mc = Minecraft.getInstance();
        if (Config.getInstance() == null) {
            Config.load();
        }
        mc.openScreen(new GuiAccountSelector());
    }

    private static boolean canOpenAccountSwitcher(Minecraft mc) {
        // Only open from menus. A player can have chat or another GUI open while in-game.
        if (mc.player != null) {
            return false;
        }
        return canOpenFromScreen(mc.screen);
    }

    private static boolean canOpenFromScreen(Screen screen) {
        if (screen instanceof GuiAccountSelector) {
            return false;
        }
        if (screen != null && MainMenuScreens.blocksAccountSwitcherOpen(screen)) {
            return false;
        }
        if (ComposeTextInput.isTyping()) {
            return false;
        }
        if (screen != null && hasFocusedTextField(screen)) {
            return false;
        }
        return true;
    }

    private static boolean hasFocusedTextField(Screen screen) {
        for (Field field : screen.getClass().getDeclaredFields()) {
            if (!TextFieldWidget.class.isAssignableFrom(field.getType())) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(screen);
                if (value instanceof TextFieldWidget && ((TextFieldWidget) value).isFocused()) {
                    return true;
                }
            } catch (Exception ignored) {
                // Try the next field.
            }
        }
        return false;
    }

    private static boolean hasButton(Screen screen, int id) {
        if (screen.buttons == null) {
            return false;
        }
        for (ButtonWidget button : screen.buttons) {
            if (button != null && button.id == id) {
                return true;
            }
        }
        return false;
    }
}
