package the_fireplace.ias.tools;

import org.lwjgl.Sys;

import java.awt.Desktop;
import java.net.URI;

/**
 * Shared 1.8.9 helper for opening external URLs in the user's browser.
 */
public final class BrowserTools {
    private BrowserTools() {
    }

    public static void openUrl(String url) {
        try {
            Sys.openURL(url);
        } catch (Throwable t) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URI(url));
                }
            } catch (Throwable ignored) {
            }
        }
    }
}
