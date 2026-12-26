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
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.vidtu.ias.IAS;
import ru.vidtu.ias.account.Account;
import ru.vidtu.ias.auth.localts.LocaltsController;
import ru.vidtu.ias.auth.localts.LocaltsMe;
import ru.vidtu.ias.auth.localts.LocaltsProduct;
import ru.vidtu.ias.auth.provider.ProviderStatus;
import ru.vidtu.ias.config.IASConfig;
import ru.vidtu.ias.crypt.Crypt;
import ru.vidtu.ias.platform.IStonecutter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Localts marketplace integration popup screen.
 * Thin UI shell backed by {@link LocaltsController}.
 *
 * @author VidTu
 */
final class LocaltsPopupScreen extends Screen implements LocaltsController.Host {
    private static final Logger LOGGER = LoggerFactory.getLogger("IAS/LocaltsPopupScreen");

    private static final int PANEL_HALF_W = 125;
    private static final int PANEL_HALF_KEY = 80;
    private static final int PANEL_HALF_NORMAL = 92;
    private static final int PANEL_HALF_BUY = 96;

    private final Screen parent;
    private final Consumer<Account> handler;
    private final Crypt crypt;
    private final LocaltsController controller;

    private PopupBox apiKeyBox;
    private String draftApiKey;
    private boolean editingKey;
    private boolean buyingMode;
    private boolean initialRefreshTriggered;
    private Component statusText = Component.empty();

