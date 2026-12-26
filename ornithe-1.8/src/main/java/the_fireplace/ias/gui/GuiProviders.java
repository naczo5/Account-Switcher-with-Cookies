package the_fireplace.ias.gui;

import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.locale.I18n;
import org.lwjgl.input.Keyboard;
import ru.vidtu.ias.auth.provider.ProviderStatus;

import java.io.IOException;
import java.util.List;

/**
 * Account providers selection hub for 1.8.9.
 * Currently supports the Localts Store, with room for additional providers in future updates.
 */
public class GuiProviders extends Screen {
    private final Screen parent;

    public GuiProviders(Screen parent) {
        this.parent = parent;
    }

    @Override
    public void init() {
        Keyboard.enableRepeatEvents(true);
        this.buttons.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        // Localts Store provider
        this.buttons.add(new ButtonWidget(0, centerX - 100, centerY - 36, 200, 24, I18n.translate("ias.providers.localts")));

        // RaveAlts provider
        this.buttons.add(new ButtonWidget(3, centerX - 100, centerY - 8, 200, 24, I18n.translate("ias.providers.ravealts")));

        // Future providers placeholder
        ButtonWidget moreBtn = new ButtonWidget(1, centerX - 100, centerY + 20, 200, 24, I18n.translate("ias.providers.more"));
        moreBtn.active = false;
        this.buttons.add(moreBtn);

        // Back
        this.buttons.add(new ButtonWidget(2, centerX - 50, centerY + 56, 100, 20, I18n.translate("gui.back")));
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (!button.active) return;

        if (button.id == 0) {
            this.minecraft.openScreen(new GuiLocalts(this));
        } else if (button.id == 3) {
            this.minecraft.openScreen(new GuiRaveAlts(this));
        } else if (button.id == 2) {
            this.minecraft.openScreen(this.parent);
        }
    }

    @Override
    protected void keyPressed(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.minecraft.openScreen(this.parent);
            return;
        }
        super.keyPressed(typedChar, keyCode);
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
        super.removed();
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        if (this.parent != null) {
            this.parent.render(0, 0, partialTicks);
        }
        this.renderBackground();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        this.drawCenteredString(this.textRenderer, I18n.translate("ias.providers.title"), centerX, centerY - 74, 0xFFFFFF);
        List<String> subtitleLines = this.textRenderer.split(I18n.translate("ias.providers.subtitle"), this.width - 40);
        int subtitleY = centerY - 54;
        for (String line : subtitleLines) {
            this.drawCenteredString(this.textRenderer, line, centerX, subtitleY, 0xAAAAAA);
            subtitleY += 9;
        }

        super.render(mouseX, mouseY, partialTicks);
    }

    static String formatStatus(ProviderStatus status) {
        if (status == null || status.isEmpty()) return "";
        if (status.isTranslatable()) {
            try {
                return I18n.translate(status.translationKey(), status.args());
            } catch (Throwable ignored) {
                return status.translationKey();
            }
        }
        return status.literal();
    }
}
