package the_fireplace.ias.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.platform.GlStateManager;

/**
 * Vanilla-looking button with an optional label color. 1.8.9 {@link ButtonWidget}
 * has no equivalent of the Forge {@code packedFGColour} field, and the "Delete
 * All" button needs a red label while it stays enabled.
 */
public class IASButton extends ButtonWidget {

	/** Optional label color, {@code 0} keeps the vanilla colors. */
	public int packedColor;

	public IASButton(int buttonId, int x, int y, int widthIn, int heightIn, String buttonText) {
		super(buttonId, x, y, widthIn, heightIn, buttonText);
	}

	/** 1.8.9 keeps the widget height protected; the tooltip hit tests need it. */
	public int getHeight() {
		return this.height;
	}

	@Override
	public void render(Minecraft minecraft, int mouseX, int mouseY) {
		if (!this.visible) {
			return;
		}
		minecraft.getTextureManager().bind(WIDGETS_LOCATION);
		GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
		this.hovered = mouseX >= this.x && mouseY >= this.y
				&& mouseX < this.x + this.width && mouseY < this.y + this.height;
		int k = this.getYImage(this.hovered);
		GlStateManager.enableBlend();
		GlStateManager.blendFuncSeparate(770, 771, 1, 0);
		GlStateManager.blendFunc(770, 771);
		this.drawTexture(this.x, this.y, 0, 46 + k * 20, this.width / 2, this.height);
		this.drawTexture(this.x + this.width / 2, this.y, 200 - this.width / 2, 46 + k * 20, this.width / 2, this.height);
		int color = 14737632;
		if (packedColor != 0) {
			color = packedColor;
		} else if (!this.active) {
			color = 10526880;
		} else if (this.hovered) {
			color = 16777120;
		}
		this.drawCenteredString(minecraft.textRenderer, this.message, this.x + this.width / 2,
				this.y + (this.height - 8) / 2, color);
	}
}
