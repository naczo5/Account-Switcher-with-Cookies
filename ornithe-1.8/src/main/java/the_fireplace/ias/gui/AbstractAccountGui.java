package the_fireplace.ias.gui;

import com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.locale.I18n;
import org.lwjgl.input.Keyboard;
import the_fireplace.iasencrypt.EncryptionTools;

import java.io.IOException;
import java.util.ArrayList;

/**
 * @author evilmidget38
 * @author The_Fireplace
 */
public abstract class AbstractAccountGui extends Screen
{
	private final String actionString;
	private TextFieldWidget username;
	private TextFieldWidget password;
	private ButtonWidget complete;
	protected boolean hasUserChanged = false;

	public AbstractAccountGui(String actionString)
	{
		this.actionString = actionString;
	}

	@Override
	public void init() {
		Keyboard.enableRepeatEvents(true);
		this.buttons.clear();
		this.buttons.add(complete = new ButtonWidget(2, this.width / 2 - 152, this.height - 28, 150, 20, I18n.translate(this.actionString)));
		this.buttons.add(new ButtonWidget(3, this.width / 2 + 2, this.height - 28, 150, 20, I18n.translate("gui.cancel")));
		username = new TextFieldWidget(0, this.textRenderer, this.width / 2 - 100, 60, 200, 20);
		username.setFocused(true);
		username.setMaxLength(64);
		password = new GuiPasswordField(1, this.textRenderer, this.width / 2 - 100, 90, 200, 20);
		password.setMaxLength(64);
		complete.active = false;
	}

	@Override
	public void render(int par1, int par2, float par3) {
		this.renderBackground();
		this.drawCenteredString(textRenderer, I18n.translate(this.actionString), this.width / 2, 7, -1);
		this.drawCenteredString(textRenderer, I18n.translate("ias.username"), this.width / 2 - 130, 66, -1);
		this.drawCenteredString(textRenderer, I18n.translate("ias.password"), this.width / 2 - 130, 96, -1);
		username.render();
		password.render();
		super.render(par1, par2, par3);
	}

	@Override
	protected void keyPressed(char character, int keyIndex) {
		if (keyIndex == Keyboard.KEY_ESCAPE) {
			escape();
		} else if (keyIndex == Keyboard.KEY_RETURN) {
			if(username.isFocused()){
				username.setFocused(false);
				password.setFocused(true);
			}else if(password.isFocused() && complete.active){
				complete();
				escape();
			}
		} else if(keyIndex == Keyboard.KEY_TAB){
			username.setFocused(!username.isFocused());
			password.setFocused(!password.isFocused());
		} else {
			// TextFieldWidget checks if it's focused before doing anything
			username.keyPressed(character, keyIndex);
			password.keyPressed(character, keyIndex);
			if(username.isFocused())
				hasUserChanged = true;
		}
	}

	@Override
	public void tick()
	{
		username.tick();
		password.tick();
		complete.active = canComplete();
	}

	@Override
	protected void buttonClicked(ButtonWidget button){
		if (button.active)
		{
			if(button.id == 2){
				complete();
				escape();
			}else if(button.id == 3){
				escape();
			}
		}
	}

	@Override
	protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
		super.mouseClicked(mouseX, mouseY, mouseButton);
		username.mouseClicked(mouseX, mouseY, mouseButton);
		password.mouseClicked(mouseX, mouseY, mouseButton);
	}

	@Override
	public void removed()
	{
		Keyboard.enableRepeatEvents(false);
	}

	/**
	 * Return to the Account Selector
	 */
	private void escape(){
		minecraft.openScreen(new GuiAccountSelector());
	}

	public String getUsername()
	{
		return username.getText();
	}

	public String getPassword()
	{
		return password.getText();
	}

	public void setUsername(String username)
	{
		this.username.setText(username);
	}

	public void setPassword(String password)
	{
		this.password.setText(password);
	}

	protected boolean accountNotInList(){
		// The merge in Config.save() can run on a worker thread, so this pass is
		// paired with that merge's lock. The scan is short and runs from tick(), so
		// holding the monitor here cannot stall a frame behind a merge.
		ArrayList<AccountData> alts = AltDatabase.getInstance().getAlts();
		synchronized (alts) {
			for(AccountData data : alts)
				if(EncryptionTools.decode(data.user).equals(getUsername()))
					return false;
		}
		return true;
	}

	public boolean canComplete()
	{
		return getUsername().length() > 0 && accountNotInList();
	}

	public abstract void complete();
}
