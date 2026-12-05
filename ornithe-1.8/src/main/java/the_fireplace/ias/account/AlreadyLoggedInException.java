package the_fireplace.ias.account;

import net.minecraft.locale.I18n;

public class AlreadyLoggedInException extends Exception {
	@Override
	public String getLocalizedMessage(){
		return I18n.translate("ias.alreadyloggedin");
	}
}