    public LocaltsPopupScreen(Screen parent, Consumer<Account> handler, Crypt crypt) {
        super(Component.translatable("ias.localts"));
        this.parent = parent;
        this.handler = handler;
        this.crypt = crypt;
        this.controller = new LocaltsController(this);
        this.draftApiKey = IASConfig.localtsApiKey != null ? IASConfig.localtsApiKey : "";
        this.editingKey = !this.controller.hasApiKey();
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
        this.clearWidgets();

        if (this.editingKey) {
            this.apiKeyBox = new PopupBox(this.font, centerX - 100, centerY - 25, 200, 20, this.apiKeyBox,
                    Component.translatable("ias.localts.key"), this::saveApiKey, false);
            this.apiKeyBox.setHint(Component.translatable("ias.localts.key.hint").withStyle(ChatFormatting.DARK_GRAY));
            this.apiKeyBox.setMaxLength(256);
            this.apiKeyBox.setValue(this.draftApiKey);
            this.apiKeyBox.setResponder(v -> this.draftApiKey = v);
            this.addRenderableWidget(this.apiKeyBox);

            PopupButton saveKeyBtn = new PopupButton(centerX - 100, centerY + 2, 98, 20,
                    Component.translatable("ias.localts.connect"), btn -> this.saveApiKey(), Supplier::get);
            saveKeyBtn.color(0.5F, 1.0F, 0.5F, true);
            this.addRenderableWidget(saveKeyBtn);

            PopupButton getApiKeyBtn = new PopupButton(centerX + 2, centerY + 2, 98, 20,
                    Component.translatable("ias.localts.getKey"), btn -> IStonecutter.openUrl("https://localts.store/user/settings#api-keys"), Supplier::get);
            getApiKeyBtn.color(0.5F, 0.75F, 1.0F, true);
            this.addRenderableWidget(getApiKeyBtn);

            PopupButton cancelBtn = new PopupButton(centerX - 50, centerY + 28, 100, 20,
                    CommonComponents.GUI_CANCEL, btn -> {
                if (this.controller.hasApiKey()) {
                    this.editingKey = false;
                    this.reInit();
                } else {
                    this.onClose();
                }
            }, Supplier::get);
            this.addRenderableWidget(cancelBtn);
        } else if (this.buyingMode) {
            this.apiKeyBox = null;

            int prodY = centerY - 56;
            this.addRenderableWidget(new PopupButton(centerX - 100, prodY, 20, 20, Component.literal("<"), btn -> {
                if (this.controller.prevProduct()) this.reInit();
            }, Supplier::get));
            this.addRenderableWidget(new PopupButton(centerX + 80, prodY, 20, 20, Component.literal(">"), btn -> {
                if (this.controller.nextProduct()) this.reInit();
            }, Supplier::get));

            int qtyY = centerY + 2;
            this.addRenderableWidget(new PopupButton(centerX - 45, qtyY, 20, 20, Component.literal("-"), btn -> {
                if (this.controller.decrementQty()) this.reInit();
            }, Supplier::get));
            this.addRenderableWidget(new PopupButton(centerX + 25, qtyY, 20, 20, Component.literal("+"), btn -> {
                if (this.controller.incrementQty()) this.reInit();
            }, Supplier::get));

            PopupButton confirmBuyBtn = new PopupButton(centerX - 80, centerY + 40, 160, 20,
                    Component.translatable("ias.localts.buy.confirm"), btn -> this.openPurchaseConfirmation(), Supplier::get);
            confirmBuyBtn.active = this.controller.canPurchaseSelected()
                    && !this.controller.isLoading() && !this.controller.isPurchasing();
            confirmBuyBtn.color(0.5F, 1.0F, 0.5F, true);
            this.addRenderableWidget(confirmBuyBtn);

            this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 66, 100, 20,
                    CommonComponents.GUI_BACK, btn -> {
                this.buyingMode = false;
                this.reInit();
            }, Supplier::get));
        } else {
            this.apiKeyBox = null;
            int btnW = 150;

            PopupButton buyAltsBtn = new PopupButton(centerX - btnW / 2, centerY - 28, btnW, 20,
                    Component.translatable("ias.localts.buy"), btn -> {
                this.buyingMode = true;
                this.controller.resetQty();
                this.reInit();
                this.controller.fetchProducts(false);
            }, Supplier::get);
            buyAltsBtn.color(0.5F, 1.0F, 0.5F, true);
            buyAltsBtn.active = !this.controller.isLoading();
            this.addRenderableWidget(buyAltsBtn);

            int importableCount = this.controller.importableAccounts().size();
            PopupButton importBtn = new PopupButton(centerX - btnW / 2, centerY - 4, btnW, 20,
                    Component.translatable("ias.localts.importAccounts", importableCount),
                    btn -> this.controller.importPackagedAccounts(), Supplier::get);
            importBtn.active = importableCount > 0 && !this.controller.isLoading();
            importBtn.color(0.5F, 0.75F, 1.0F, true);
            this.addRenderableWidget(importBtn);

            PopupButton refreshBtn = new PopupButton(centerX - 100, centerY + 22, 64, 20,
                    Component.translatable("ias.localts.refresh"), btn -> this.controller.refreshData(), Supplier::get);
            refreshBtn.active = !this.controller.isLoading() && !this.controller.isPurchasing();
            this.addRenderableWidget(refreshBtn);

            PopupButton browseStoreBtn = new PopupButton(centerX - 32, centerY + 22, 64, 20,
                    Component.translatable("ias.localts.store"), btn -> IStonecutter.openUrl("https://localts.store/store"), Supplier::get);
            browseStoreBtn.color(0.5F, 0.75F, 1.0F, true);
            this.addRenderableWidget(browseStoreBtn);

            this.addRenderableWidget(new PopupButton(centerX + 36, centerY + 22, 64, 20,
                    Component.translatable("ias.localts.keyBtn"), btn -> {
                this.draftApiKey = IASConfig.localtsApiKey != null ? IASConfig.localtsApiKey : "";
                this.editingKey = true;
                this.reInit();
            }, Supplier::get));

            this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 54, 100, 20,
                    CommonComponents.GUI_BACK, btn -> this.onClose(), Supplier::get));

            if (!this.initialRefreshTriggered && !this.editingKey && this.controller.user() == null && !this.controller.isLoading()) {
                this.initialRefreshTriggered = true;
                this.controller.refreshData();
            }
        }
    }

    private void reInit() {
        //? if >=1.21.11 {
        this.init(this.width, this.height);
        //?} else
        /*this.init(this.minecraft, this.width, this.height);*/
    }

    private void saveApiKey() {
        if (this.apiKeyBox == null) return;
        String key = this.apiKeyBox.getValue().strip();
        if (key.isBlank()) {
            this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.ERROR, "ias.error.localts.missingKey"));
            return;
        }
        IASConfig.localtsApiKey = key;
        try {
            IAS.saveConfig();
        } catch (Throwable t) {
            LOGGER.error("IAS: Unable to save config.", t);
        }
        this.editingKey = false;
        this.initialRefreshTriggered = true;
        this.controller.resetForNewApiKey();
        this.reInit();
        this.controller.refreshData();
    }

    private void openPurchaseConfirmation() {
        if (this.controller.isLoading() || this.controller.isPurchasing() || !this.controller.canPurchaseSelected()) return;
        assert this.minecraft != null;

        LocaltsProduct prod = this.controller.selectedProduct();
        if (prod == null) return;
        int qty = this.controller.purchaseQty();
        long total = (long) prod.priceInCredits() * qty;
        LocaltsMe user = this.controller.user();
        long balance = user != null ? user.balance() : 0L;

        ConfirmPopupScreen confirm = new ConfirmPopupScreen(this,
                Component.translatable("ias.localts.buy.confirm.title"),
                Component.translatable("ias.localts.buy.confirm.prompt", qty, prod.name(), total, balance),
                Component.translatable("ias.localts.buy.confirm.button"),
                () -> {
                    //$set_screen 'this.minecraft' 'this'
                    this.minecraft.gui.setScreen(this);
                    this.controller.executePurchase();
                });
        //$set_screen 'this.minecraft' 'confirm'
        this.minecraft.gui.setScreen(confirm);
    }

    @Override
    public void runOnUiThread(Runnable task) {
        if (this.minecraft != null) this.minecraft.execute(task);
    }

    @Override
    public boolean isScreenActive() {
        return !this.controller.isClosed() && currentScreen() == this;
    }

    @Override
    public boolean canOpenImporter() {
        return isScreenActive() && this.minecraft != null && this.minecraft.level == null;
    }

    @Override
    public String apiKey() {
        return IASConfig.localtsApiKey;
    }

    @Override
    public String formatStatusText(ProviderStatus status) {
        return ProvidersPopupScreen.toComponent(status).getString();
    }

    @Override
    public void onStateChanged() {
        this.reInit();
    }

    @Override
    public void onStatusChanged(ProviderStatus status) {
        this.statusText = ProvidersPopupScreen.toComponent(status);
    }

    @Override
    public void onExitBuyingMode() {
        this.buyingMode = false;
    }

    @Override
    public void onOpenImporter(List<String> payloads) {
        if (payloads == null || payloads.isEmpty() || this.minecraft == null) return;
        Screen cookieScreen = new CookiePopupScreen(this.parent, this.handler, this.crypt, new ArrayList<>(payloads));
        //$set_screen 'this.minecraft' 'cookieScreen'
        this.minecraft.gui.setScreen(cookieScreen);
    }

    @Override
    public void onLogWarn(String message, Throwable t) {
        if (t != null) LOGGER.warn(message, t);
        else LOGGER.warn(message);
    }

    @Override
    public void onLogError(String message, Throwable t) {
        LOGGER.error(message, t);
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

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        int titleY = this.editingKey ? centerY - 72 : this.buyingMode ? centerY - 88 : centerY - 84;

        pose.pushMatrix();
        pose.scale(1.5F, 1.5F);
        //? if >=26.1 {
        graphics.centeredText(this.font, this.title, (int) (this.width / 3.0F), (int) (titleY / 1.5F), 0xFF_FF_FF_FF);
        //?} else
        /*graphics.drawCenteredString(this.font, this.title, (int) (this.width / 3.0F), (int) (titleY / 1.5F), 0xFF_FF_FF_FF);*/
        pose.popMatrix();

        LocaltsMe user = this.controller.user();
        if (this.editingKey) {
            this.renderCenteredText(graphics, Component.translatable("ias.localts.enterKey"),
                    centerX, centerY - 42, 220, 1, 0xFF_AA_AA_AA);
        } else if (this.buyingMode) {
            Component balComp = user != null
                    ? Component.translatable("ias.localts.connected", user.username(), user.balance()).withStyle(ChatFormatting.GOLD)
                    : Component.empty();
            this.renderCenteredText(graphics, balComp, centerX, centerY - 70, 230, 1, 0xFF_FF_AA_00);

            LocaltsProduct prod = this.controller.selectedProduct();
            if (prod == null) {
                if (this.statusText == null || this.statusText.getString().isBlank()) {
                    Component msg = this.controller.isLoading()
                            ? Component.translatable("ias.localts.loading")
                            : Component.translatable("ias.localts.buy.noProducts");
                    this.renderCenteredText(graphics, msg, centerX, centerY - 30, 230, 1, 0xFF_AA_AA_AA);
                }
            } else {
                String stockStr = prod.stock() >= 0 ? String.valueOf(prod.stock()) : "∞";
                int qty = this.controller.purchaseQty();
                long total = (long) prod.priceInCredits() * qty;
                Component nameLine = Component.literal(prod.name()).withStyle(ChatFormatting.YELLOW);
                Component priceLine = Component.translatable("ias.localts.buy.price", prod.priceInCredits(), stockStr).withStyle(ChatFormatting.YELLOW);
                Component qtyLine = Component.translatable("ias.localts.buy.qty", qty);
                Component totalLine = Component.translatable("ias.localts.buy.total", total, user != null ? user.balance() : "---")
                        .withStyle(user != null && user.balance() >= total ? ChatFormatting.GREEN : ChatFormatting.RED);

                this.renderCenteredText(graphics, nameLine, centerX, centerY - 54, 150, 1, 0xFF_FF_AA_00);
                this.renderCenteredText(graphics, priceLine, centerX, centerY - 34, 220, 1, 0xFF_FF_AA_00);
                this.renderCenteredText(graphics, qtyLine, centerX, centerY + 8, 120, 1, 0xFF_FF_FF_FF);
                this.renderCenteredText(graphics, totalLine, centerX, centerY + 26, 220, 1, 0xFF_FF_FF_FF);
            }

            this.renderCenteredText(graphics, this.statusText, centerX, centerY - 22, 230, 2, 0xFF_FF_FF_FF);
        } else if (user != null) {
            Component userInfo = Component.translatable("ias.localts.userInfo", user.username(), user.balance(), String.format(Locale.ROOT, "%.2f", user.balance() / 100.0));
            this.renderCenteredText(graphics, userInfo, centerX, centerY - 62, 230, 1, 0xFF_55_FF_55);
            this.renderCenteredText(graphics, this.statusText, centerX, centerY - 50, 230, 2, 0xFF_FF_FF_FF);
        } else {
            this.renderCenteredText(graphics, this.statusText, centerX, centerY - 50, 230, 2, 0xFF_FF_FF_FF);
        }
    }

    //? if >=26.1 {
    private void renderCenteredText(GuiGraphicsExtractor graphics, Component text, int centerX, int y, int maxWidth, int maxLines, int color) {
    //?} else
    /*private void renderCenteredText(GuiGraphics graphics, Component text, int centerX, int y, int maxWidth, int maxLines, int color) {*/
        if (text == null || text.getString().isBlank()) return;
        List<FormattedCharSequence> lines = this.font.split(text, maxWidth);
        int count = Math.min(maxLines, lines.size());
        for (int i = 0; i < count; i++) {
            //? if >=26.1 {
            graphics.centeredText(this.font, lines.get(i), centerX, y + i * 9, color);
            //?} else
            /*graphics.drawCenteredString(this.font, lines.get(i), centerX, y + i * 9, color);*/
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
            *///?} elif >=1.21.10 {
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
        int panelHalfHeight = this.editingKey ? PANEL_HALF_KEY : this.buyingMode ? PANEL_HALF_BUY : PANEL_HALF_NORMAL;
        graphics.fill(centerX - PANEL_HALF_W, centerY - panelHalfHeight, centerX + PANEL_HALF_W, centerY + panelHalfHeight, 0xF8_20_20_30);
        graphics.fill(centerX - PANEL_HALF_W + 1, centerY - panelHalfHeight - 1, centerX + PANEL_HALF_W - 1, centerY - panelHalfHeight, 0xF8_20_20_30);
        graphics.fill(centerX - PANEL_HALF_W + 1, centerY + panelHalfHeight, centerX + PANEL_HALF_W - 1, centerY + panelHalfHeight + 1, 0xF8_20_20_30);
    }

    Screen parent() {
        return this.parent;
    }

    @Override
    public void onClose() {
        this.controller.close();
        assert this.minecraft != null;
        //$set_screen 'this.minecraft' 'this.parent'
        this.minecraft.gui.setScreen(this.parent);
    }

    private Screen currentScreen() {
        //? if >=26.2 {
        return this.minecraft.gui.screen();
        //?} else {
        /*return this.minecraft.screen;
        *///?}
    }
}
