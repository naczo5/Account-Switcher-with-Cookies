package the_fireplace.ias.gui;

import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.locale.I18n;
import ru.vidtu.iasfork.msauth.MSAuthScreen;
import the_fireplace.ias.account.ExtendedAccountData;

/**
 * The GUI where the alt is added
 * @author The_Fireplace
 * @author evilmidget38
 */
public class GuiAddAccount extends AbstractAccountGui {

	public GuiAddAccount()
	{
		super("ias.addaccount");
	}

	@Override
	public void init() {
		super.init();
		buttons.add(new ButtonWidget(13, width / 2 - 60, height / 3 * 2 - 24, 120, 20, I18n.translate("ias.msauth.btn")));
		buttons.add(new ButtonWidget(14, width / 2 - 60, height / 3 * 2, 120, 20, I18n.translate("ias.add.cookie")));
		buttons.add(new ButtonWidget(15, width / 2 - 60, height / 3 * 2 + 24, 120, 20, I18n.translate("ias.providers")));
	}

	@Override
	protected void buttonClicked(ButtonWidget button) {
		if (button.id == 13) {
			minecraft.openScreen(new MSAuthScreen(this));
			return;
		}
		if (button.id == 14) {
			// Keep this initialized form as the import screen's visual parent, then
			// open a fresh account list once the import succeeds.
			minecraft.openScreen(new GuiCookieImport(this, true));
			return;
		}
		if (button.id == 15) {
			minecraft.openScreen(new GuiProviders(this));
			return;
		}
		super.buttonClicked(button);
	}

	@Override
	public void complete()
	{
		ExtendedAccountData account = new ExtendedAccountData(getUsername(), getPassword(), getUsername());
		java.util.ArrayList<com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData> alts = AltDatabase.getInstance().getAlts();
		synchronized (alts) {
			alts.add(account);
		}
	}
}
