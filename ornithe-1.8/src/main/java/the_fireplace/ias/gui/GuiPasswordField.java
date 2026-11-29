package the_fireplace.ias.gui;

import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.TextRenderer;
import org.lwjgl.input.Keyboard;

/**
 * Password field that renders asterisks instead of the typed text.
 */
public class GuiPasswordField extends TextFieldWidget
{
	public GuiPasswordField(int componentId, TextRenderer fontrendererObj, int x, int y, int par5Width, int par6Height)
	{
		super(componentId, fontrendererObj, x, y, par5Width, par6Height);
	}

	@Override
	public void render()
	{
		String password = getText();
		replaceText(repeat('*', getText().length()));
		super.render();
		replaceText(password);
	}

	@Override
	public boolean keyPressed(char typedChar, int keyCode)
	{
		// Ignore ctrl+c and ctrl+x to prevent copying the contents of the field
		boolean ctrl = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL);
		if (ctrl && (keyCode == Keyboard.KEY_C || keyCode == Keyboard.KEY_X)) {
			return false;
		}
		return super.keyPressed(typedChar, keyCode);
	}

	@Override
	public void mouseClicked(int mouseX, int mouseY, int mouseButton)
	{
		// Minecraft has variable-width fonts, so replace the text with asterisks so that the correct cursor position is calculated
		String password = getText();
		replaceText(repeat('*', getText().length()));
		super.mouseClicked(mouseX, mouseY, mouseButton);
		replaceText(password);

	}

	/**
	 * Sets the text of the field while maintaining the cursor positions
	 * @param newText
	 */
	private void replaceText(String newText)
	{
		int cursorPosition = getCursor();
		int selectionEnd = getSelectionEnd();
		setText(newText);
		setCursor(cursorPosition);
		setSelectionEnd(selectionEnd);
	}

	private static String repeat(char value, int count) {
		StringBuilder builder = new StringBuilder(count);
		for (int i = 0; i < count; i++) {
			builder.append(value);
		}
		return builder.toString();
	}
}
