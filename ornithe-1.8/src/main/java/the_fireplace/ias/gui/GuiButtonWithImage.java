package the_fireplace.ias.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.resource.Identifier;

/**
 * The account-switcher button with the IAS image on it.
 * @author The_Fireplace
 */
public class GuiButtonWithImage extends ButtonWidget {

	private static final Identifier customButtonTextures = new Identifier("ias:textures/gui/custombutton.png");
	/**
	 * Optional label color. 1.8.9 {@link ButtonWidget} has no equivalent of the
	 * Forge {@code packedFGColour} field, so the button carries its own.
	 */
	public int packedColor;

	public GuiButtonWithImage(int buttonId, int x, int y, int widthIn,
			int heightIn, String buttonText) {
		super(buttonId, x, y, widthIn, heightIn, buttonText);
	}

	@Override
	public void render(Minecraft minecraft, int mouseX, int mouseY)
	{
		if (this.visible)
		{
			TextRenderer textRenderer = minecraft.textRenderer;
			minecraft.getTextureManager().bind(customButtonTextures);
			GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
			this.hovered = mouseX >= this.x && mouseY >= this.y && mouseX < this.x + this.width && mouseY < this.y + this.height;
			int k = this.getYImage(this.hovered);
			GlStateManager.enableBlend();
			GlStateManager.blendFuncSeparate(770, 771, 1, 0);
			GlStateManager.blendFunc(770, 771);
			this.drawTexture(this.x, this.y, 0, 46 + k * 20, this.width / 2, this.height);
			this.drawTexture(this.x + this.width / 2, this.y, 200 - this.width / 2, 46 + k * 20, this.width / 2, this.height);
			int l = 14737632;

			if (packedColor != 0)
			{
				l = packedColor;
			}
			else if (!this.active)
			{
				l = 10526880;
			}
			else if (this.hovered)
			{
				l = 16777120;
			}

			this.drawCenteredString(textRenderer, this.message, this.x + this.width / 2, this.y + (this.height - 8) / 2, l);
		}
	}
}
