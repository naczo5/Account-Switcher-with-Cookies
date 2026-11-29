package the_fireplace.ias.gui;

import com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import the_fireplace.ias.account.ExtendedAccountData;
import the_fireplace.iasencrypt.EncryptionTools;

import java.util.ArrayList;
/**
 * The GUI where the alt is added
 * @author The_Fireplace
 * @author evilmidget38
 */
class GuiEditAccount extends AbstractAccountGui {
	private final ExtendedAccountData data;

	public GuiEditAccount(ExtendedAccountData data){
		super("ias.editaccount");
		this.data = data;
	}

	@Override
	public void init() {
		super.init();
		setUsername(EncryptionTools.decode(data.user));
		setPassword(EncryptionTools.decode(data.pass));
		if (data.isCookieSession() || (data.cookieAccessToken() != null && !data.cookieAccessToken().isEmpty()) || (data.cookieRefreshToken() != null && !data.cookieRefreshToken().isEmpty())) {
			this.buttons.add(new net.minecraft.client.gui.widget.ButtonWidget(10, this.width / 2 - 100, this.height - 52, 200, 20, "Manage Skin / Name Online"));
		}
	}

	@Override
	protected void buttonClicked(net.minecraft.client.gui.widget.ButtonWidget button) {
		super.buttonClicked(button);
		if (button.id == 10) {
			this.minecraft.openScreen(new GuiManageProfile(this, this.data));
		}
	}

	@Override
	public void complete()
	{
		ExtendedAccountData updated = new ExtendedAccountData(getUsername(), getPassword(), hasUserChanged ? getUsername() : data.alias, data.useCount, data.lastused, data.premium);
		updated.cookieSession = data.cookieSession;
		updated.cookieUuid = data.cookieUuid;
		updated.cookieAccess = data.cookieAccess;
		updated.cookieRefresh = data.cookieRefresh;
		// The lookup and the write it indexes are one critical section: a merge
		// appending between them would leave the index stale. The list is passed
		// in so the locked section never calls into Config (AltDatabase's
		// fallback can take Config's monitors, which the merge holds in the
		// opposite order).
		ArrayList<AccountData> alts = AltDatabase.getInstance().getAlts();
		synchronized (alts) {
			int index = resolveDbIndex(alts);
			if (index >= 0) {
				alts.set(index, updated);
			} else {
				// The edited entry is gone; keep the edit instead of overwriting whatever
				// account now sits at the row index the selector was showing.
				alts.add(updated);
			}
		}
	}

	/**
	 * Finds the edited account in AltDatabase. The selector's list is filtered by
	 * its search box, so the row index it shows is not a database index. Identity
	 * is checked first because the selector hands over the stored instance; value
	 * equality is the fallback for entries the selector rewrote while converting
	 * legacy account data.
	 */
	private int resolveDbIndex(ArrayList<AccountData> alts) {
		// The merge in Config.save() can run on a worker thread; hold that merge's
		// lock across both passes so the list cannot change mid-iteration. The
		// caller passes the already-locked list in.
		synchronized (alts) {
			for (int i = 0; i < alts.size(); i++) {
				if (alts.get(i) == data) {
					return i;
				}
			}
			for (int i = 0; i < alts.size(); i++) {
				if (data.equals(alts.get(i))) {
					return i;
				}
			}
		}
		return -1;
	}

}
