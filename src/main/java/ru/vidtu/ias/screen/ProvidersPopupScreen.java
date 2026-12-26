/*
 * In-Game Account Switcher is a mod for Minecraft that allows you to change your logged in account in-game, without restarting Minecraft.
 * Copyright (C) 2015-2022 The_Fireplace
 * Copyright (C) 2021-2026 VidTu
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>
 */

package ru.vidtu.ias.screen;

import net.minecraft.ChatFormatting;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else
/*import net.minecraft.client.gui.GuiGraphics;*/
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;
import ru.vidtu.ias.account.Account;
import ru.vidtu.ias.auth.provider.ProviderStatus;
import ru.vidtu.ias.crypt.Crypt;
import ru.vidtu.ias.crypt.DummyCrypt;
import ru.vidtu.ias.platform.IStonecutter;

import java.time.Duration;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Account providers selection popup screen.
 * Lists available external account providers (currently Localts Store), with room for future providers.
 *
 * @author VidTu
 */
final class ProvidersPopupScreen extends Screen {
    private static final int PANEL_HALF_W = 115;
    private static final int PANEL_HALF_H = 98;

    private final Screen parent;
    private final Consumer<Account> handler;
    private final Crypt crypt;
    private MultiLineLabel subtitleLabel;

    ProvidersPopupScreen(Screen parent, Consumer<Account> handler, Crypt crypt) {
        super(Component.translatable("ias.providers.title"));
        this.parent = parent;
        this.handler = handler;
        this.crypt = crypt != null ? crypt : DummyCrypt.INSTANCE;
    }

    @Override
    protected void init() {
        assert this.minecraft != null;

        if (this.parent != null) {
            //? if >=1.21.11 {
            this.parent.init(this.width, this.height);
            //?} else
            /*this.parent.init(this.minecraft, this.width, this.height);*/
        }

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        this.subtitleLabel = MultiLineLabel.create(this.font, Component.translatable("ias.providers.subtitle"), PANEL_HALF_W * 2 - 20);

        // Localts Store provider button
        PopupButton localtsBtn = new PopupButton(centerX - 100, centerY - 36, 200, 24,
                Component.translatable("ias.providers.localts"), btn -> {
            //$set_screen 'this.minecraft' 'new LocaltsPopupScreen(this, this.handler, this.crypt)'
            this.minecraft.gui.setScreen(new LocaltsPopupScreen(this, this.handler, this.crypt));
        }, Supplier::get);
        localtsBtn.setTooltip(Tooltip.create(Component.translatable("ias.providers.localts.desc")));
        localtsBtn.setTooltipDelay(Duration.ofMillis(250L));
        localtsBtn.color(1.0F, 0.75F, 0.35F, true);
        this.addRenderableWidget(localtsBtn);

        // RaveAlts provider button
        PopupButton raveAltsBtn = new PopupButton(centerX - 100, centerY - 8, 200, 24,
                Component.translatable("ias.providers.ravealts"), btn -> {
            //$set_screen 'this.minecraft' 'new RaveAltsPopupScreen(this, this.handler, this.crypt)'
            this.minecraft.gui.setScreen(new RaveAltsPopupScreen(this, this.handler, this.crypt));
        }, Supplier::get);
        raveAltsBtn.setTooltip(Tooltip.create(Component.translatable("ias.providers.ravealts.desc")));
        raveAltsBtn.setTooltipDelay(Duration.ofMillis(250L));
        raveAltsBtn.color(0.55F, 0.55F, 1.0F, true);
        this.addRenderableWidget(raveAltsBtn);

        // Upcoming providers placeholder
        PopupButton moreBtn = new PopupButton(centerX - 100, centerY + 20, 200, 24,
                Component.translatable("ias.providers.more"), btn -> {}, Supplier::get);
        moreBtn.setTooltip(Tooltip.create(Component.translatable("ias.providers.more.tip")));
        moreBtn.setTooltipDelay(Duration.ofMillis(250L));
        moreBtn.active = false;
        this.addRenderableWidget(moreBtn);

        // Back button
        PopupButton backBtn = new PopupButton(centerX - 50, centerY + 56, 100, 20,
                CommonComponents.GUI_BACK, btn -> this.onClose(), Supplier::get);
        this.addRenderableWidget(backBtn);
    }

