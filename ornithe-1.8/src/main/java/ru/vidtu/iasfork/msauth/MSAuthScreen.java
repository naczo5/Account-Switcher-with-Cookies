package ru.vidtu.iasfork.msauth;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.locale.I18n;
import net.minecraft.text.Formatting;

public class MSAuthScreen extends Screen {
	public static final String[] symbols = new String[]{"▃ ▄ ▅ ▆ ▇ █ ▇ ▆ ▅ ▄ ▃", "_ ▃ ▄ ▅ ▆ ▇ █ ▇ ▆ ▅ ▄",
			"_ _ ▃ ▄ ▅ ▆ ▇ █ ▇ ▆ ▅", "_ _ _ ▃ ▄ ▅ ▆ ▇ █ ▇ ▆", "_ _ _ _ ▃ ▄ ▅ ▆ ▇ █ ▇", "_ _ _ _ _ ▃ ▄ ▅ ▆ ▇ █",
			"_ _ _ _ ▃ ▄ ▅ ▆ ▇ █ ▇", "_ _ _ ▃ ▄ ▅ ▆ ▇ █ ▇ ▆", "_ _ ▃ ▄ ▅ ▆ ▇ █ ▇ ▆ ▅", "_ ▃ ▄ ▅ ▆ ▇ █ ▇ ▆ ▅ ▄",
			"▃ ▄ ▅ ▆ ▇ █ ▇ ▆ ▅ ▄ ▃", "▄ ▅ ▆ ▇ █ ▇ ▆ ▅ ▄ ▃ _", "▅ ▆ ▇ █ ▇ ▆ ▅ ▄ ▃ _ _", "▆ ▇ █ ▇ ▆ ▅ ▄ ▃ _ _ _",
			"▇ █ ▇ ▆ ▅ ▄ ▃ _ _ _ _", "█ ▇ ▆ ▅ ▄ ▃ _ _ _ _ _", "▇ █ ▇ ▆ ▅ ▄ ▃ _ _ _ _", "▆ ▇ █ ▇ ▆ ▅ ▄ ▃ _ _ _",
			"▅ ▆ ▇ █ ▇ ▆ ▅ ▄ ▃ _ _", "▄ ▅ ▆ ▇ █ ▇ ▆ ▅ ▄ ▃ _"};
	public Screen prev;
	public List<String> text = new ArrayList<String>();
	public boolean endTask = false;
	public int tick;

	public MSAuthScreen(Screen prev) {
		this.prev = prev;
		AuthSys.start(this);
	}

	@Override
	public void init() {
		buttons.add(new ButtonWidget(0, width / 2 - 50, height - 24, 100, 20, I18n.translate("gui.cancel")));
	}

	@Override
	protected void buttonClicked(ButtonWidget button) {
		if (button.id == 0) {
			minecraft.openScreen(prev);
		}
	}

	@Override
	public void tick() {
		tick++;
	}

	@Override
	public void render(int mouseX, int mouseY, float delta) {
		renderBackground();
		drawCenteredString(textRenderer, I18n.translate("ias.msauth.title"), width / 2, 10, -1);
		for (int i = 0; i < text.size(); i++) {
			drawCenteredString(textRenderer, text.get(i), width / 2, height / 2 + i * 10, -1);
		}
		if (!endTask) {
			drawCenteredString(textRenderer, symbols[tick % symbols.length], width / 2, height / 3 * 2, -256);
		}
		super.render(mouseX, mouseY, delta);
	}

	@Override
	public void removed() {
		AuthSys.stop();
		super.removed();
	}

	public void setState(final String s) {
		final Minecraft minecraft = Minecraft.getInstance();
		minecraft.executeTask(new Runnable() {
			@Override
			public void run() {
				text = minecraft.textRenderer.split(I18n.translate(s), width);
			}
		});
	}

	public void error(final String error) {
		final Minecraft minecraft = Minecraft.getInstance();
		minecraft.executeTask(new Runnable() {
			@Override
			public void run() {
				text = minecraft.textRenderer.split(
						Formatting.RED + I18n.translate("ias.msauth.error", error), width);
				endTask = true;
			}
		});
	}
}
