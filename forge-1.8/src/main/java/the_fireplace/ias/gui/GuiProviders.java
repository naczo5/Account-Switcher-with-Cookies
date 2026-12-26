package the_fireplace.ias.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import ru.vidtu.ias.auth.provider.ProviderStatus;

import java.io.IOException;
import java.util.List;

/**
 * Account providers selection hub for 1.8.9.
 * Currently supports the Localts Store, with room for additional providers in future updates.
 */
public class GuiProviders extends GuiScreen {
    private final GuiScreen parent;

    public GuiProviders(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        // Localts Store provider
        this.buttonList.add(new GuiButton(0, centerX - 100, centerY - 36, 200, 24, I18n.format("ias.providers.localts")));

        // RaveAlts provider
        this.buttonList.add(new GuiButton(3, centerX - 100, centerY - 8, 200, 24, I18n.format("ias.providers.ravealts")));

        // Future providers placeholder
        GuiButton moreBtn = new GuiButton(1, centerX - 100, centerY + 20, 200, 24, I18n.format("ias.providers.more"));
        moreBtn.enabled = false;
        this.buttonList.add(moreBtn);

        // Back
        this.buttonList.add(new GuiButton(2, centerX - 50, centerY + 56, 100, 20, I18n.format("gui.back")));
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (!button.enabled) return;

        if (button.id == 0) {
            this.mc.displayGuiScreen(new GuiLocalts(this));
        } else if (button.id == 3) {
            this.mc.displayGuiScreen(new GuiRaveAlts(this));
        } else if (button.id == 2) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (this.parent != null) {
            this.parent.drawScreen(0, 0, partialTicks);
        }
        this.drawDefaultBackground();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        this.drawCenteredString(this.fontRendererObj, I18n.format("ias.providers.title"), centerX, centerY - 74, 0xFFFFFF);
        List<String> subtitleLines = this.fontRendererObj.listFormattedStringToWidth(I18n.format("ias.providers.subtitle"), this.width - 40);
        int subtitleY = centerY - 54;
        for (String line : subtitleLines) {
            this.drawCenteredString(this.fontRendererObj, line, centerX, subtitleY, 0xAAAAAA);
            subtitleY += 9;
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    static String formatStatus(ProviderStatus status) {
        if (status == null || status.isEmpty()) return "";
        if (status.isTranslatable()) {
            try {
                return I18n.format(status.translationKey(), status.args());
            } catch (Throwable ignored) {
                return status.translationKey();
            }
        }
        return status.literal();
    }
}
