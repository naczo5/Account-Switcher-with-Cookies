package the_fireplace.ias.config;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.locale.I18n;
import ru.vidtu.ias.config.IASConfig;
import the_fireplace.ias.IAS;

/**
 * The in-game config screen. Replaces the Forge {@code GuiConfig} based screen:
 * the two options are toggled in place and persisted to {@code config/cookieias/ias.json}.
 *
 * @author The_Fireplace
 */
public class IASConfigGui extends Screen {
	private static final int OPTION_CASESENSITIVE = 0;
	private static final int OPTION_ENABLERELOG = 1;
	private static final int BUTTON_DONE = 200;

	private final Screen parent;
	private ButtonWidget caseSensitive;
	private ButtonWidget enableRelog;

	public IASConfigGui(Screen parentScreen) {
		this.parent = parentScreen;
	}

	@Override
	public void init() {
		this.buttons.clear();
		int optionWidth = 150;
		int optionX = this.width / 2 - optionWidth / 2;
		this.buttons.add(caseSensitive = new ButtonWidget(OPTION_CASESENSITIVE, optionX, this.height / 6 + 48, optionWidth, 20,
				label(ConfigValues.CASESENSITIVE_NAME, ConfigValues.CASESENSITIVE)));
		this.buttons.add(enableRelog = new ButtonWidget(OPTION_ENABLERELOG, optionX, this.height / 6 + 72, optionWidth, 20,
				label(ConfigValues.ENABLERELOG_NAME, ConfigValues.ENABLERELOG)));
		this.buttons.add(new ButtonWidget(BUTTON_DONE, this.width / 2 - 100, this.height / 6 + 168, 200, 20,
				I18n.translate("gui.done")));
	}

	@Override
	protected void buttonClicked(ButtonWidget button) {
		if (button.id == OPTION_CASESENSITIVE) {
			IASConfig.caseSensitiveSearch = !IASConfig.caseSensitiveSearch;
			IAS.syncConfig();
			caseSensitive.message = label(ConfigValues.CASESENSITIVE_NAME, ConfigValues.CASESENSITIVE);
		} else if (button.id == OPTION_ENABLERELOG) {
			IASConfig.enableRelog = !IASConfig.enableRelog;
			IAS.syncConfig();
			enableRelog.message = label(ConfigValues.ENABLERELOG_NAME, ConfigValues.ENABLERELOG);
		} else if (button.id == BUTTON_DONE) {
			this.minecraft.openScreen(this.parent);
		}
	}

	@Override
	public void render(int mouseX, int mouseY, float delta) {
		this.renderBackground();
		this.drawCenteredString(this.textRenderer, I18n.translate("ias.cfg.title"), this.width / 2, 15, 0xFFFFFF);
		super.render(mouseX, mouseY, delta);
	}

	@Override
	public void removed() {
		IAS.syncConfig();
		super.removed();
	}

	private static String label(String translationKey, boolean value) {
		return I18n.translate(translationKey) + ": " + I18n.translate(value ? "ias.cfg.on" : "ias.cfg.off");
	}
}