    @Override
    //? if >=26.4 {
    public void extractRenderState(GuiGraphicsExtractor graphics) {
    //?} elif >=26.1 {
    /*public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    *///?} else
    /*public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {*/
        assert this.minecraft != null;
        Matrix3x2fStack pose = graphics.pose();

        //? if >=26.4 {
        super.extractRenderState(graphics);
        //?} elif >=26.1 {
        /*super.extractRenderState(graphics, mouseX, mouseY, delta);
        *///?} else
        /*super.render(graphics, mouseX, mouseY, delta);*/

        pose.pushMatrix();
        pose.scale(1.5F, 1.5F);
        //? if >=26.1 {
        graphics.centeredText(this.font, this.title, (int) (this.width / 3.0F), (int) ((this.height / 2.0F - 88) / 1.5F), 0xFF_FF_FF_FF);
        //?} else
        /*graphics.drawCenteredString(this.font, this.title, (int) (this.width / 3.0F), (int) ((this.height / 2.0F - 88) / 1.5F), 0xFF_FF_FF_FF);*/
        pose.popMatrix();

        if (this.subtitleLabel != null) {
            IStonecutter.renderMultilineLabelCentered(this.subtitleLabel, graphics, this.width / 2, this.height / 2 - 66);
        }
    }

    @Override
    //? if >=26.4 {
    public void extractBackground(GuiGraphicsExtractor graphics) {
    //?} elif >=26.1 {
    /*public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
    *///?} else
    /*public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {*/
        assert this.minecraft != null;

        if (this.parent != null) {
            //? if >=26.4 {
            graphics.extractWithoutMouse(() -> this.parent.extractRenderStateWithTooltipAndSubtitles(graphics));
            //?} elif >=26.1 {
            /*this.parent.extractRenderStateWithTooltipAndSubtitles(graphics, 0, 0, delta);
            *///?} elif >= 1.21.10 {
            /*this.parent.renderWithTooltipAndSubtitles(graphics, 0, 0, delta);
            *///?} else
            /*this.parent.renderWithTooltip(graphics, 0, 0, delta);*/
            graphics.nextStratum();
            graphics.fill(0, 0, this.width, this.height, 0x80_00_00_00);
        } else {
            //? if >=26.4 {
            super.extractBackground(graphics);
            //?} elif >=26.1 {
            /*super.extractBackground(graphics, mouseX, mouseY, delta);
            *///?} else
            /*super.renderBackground(graphics, mouseX, mouseY, delta);*/
        }

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        graphics.fill(centerX - PANEL_HALF_W, centerY - PANEL_HALF_H, centerX + PANEL_HALF_W, centerY + PANEL_HALF_H, 0xF8_20_20_30);
        graphics.fill(centerX - PANEL_HALF_W + 1, centerY - PANEL_HALF_H - 1, centerX + PANEL_HALF_W - 1, centerY - PANEL_HALF_H, 0xF8_20_20_30);
        graphics.fill(centerX - PANEL_HALF_W + 1, centerY + PANEL_HALF_H, centerX + PANEL_HALF_W - 1, centerY + PANEL_HALF_H + 1, 0xF8_20_20_30);
    }

    Screen parent() {
        return this.parent;
    }

    static Component toComponent(ProviderStatus status) {
        if (status == null || status.isEmpty()) {
            return Component.empty();
        }
        ChatFormatting fmt = switch (status.tone()) {
            case INFO -> ChatFormatting.YELLOW;
            case SUCCESS -> ChatFormatting.GREEN;
            case WARNING -> ChatFormatting.GOLD;
            case ERROR -> ChatFormatting.RED;
        };
        if (status.isTranslatable()) {
            return Component.translatable(status.translationKey(), status.args()).withStyle(fmt);
        }
        return Component.literal(status.literal()).withStyle(fmt);
    }

    @Override
    public void onClose() {
        assert this.minecraft != null;
        //$set_screen 'this.minecraft' 'this.parent'
        this.minecraft.gui.setScreen(this.parent);
    }
}
