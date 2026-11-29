package the_fireplace.ias.gui;

import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;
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
	public void initGui() {
		super.initGui();
		buttonList.add(new GuiButton(13, width / 2 - 60, height / 3 * 2 - 24, 120, 20, I18n.format("ias.msauth.btn")));
		buttonList.add(new GuiButton(14, width / 2 - 60, height / 3 * 2, 120, 20, I18n.format("ias.add.cookie")));
		buttonList.add(new GuiButton(15, width / 2 - 60, height / 3 * 2 + 24, 120, 20, I18n.format("ias.providers")));
	}

	@Override
	protected void actionPerformed(GuiButton button) {
		if (button.id == 13) {
			mc.displayGuiScreen(new MSAuthScreen(this));
			return;
		}
		if (button.id == 14) {
			// Keep this initialized form as the import screen's visual parent, then
			// open a fresh account list once the import succeeds.
			mc.displayGuiScreen(new GuiCookieImport(this, true));
			return;
		}
		if (button.id == 15) {
			mc.displayGuiScreen(new GuiProviders(this));
			return;
		}
		super.actionPerformed(button);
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
