package the_fireplace.ias.utils;

import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.Screen;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Detects main-menu-like screens.
 */
public final class MainMenuScreens {
    private static final Set<String> MAIN_MENU_KEYS = new HashSet<String>(Arrays.asList(
            "menu.singleplayer",
            "menu.multiplayer",
            "menu.online"
    ));

    private MainMenuScreens() {
        throw new AssertionError("No instances.");
    }

    public static boolean isMainMenu(Screen screen) {
        if (screen == null) {
            return false;
        }
        if (screen instanceof TitleScreen) {
            return true;
        }
        if (screen instanceof MultiplayerScreen) {
            return false;
        }
        if (isExcluded(screen)) {
            return false;
        }
        if (hasMainMenuButton(screen)) {
            return true;
        }
        return matchesMainMenuClassName(screen);
    }

    public static boolean isTitleTextScreen(Screen screen) {
        if (screen == null) {
            return false;
        }
        return isMainMenu(screen);
    }

    /**
     * Returns whether the account-switcher open key should be blocked on this screen.
     * A {@code null} screen is allowed so the account switcher can be opened
     * from the ordinary main-menu state.
     */
    public static boolean blocksAccountSwitcherOpen(Screen screen) {
        if (screen == null) {
            return false;
        }
        if (screen instanceof MultiplayerScreen) {
            return false;
        }
        if (isMainMenu(screen)) {
            return false;
        }
        String full = screen.getClass().getName().toLowerCase(Locale.ROOT);
        String simple = screen.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        if (full.contains("modmenu")) {
            return true;
        }
        if (isExcluded(screen)) {
            return true;
        }
        if (full.startsWith("the_fireplace.ias.gui")) {
            return true;
        }
        return false;
    }

    private static boolean isExcluded(Screen screen) {
        String simple = screen.getClass().getSimpleName();
        return simple.contains("Options")
                || simple.contains("SelectWorld")
                || simple.contains("CreateWorld")
                || simple.contains("Connect")
                || simple.contains("Loading")
                || simple.contains("Progress")
                || simple.contains("Datapack")
                || simple.contains("Experiments")
                || simple.contains("Accessibility")
                || simple.contains("Language")
                || simple.contains("Credits")
                || simple.contains("Confirm")
                || simple.contains("Popup")
                || simple.contains("Account")
                || simple.contains("Config")
                || simple.contains("Cookie")
                || simple.contains("Pause")
                || simple.contains("Ingame")
                || simple.contains("InGame")
                || simple.contains("GameMenu")
                || simple.contains("Death");
    }

    private static boolean hasMainMenuButton(Screen screen) {
        for (ButtonWidget button : getButtons(screen)) {
            String text = button.message;
            if (text == null) {
                continue;
            }
            String lower = text.toLowerCase(Locale.ROOT);
            if (lower.contains("singleplayer") || lower.contains("multiplayer")) {
                return true;
            }
            for (String key : MAIN_MENU_KEYS) {
                if (text.equals(net.minecraft.locale.I18n.translate(key))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<ButtonWidget> getButtons(Screen screen) {
        // The widget list is widened by ias.accesswidener.
        List<ButtonWidget> buttons = screen.buttons;
        return buttons == null ? Collections.<ButtonWidget>emptyList() : buttons;
    }

    private static boolean matchesMainMenuClassName(Screen screen) {
        String simple = screen.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        if (!simple.contains("title") && !simple.contains("mainmenu") && !simple.contains("main_menu")) {
            return false;
        }
        if (simple.contains("subtitle") || simple.contains("world")) {
            return false;
        }
        return simple.contains("title")
                || simple.contains("mainmenu")
                || simple.contains("main_menu")
                || simple.contains("homescreen")
                || simple.contains("home_screen")
                || simple.equals("home");
    }
}
