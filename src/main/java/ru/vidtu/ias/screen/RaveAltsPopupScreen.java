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
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.vidtu.ias.IAS;
import ru.vidtu.ias.account.Account;
import ru.vidtu.ias.auth.provider.ProviderHttp;
import ru.vidtu.ias.auth.provider.ProviderStatus;
import ru.vidtu.ias.auth.ravealts.RaveAltsAccount;
import ru.vidtu.ias.auth.ravealts.RaveAltsClient;
import ru.vidtu.ias.auth.ravealts.RaveAltsController;
import ru.vidtu.ias.auth.ravealts.RaveAltsHistoryEntry;
import ru.vidtu.ias.auth.ravealts.RaveAltsKeyInfo;
import ru.vidtu.ias.auth.ravealts.RaveAltsPurchaseResult;
import ru.vidtu.ias.auth.ravealts.RaveAltsStockItem;
import ru.vidtu.ias.config.IASConfig;
import ru.vidtu.ias.crypt.Crypt;
import ru.vidtu.ias.platform.IStonecutter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * RaveAlts provider integration popup screen.
 * Thin UI shell backed by {@link RaveAltsController}.
 */
final class RaveAltsPopupScreen extends Screen implements RaveAltsController.Host {
    private static final Logger LOGGER = LoggerFactory.getLogger("IAS/RaveAltsPopupScreen");

    private static final int PANEL_HALF_W = 132;
    private static final int PANEL_HALF_KEY = 92;
    private static final int PANEL_HALF_OVERVIEW = 104;
    private static final int PANEL_HALF_BUY = 102;
    private static final int PANEL_HALF_HISTORY = 108;
    private static final int PANEL_HALF_DATA = 112;
    private static final int PANEL_HALF_DELIVERY = 104;

    private enum Mode {
        KEY, OVERVIEW, BUY, DELIVERY, HISTORY, ACCOUNT_DATA
    }

    private final Screen parent;
    private final Consumer<Account> handler;
    private final Crypt crypt;
    private final RaveAltsController controller;

    private Mode mode;
    private Mode dataReturnMode = Mode.OVERVIEW;
    private boolean initialRefreshTriggered;
    private boolean openingConfirm;
    private String draftApiKey;
    private PopupBox apiKeyBox;
    private PopupBox emailBox;
    private Component statusText = Component.empty();

    public RaveAltsPopupScreen(Screen parent, Consumer<Account> handler, Crypt crypt) {
        super(Component.translatable("ias.ravealts"));
        this.parent = parent;
        this.handler = handler;
        this.crypt = crypt;
        this.controller = new RaveAltsController(this);
        this.draftApiKey = IASConfig.raveAltsApiKey != null ? IASConfig.raveAltsApiKey : "";
        this.mode = this.controller.hasApiKey() ? Mode.OVERVIEW : Mode.KEY;
    }

    @Override
    protected void init() {
        assert this.minecraft != null;
        this.openingConfirm = false;

        if (this.parent != null) {
            //? if >=1.21.11 {
            this.parent.init(this.width, this.height);
            //?} else
            /*this.parent.init(this.minecraft, this.width, this.height);*/
        }

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        this.clearWidgets();

        switch (this.mode) {
            case KEY -> initKeyMode(centerX, centerY);
            case OVERVIEW -> initOverviewMode(centerX, centerY);
            case BUY -> initBuyMode(centerX, centerY);
            case DELIVERY -> initDeliveryMode(centerX, centerY);
            case HISTORY -> initHistoryMode(centerX, centerY);
            case ACCOUNT_DATA -> initAccountDataMode(centerX, centerY);
        }
    }

    private void initKeyMode(int centerX, int centerY) {
        this.emailBox = null;
        this.apiKeyBox = new PopupBox(this.font, centerX - 104, centerY - 30, 208, 20, this.apiKeyBox,
                Component.translatable("ias.ravealts.key"), this::saveApiKey, false);
        this.apiKeyBox.setHint(Component.translatable("ias.ravealts.key.hint").withStyle(ChatFormatting.DARK_GRAY));
        this.apiKeyBox.setMaxLength(256);
        this.apiKeyBox.setValue(this.draftApiKey);
        this.apiKeyBox.setResponder(v -> this.draftApiKey = v);
        this.addRenderableWidget(this.apiKeyBox);

        PopupButton saveKeyBtn = new PopupButton(centerX - 104, centerY - 2, 102, 20,
                Component.translatable("ias.ravealts.connect"), btn -> this.saveApiKey(), Supplier::get);
        saveKeyBtn.color(0.5F, 1.0F, 0.5F, true);
        this.addRenderableWidget(saveKeyBtn);

        PopupButton getKeyBtn = new PopupButton(centerX + 2, centerY - 2, 102, 20,
                Component.translatable("ias.ravealts.getKey"), btn -> IStonecutter.openUrl(RaveAltsClient.SETTINGS_URL), Supplier::get);
        getKeyBtn.setTooltip(Tooltip.create(Component.translatable("ias.ravealts.getKey.tip")));
        getKeyBtn.setTooltipDelay(Duration.ofMillis(250L));
        getKeyBtn.color(0.5F, 0.75F, 1.0F, true);
        this.addRenderableWidget(getKeyBtn);

        PopupButton stockBtn = new PopupButton(centerX - 104, centerY + 24, 208, 20,
                Component.translatable("ias.ravealts.browseStock"), btn -> {
            this.mode = Mode.BUY;
            this.controller.resetQty();
            this.reInit();
            this.controller.fetchStockAndBalance(false);
        }, Supplier::get);
        stockBtn.setTooltip(Tooltip.create(Component.translatable("ias.ravealts.browseStock.tip")));
        stockBtn.setTooltipDelay(Duration.ofMillis(250L));
        stockBtn.color(0.65F, 0.65F, 1.0F, true);
        this.addRenderableWidget(stockBtn);

        this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 52, 100, 20,
                CommonComponents.GUI_CANCEL, btn -> {
            if (this.controller.hasApiKey()) {
                this.mode = Mode.OVERVIEW;
                this.reInit();
            } else {
                this.onClose();
            }
        }, Supplier::get));
    }

    private void initOverviewMode(int centerX, int centerY) {
        this.apiKeyBox = null;
        this.emailBox = null;
        int btnW = 190;
        boolean busy = this.controller.isLoading() || this.controller.isPurchasing();

        PopupButton buyBtn = new PopupButton(centerX - btnW / 2, centerY - 36, btnW, 20,
                Component.translatable("ias.ravealts.buy"), btn -> {
            this.mode = Mode.BUY;
            this.controller.resetQty();
            this.reInit();
            this.controller.fetchStockAndBalance(false);
        }, Supplier::get);
        buyBtn.color(0.5F, 1.0F, 0.5F, true);
        buyBtn.active = !busy;
        this.addRenderableWidget(buyBtn);

        PopupButton historyBtn = new PopupButton(centerX - btnW / 2, centerY - 12, btnW, 20,
                Component.translatable("ias.ravealts.historyBtn", this.controller.history().size()), btn -> {
            this.mode = Mode.HISTORY;
            this.controller.clampHistorySelection();
            this.reInit();
            if (this.controller.history().isEmpty() && !this.controller.isLoading()) {
                this.controller.fetchHistory(false);
            }
        }, Supplier::get);
        historyBtn.color(0.65F, 0.65F, 1.0F, true);
        historyBtn.active = !busy;
        this.addRenderableWidget(historyBtn);

        int importableCount = this.controller.collectAllImportablePayloads().size();
        PopupButton importBtn = new PopupButton(centerX - btnW / 2, centerY + 12, 93, 20,
                Component.translatable("ias.ravealts.importShort", importableCount),
                btn -> this.controller.importAllAvailable(), Supplier::get);
        importBtn.setTooltip(Tooltip.create(Component.translatable("ias.ravealts.importAccounts.tip")));
        importBtn.setTooltipDelay(Duration.ofMillis(250L));
        importBtn.active = importableCount > 0 && !busy;
        importBtn.color(0.5F, 0.75F, 1.0F, true);
        this.addRenderableWidget(importBtn);

        PopupButton dataBtn = new PopupButton(centerX + 2, centerY + 12, 93, 20,
                Component.translatable("ias.ravealts.accountDataBtn"),
                btn -> this.openAccountDataView(Mode.OVERVIEW, this.controller.collectAllEmails()), Supplier::get);
        dataBtn.setTooltip(Tooltip.create(Component.translatable("ias.ravealts.accountData.tip")));
        dataBtn.setTooltipDelay(Duration.ofMillis(250L));
        dataBtn.active = !busy;
        dataBtn.color(0.9F, 0.7F, 1.0F, true);
        this.addRenderableWidget(dataBtn);

        PopupButton refreshBtn = new PopupButton(centerX - 104, centerY + 38, 66, 20,
                Component.translatable("ias.ravealts.refresh"), btn -> this.controller.refreshAll(), Supplier::get);
        refreshBtn.active = !busy;
        this.addRenderableWidget(refreshBtn);

        PopupButton storeBtn = new PopupButton(centerX - 33, centerY + 38, 66, 20,
                Component.translatable("ias.ravealts.store"), btn -> IStonecutter.openUrl(RaveAltsClient.STORE_URL), Supplier::get);
        storeBtn.color(0.5F, 0.75F, 1.0F, true);
        this.addRenderableWidget(storeBtn);

        this.addRenderableWidget(new PopupButton(centerX + 38, centerY + 38, 66, 20,
                Component.translatable("ias.ravealts.keyBtn"), btn -> {
            this.draftApiKey = IASConfig.raveAltsApiKey != null ? IASConfig.raveAltsApiKey : "";
            this.mode = Mode.KEY;
            this.reInit();
        }, Supplier::get));

        this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 68, 100, 20,
                CommonComponents.GUI_BACK, btn -> this.onClose(), Supplier::get));

        if (!this.initialRefreshTriggered && this.controller.keyInfo() == null && !this.controller.isLoading()) {
            this.initialRefreshTriggered = true;
            this.controller.refreshAll();
        }
    }

    private void initBuyMode(int centerX, int centerY) {
        this.apiKeyBox = null;
        this.emailBox = null;
        boolean purchasing = this.controller.isPurchasing();
        boolean busy = this.controller.isLoading() || purchasing;

        int typeY = centerY - 56;
        PopupButton prevBtn = new PopupButton(centerX - 108, typeY, 20, 20, Component.literal("<"), btn -> {
            if (this.controller.prevType()) this.reInit();
        }, Supplier::get);
        prevBtn.active = this.controller.stockItems().size() > 1 && !purchasing;
        this.addRenderableWidget(prevBtn);

        PopupButton nextBtn = new PopupButton(centerX + 88, typeY, 20, 20, Component.literal(">"), btn -> {
            if (this.controller.nextType()) this.reInit();
        }, Supplier::get);
        nextBtn.active = this.controller.stockItems().size() > 1 && !purchasing;
        this.addRenderableWidget(nextBtn);

        int qtyY = centerY + 4;
        PopupButton decBtn = new PopupButton(centerX - 68, qtyY, 20, 20, Component.literal("-"), btn -> {
            if (this.controller.decrementQty()) this.reInit();
        }, Supplier::get);
        decBtn.active = this.controller.purchaseQty() > 1 && !purchasing;
        this.addRenderableWidget(decBtn);

        PopupButton incBtn = new PopupButton(centerX + 48, qtyY, 20, 20, Component.literal("+"), btn -> {
            if (this.controller.incrementQty()) this.reInit();
        }, Supplier::get);
        incBtn.active = this.controller.purchaseQty() < this.controller.maxPurchasableQty() && !purchasing;
        this.addRenderableWidget(incBtn);

        if (this.controller.hasPendingValidation()) {
            PopupButton pollBtn = new PopupButton(centerX - 88, centerY + 40, 176, 20,
                    Component.translatable("ias.ravealts.buy.checkStatus"), btn -> this.controller.pollValidatingOrderOnce(), Supplier::get);
            pollBtn.active = !busy;
            pollBtn.color(1.0F, 0.8F, 0.35F, true);
            this.addRenderableWidget(pollBtn);
        } else {
            PopupButton confirmBuyBtn = new PopupButton(centerX - 88, centerY + 40, 176, 20,
                    Component.translatable("ias.ravealts.buy.confirm"), btn -> this.openPurchaseConfirmation(), Supplier::get);
            confirmBuyBtn.active = this.controller.canPurchaseSelected() && !busy;
            confirmBuyBtn.color(0.5F, 1.0F, 0.5F, true);
            if (!this.controller.hasApiKey()) {
                confirmBuyBtn.setTooltip(Tooltip.create(Component.translatable("ias.ravealts.buy.needKey")));
                confirmBuyBtn.setTooltipDelay(Duration.ofMillis(250L));
            }
            this.addRenderableWidget(confirmBuyBtn);
        }

        PopupButton refreshStockBtn = new PopupButton(centerX - 88, centerY + 68, 84, 20,
                Component.translatable("ias.ravealts.refresh"), btn -> this.controller.fetchStockAndBalance(false), Supplier::get);
        refreshStockBtn.active = !busy;
        this.addRenderableWidget(refreshStockBtn);

        this.addRenderableWidget(new PopupButton(centerX + 4, centerY + 68, 84, 20,
                CommonComponents.GUI_BACK, btn -> {
            this.controller.stopPolling();
            this.mode = this.controller.hasApiKey() ? Mode.OVERVIEW : Mode.KEY;
            this.reInit();
        }, Supplier::get));
    }

    private void initDeliveryMode(int centerX, int centerY) {
        this.apiKeyBox = null;
        this.emailBox = null;

        RaveAltsPurchaseResult last = this.controller.lastPurchase();
        List<RaveAltsAccount> accounts = last != null ? last.accounts() : List.of();
        List<String> importable = RaveAltsClient.extractImportablePayloads(accounts);
        List<String> credentials = RaveAltsClient.extractCredentialLines(accounts);
        List<String> emails = RaveAltsClient.extractEmails(accounts);

        PopupButton importBtn = new PopupButton(centerX - 104, centerY + 14, 102, 20,
                Component.translatable("ias.ravealts.importShort", importable.size()), btn -> this.controller.importPayloads(importable), Supplier::get);
        importBtn.active = !importable.isEmpty();
        importBtn.color(0.5F, 1.0F, 0.5F, true);
        this.addRenderableWidget(importBtn);

        PopupButton copyBtn = new PopupButton(centerX + 2, centerY + 14, 102, 20,
                Component.translatable("ias.ravealts.copyAccounts"), btn -> {
            if (!credentials.isEmpty()) {
                copyToClipboard(ProviderHttp.joinLines(credentials));
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.copied", credentials.size()));
            }
        }, Supplier::get);
        copyBtn.active = !credentials.isEmpty();
        copyBtn.color(0.5F, 0.75F, 1.0F, true);
        this.addRenderableWidget(copyBtn);

        PopupButton dataBtn = new PopupButton(centerX - 104, centerY + 40, 208, 20,
                Component.translatable("ias.ravealts.accountDataBtn"),
                btn -> this.openAccountDataView(Mode.DELIVERY, emails), Supplier::get);
        dataBtn.active = !emails.isEmpty();
        dataBtn.color(0.9F, 0.7F, 1.0F, true);
        this.addRenderableWidget(dataBtn);

        this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 68, 100, 20,
                CommonComponents.GUI_BACK, btn -> {
            this.mode = Mode.OVERVIEW;
            this.reInit();
        }, Supplier::get));
    }

    private void initHistoryMode(int centerX, int centerY) {
        this.apiKeyBox = null;
        this.emailBox = null;
        boolean loading = this.controller.isLoading();

        int navY = centerY - 58;
        PopupButton prevBtn = new PopupButton(centerX - 110, navY, 20, 20, Component.literal("<"), btn -> {
            if (this.controller.prevHistory()) this.reInit();
        }, Supplier::get);
        prevBtn.active = this.controller.history().size() > 1;
        this.addRenderableWidget(prevBtn);

        PopupButton nextBtn = new PopupButton(centerX + 90, navY, 20, 20, Component.literal(">"), btn -> {
            if (this.controller.nextHistory()) this.reInit();
        }, Supplier::get);
        nextBtn.active = this.controller.history().size() > 1;
        this.addRenderableWidget(nextBtn);

        RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
        List<String> importable = selected != null ? selected.importablePayloads() : List.of();
        List<String> creds = selected != null ? selected.credentialLines() : List.of();
        List<String> emails = selected != null ? selected.emails() : List.of();

        PopupButton importOrderBtn = new PopupButton(centerX - 108, centerY + 18, 106, 20,
                Component.translatable("ias.ravealts.history.importOrder", importable.size()),
                btn -> this.controller.importPayloads(importable), Supplier::get);
        importOrderBtn.active = !importable.isEmpty() && !loading;
        importOrderBtn.color(0.5F, 1.0F, 0.5F, true);
        this.addRenderableWidget(importOrderBtn);

        PopupButton copyOrderBtn = new PopupButton(centerX + 2, centerY + 18, 106, 20,
                Component.translatable("ias.ravealts.copyAccounts"), btn -> {
            if (!creds.isEmpty()) {
                copyToClipboard(ProviderHttp.joinLines(creds));
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.copied", creds.size()));
            }
        }, Supplier::get);
        copyOrderBtn.active = !creds.isEmpty() && !loading;
        copyOrderBtn.color(0.5F, 0.75F, 1.0F, true);
        this.addRenderableWidget(copyOrderBtn);

        PopupButton dataBtn = new PopupButton(centerX - 108, centerY + 44, 106, 20,
                Component.translatable("ias.ravealts.accountDataBtn"),
                btn -> this.openAccountDataView(Mode.HISTORY, emails), Supplier::get);
        dataBtn.active = !emails.isEmpty() && !loading;
        dataBtn.color(0.9F, 0.7F, 1.0F, true);
        this.addRenderableWidget(dataBtn);

        PopupButton refreshBtn = new PopupButton(centerX + 2, centerY + 44, 106, 20,
                Component.translatable("ias.ravealts.refresh"), btn -> this.controller.fetchHistory(false), Supplier::get);
        refreshBtn.active = !loading;
        this.addRenderableWidget(refreshBtn);

        this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 72, 100, 20,
                CommonComponents.GUI_BACK, btn -> {
            this.mode = Mode.OVERVIEW;
            this.reInit();
        }, Supplier::get));
    }

    private void initAccountDataMode(int centerX, int centerY) {
        this.apiKeyBox = null;

        boolean hasMultiEmails = this.controller.contextEmails().size() > 1;
        int boxX = hasMultiEmails ? centerX - 90 : centerX - 112;
        int boxW = hasMultiEmails ? 116 : 160;

        if (hasMultiEmails) {
            this.addRenderableWidget(new PopupButton(centerX - 112, centerY - 62, 20, 20, Component.literal("<"), btn -> {
                if (this.controller.prevEmail()) this.reInit();
            }, Supplier::get));
            this.addRenderableWidget(new PopupButton(centerX + 28, centerY - 62, 20, 20, Component.literal(">"), btn -> {
                if (this.controller.nextEmail()) this.reInit();
            }, Supplier::get));
        }

        this.emailBox = new PopupBox(this.font, boxX, centerY - 62, boxW, 20, this.emailBox,
                Component.translatable("ias.ravealts.data.email"),
                () -> this.controller.lookupAccountData(this.emailBox != null ? this.emailBox.getValue() : null), false);
        this.emailBox.setHint(Component.translatable("ias.ravealts.data.emailHint").withStyle(ChatFormatting.DARK_GRAY));
        this.emailBox.setMaxLength(160);
        this.emailBox.setValue(this.controller.savedEmailInput());
        this.emailBox.setResponder(this.controller::setSavedEmailInput);
        this.addRenderableWidget(this.emailBox);

        PopupButton fetchBtn = new PopupButton(centerX + 50, centerY - 62, 62, 20,
                Component.translatable("ias.ravealts.data.fetch"),
                btn -> this.controller.lookupAccountData(this.emailBox != null ? this.emailBox.getValue() : null), Supplier::get);
        fetchBtn.active = !this.controller.isLoading();
        fetchBtn.color(0.5F, 1.0F, 0.5F, true);
        this.addRenderableWidget(fetchBtn);

        int totalPages = this.controller.totalDataPages();
        if (totalPages > 1) {
            PopupButton prevPage = new PopupButton(centerX - 108, centerY + 46, 24, 20, Component.literal("<"), btn -> {
                if (this.controller.prevDataPage()) this.reInit();
            }, Supplier::get);
            prevPage.active = this.controller.dataPage() > 0;
            this.addRenderableWidget(prevPage);

            PopupButton nextPage = new PopupButton(centerX + 84, centerY + 46, 24, 20, Component.literal(">"), btn -> {
                if (this.controller.nextDataPage()) this.reInit();
            }, Supplier::get);
            nextPage.active = this.controller.dataPage() + 1 < totalPages;
            this.addRenderableWidget(nextPage);
        }

        PopupButton copyJsonBtn = new PopupButton(centerX - 78, centerY + 46, 156, 20,
                Component.translatable("ias.ravealts.data.copyJson"), btn -> {
            if (this.controller.accountData() != null) {
                copyToClipboard(this.controller.accountData().rawJson());
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.data.copied"));
            }
        }, Supplier::get);
        copyJsonBtn.active = this.controller.accountData() != null;
        copyJsonBtn.color(0.5F, 0.75F, 1.0F, true);
        this.addRenderableWidget(copyJsonBtn);

        this.addRenderableWidget(new PopupButton(centerX - 50, centerY + 74, 100, 20,
                CommonComponents.GUI_BACK, btn -> {
            this.mode = this.dataReturnMode;
            this.reInit();
        }, Supplier::get));
    }

    private void openAccountDataView(Mode returnMode, List<String> emails) {
        this.dataReturnMode = returnMode;
        this.controller.prepareAccountData(emails);
        this.mode = Mode.ACCOUNT_DATA;
        this.reInit();
        if (!this.controller.savedEmailInput().isBlank()) {
            this.controller.lookupAccountData(this.controller.savedEmailInput());
        }
    }

    private void saveApiKey() {
        if (this.apiKeyBox == null) return;
        String key = this.apiKeyBox.getValue().strip();
        if (key.isBlank()) {
            this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.ERROR, "ias.error.ravealts.missingKey"));
            return;
        }
        IASConfig.raveAltsApiKey = key;
        try {
            IAS.saveConfig();
        } catch (Throwable t) {
            LOGGER.error("IAS: Unable to save config.", t);
        }
        this.mode = Mode.OVERVIEW;
        this.initialRefreshTriggered = true;
        this.controller.resetForNewApiKey();
        this.reInit();
        this.controller.refreshAll();
    }

    private void openPurchaseConfirmation() {
        if (this.controller.isLoading() || this.controller.isPurchasing() || !this.controller.canPurchaseSelected()) return;
        assert this.minecraft != null;

        RaveAltsStockItem item = this.controller.selectedStockItem();
        if (item == null) return;
        RaveAltsKeyInfo info = this.controller.keyInfo();
        String creditsStr = info != null ? info.formattedCredits() : "---";

        ConfirmPopupScreen confirm = new ConfirmPopupScreen(this,
                Component.translatable("ias.ravealts.buy.confirm.title"),
                Component.translatable("ias.ravealts.buy.confirm.prompt",
                        this.controller.purchaseQty(), item.displayName(), item.type(), creditsStr),
                Component.translatable("ias.ravealts.buy.confirm.button"),
                () -> {
                    //$set_screen 'this.minecraft' 'this'
                    this.minecraft.gui.setScreen(this);
                    this.controller.executePurchase();
                });
        this.openingConfirm = true;
        //$set_screen 'this.minecraft' 'confirm'
        this.minecraft.gui.setScreen(confirm);
    }

    private void reInit() {
        //? if >=1.21.11 {
        this.init(this.width, this.height);
        //?} else
        /*this.init(this.minecraft, this.width, this.height);*/
    }

    private void copyToClipboard(String text) {
        if (this.minecraft != null && text != null) {
            this.minecraft.keyboardHandler.setClipboard(text);
        }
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
        return IASConfig.raveAltsApiKey;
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
    public void onOpenDelivery() {
        this.mode = Mode.DELIVERY;
        this.reInit();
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
        int titleY = centerY - panelHalfHeight() + 10;

        pose.pushMatrix();
        pose.scale(1.5F, 1.5F);
        //? if >=26.1 {
        graphics.centeredText(this.font, this.title, (int) (this.width / 3.0F), (int) (titleY / 1.5F), 0xFF_FF_FF_FF);
        //?} else
        /*graphics.drawCenteredString(this.font, this.title, (int) (this.width / 3.0F), (int) (titleY / 1.5F), 0xFF_FF_FF_FF);*/
        pose.popMatrix();

        switch (this.mode) {
            case KEY -> {
                this.renderCenteredText(graphics, Component.translatable("ias.ravealts.enterKey"),
                        centerX, centerY - 52, 236, 2, 0xFF_AA_AA_AA);
                this.renderCenteredText(graphics, this.statusText, centerX, centerY + 76, 240, 1, 0xFF_FF_FF_FF);
            }
            case OVERVIEW -> {
                RaveAltsKeyInfo info = this.controller.keyInfo();
                if (info != null) {
                    this.renderCenteredText(graphics, Component.translatable("ias.ravealts.credits", info.formattedCredits()),
                            centerX, centerY - 72, 240, 1, 0xFF_55_FF_55);
                }
                this.renderCenteredText(graphics, this.statusText, centerX, centerY - 58, 240, 2, 0xFF_FF_FF_FF);
            }
            case BUY -> renderBuyOverlay(graphics, centerX, centerY);
            case DELIVERY -> renderDeliveryOverlay(graphics, centerX, centerY);
            case HISTORY -> renderHistoryOverlay(graphics, centerX, centerY);
            case ACCOUNT_DATA -> renderAccountDataOverlay(graphics, centerX, centerY);
        }
    }

    //? if >=26.1 {
    private void renderBuyOverlay(GuiGraphicsExtractor graphics, int centerX, int centerY) {
    //?} else
    /*private void renderBuyOverlay(GuiGraphics graphics, int centerX, int centerY) {*/
        RaveAltsKeyInfo info = this.controller.keyInfo();
        Component header = info != null
                ? Component.translatable("ias.ravealts.credits", info.formattedCredits()).withStyle(ChatFormatting.GOLD)
                : Component.translatable("ias.ravealts.browseOnly").withStyle(ChatFormatting.GRAY);
        this.renderCenteredText(graphics, header, centerX, centerY - 74, 240, 1, 0xFF_FF_AA_00);

        RaveAltsStockItem item = this.controller.selectedStockItem();
        if (item == null) {
            if (this.statusText == null || this.statusText.getString().isBlank()) {
                Component msg = this.controller.isLoading()
                        ? Component.translatable("ias.ravealts.loadingStock")
                        : Component.translatable("ias.ravealts.buy.noStock");
                this.renderCenteredText(graphics, msg, centerX, centerY - 30, 240, 1, 0xFF_AA_AA_AA);
            }
        } else {
            Component nameLine = Component.literal(item.displayName() + " (" + (this.controller.selectedTypeIndex() + 1)
                    + "/" + this.controller.stockItems().size() + ")").withStyle(ChatFormatting.YELLOW);
            Component slugAndStock = Component.translatable("ias.ravealts.buy.stockLine", item.type(), item.count())
                    .withStyle(item.count() > 0 ? ChatFormatting.GREEN : ChatFormatting.RED);
            Component qtyLine = Component.translatable("ias.ravealts.buy.qty",
                    this.controller.purchaseQty(), RaveAltsClient.MAX_PURCHASE_AMOUNT);

            this.renderCenteredText(graphics, nameLine, centerX, centerY - 52, 168, 1, 0xFF_FF_AA_00);
            this.renderCenteredText(graphics, slugAndStock, centerX, centerY - 32, 240, 1, 0xFF_FF_FF_FF);
            this.renderCenteredText(graphics, qtyLine, centerX, centerY + 10, 92, 1, 0xFF_FF_FF_FF);
        }

        this.renderCenteredText(graphics, this.statusText, centerX, centerY - 18, 240, 2, 0xFF_FF_FF_FF);
        if (this.controller.isPollingValidation()) {
            this.renderCenteredText(graphics, Component.translatable("ias.ravealts.buy.pollingNote").withStyle(ChatFormatting.GRAY),
                    centerX, centerY + 26, 240, 1, 0xFF_AA_AA_AA);
        }
    }

    //? if >=26.1 {
    private void renderDeliveryOverlay(GuiGraphicsExtractor graphics, int centerX, int centerY) {
    //?} else
    /*private void renderDeliveryOverlay(GuiGraphics graphics, int centerX, int centerY) {*/
        RaveAltsPurchaseResult last = this.controller.lastPurchase();
        if (last == null) return;
        Component orderLine = Component.translatable("ias.ravealts.delivery.header",
                RaveAltsClient.formatAccountType(last.accountType()), last.accounts().size()).withStyle(ChatFormatting.YELLOW);
        this.renderCenteredText(graphics, orderLine, centerX, centerY - 76, 240, 1, 0xFF_FF_AA_00);

        Component costLine = last.refunded() > 0.0
                ? Component.translatable("ias.ravealts.delivery.costRefunded",
                        RaveAltsClient.formatCredits(last.creditsRemoved()),
                        RaveAltsClient.formatCredits(last.refunded())).withStyle(ChatFormatting.GOLD)
                : Component.translatable("ias.ravealts.delivery.cost",
                        RaveAltsClient.formatCredits(last.creditsRemoved())).withStyle(ChatFormatting.GRAY);
        this.renderCenteredText(graphics, costLine, centerX, centerY - 63, 240, 1, 0xFF_AA_AA_AA);

        int y = centerY - 49;
        List<RaveAltsAccount> accounts = last.accounts();
        int shown = Math.min(3, accounts.size());
        for (int i = 0; i < shown; i++) {
            RaveAltsAccount acc = accounts.get(i);
            String label = (i + 1) + ". " + acc.safeLabel() + " [" + acc.format().name().toLowerCase(Locale.ROOT) + "]";
            this.renderCenteredText(graphics, Component.literal(label), centerX, y, 240, 1, 0xFF_DD_DD_DD);
            y += 9;
        }
        if (accounts.size() > shown) {
            this.renderCenteredText(graphics, Component.translatable("ias.ravealts.delivery.more", accounts.size() - shown)
                    .withStyle(ChatFormatting.GRAY), centerX, y, 240, 1, 0xFF_AA_AA_AA);
        }
        this.renderCenteredText(graphics, this.statusText, centerX, centerY - 2, 240, 1, 0xFF_FF_FF_FF);
    }

    //? if >=26.1 {
    private void renderHistoryOverlay(GuiGraphicsExtractor graphics, int centerX, int centerY) {
    //?} else
    /*private void renderHistoryOverlay(GuiGraphics graphics, int centerX, int centerY) {*/
        RaveAltsHistoryEntry entry = this.controller.currentHistoryEntry();
        if (entry == null) {
            Component msg = this.controller.isLoading()
                    ? Component.translatable("ias.ravealts.history.loading")
                    : Component.translatable("ias.ravealts.history.empty");
            this.renderCenteredText(graphics, msg, centerX, centerY - 30, 240, 2, 0xFF_AA_AA_AA);
            this.renderCenteredText(graphics, this.statusText, centerX, centerY - 4, 240, 2, 0xFF_FF_FF_FF);
            return;
        }

        Component idxHeader = Component.translatable("ias.ravealts.history.index",
                this.controller.selectedHistoryIndex() + 1, this.controller.history().size(),
                RaveAltsClient.formatAccountType(entry.accountType())).withStyle(ChatFormatting.YELLOW);
        this.renderCenteredText(graphics, idxHeader, centerX, centerY - 54, 172, 1, 0xFF_FF_AA_00);

        ChatFormatting statusFmt = entry.isRefunded() ? ChatFormatting.GOLD
                : entry.isValidating() ? ChatFormatting.YELLOW : ChatFormatting.GREEN;
        String orderLabel = entry.orderId().isEmpty() ? "-" : entry.orderId();
        Component line1 = Component.translatable("ias.ravealts.history.orderLine", orderLabel, entry.status()).withStyle(statusFmt);
        Component line2 = entry.refunded() > 0.0
                ? Component.translatable("ias.ravealts.history.statsRefunded",
                        entry.accounts().size(),
                        RaveAltsClient.formatCredits(entry.creditsRemoved()),
                        RaveAltsClient.formatCredits(entry.refunded()))
                : Component.translatable("ias.ravealts.history.stats",
                        entry.accounts().size(),
                        RaveAltsClient.formatCredits(entry.creditsRemoved()));
        Component line3 = Component.translatable("ias.ravealts.history.formats",
                entry.importablePayloads().size(), entry.emails().size()).withStyle(ChatFormatting.GRAY);

        this.renderCenteredText(graphics, line1, centerX, centerY - 32, 240, 1, 0xFF_FF_FF_FF);
        this.renderCenteredText(graphics, line2, centerX, centerY - 20, 240, 1, 0xFF_DD_DD_DD);
        this.renderCenteredText(graphics, line3, centerX, centerY - 8, 240, 1, 0xFF_AA_AA_AA);
        this.renderCenteredText(graphics, this.statusText, centerX, centerY + 4, 240, 1, 0xFF_FF_FF_FF);
    }

    //? if >=26.1 {
    private void renderAccountDataOverlay(GuiGraphicsExtractor graphics, int centerX, int centerY) {
    //?} else
    /*private void renderAccountDataOverlay(GuiGraphics graphics, int centerX, int centerY) {*/
        this.renderCenteredText(graphics, Component.translatable("ias.ravealts.data.cacheNote").withStyle(ChatFormatting.GRAY),
                centerX, centerY - 78, 244, 1, 0xFF_AA_AA_AA);

        int y = centerY - 34;
        List<String> lines = this.controller.accountDataLines();
        if (!lines.isEmpty()) {
            int start = this.controller.dataPage() * RaveAltsController.DATA_LINES_PER_PAGE;
            int end = Math.min(lines.size(), start + RaveAltsController.DATA_LINES_PER_PAGE);
            for (int i = start; i < end; i++) {
                this.renderCenteredText(graphics, Component.literal(lines.get(i)), centerX, y, 244, 1, 0xFF_E0_E8_FF);
                y += 10;
            }
            if (this.controller.totalDataPages() > 1) {
                this.renderCenteredText(graphics,
                        Component.literal((this.controller.dataPage() + 1) + "/" + this.controller.totalDataPages()).withStyle(ChatFormatting.GRAY),
                        centerX, centerY + 20, 80, 1, 0xFF_AA_AA_AA);
            }
            this.renderCenteredText(graphics, this.statusText, centerX, centerY + 32, 240, 1, 0xFF_FF_FF_FF);
        } else {
            this.renderCenteredText(graphics, this.statusText, centerX, y + 6, 240, 3, 0xFF_FF_FF_FF);
        }
    }

    private int panelHalfHeight() {
        return switch (this.mode) {
            case KEY -> PANEL_HALF_KEY;
            case OVERVIEW -> PANEL_HALF_OVERVIEW;
            case BUY -> PANEL_HALF_BUY;
            case DELIVERY -> PANEL_HALF_DELIVERY;
            case HISTORY -> PANEL_HALF_HISTORY;
            case ACCOUNT_DATA -> PANEL_HALF_DATA;
        };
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
        int panelHalfHeight = panelHalfHeight();
        graphics.fill(centerX - PANEL_HALF_W, centerY - panelHalfHeight, centerX + PANEL_HALF_W, centerY + panelHalfHeight, 0xF8_20_20_30);
        graphics.fill(centerX - PANEL_HALF_W + 1, centerY - panelHalfHeight - 1, centerX + PANEL_HALF_W - 1, centerY - panelHalfHeight, 0xF8_20_20_30);
        graphics.fill(centerX - PANEL_HALF_W + 1, centerY + panelHalfHeight, centerX + PANEL_HALF_W - 1, centerY + panelHalfHeight + 1, 0xF8_20_20_30);
    }

    Screen parent() {
        return this.parent;
    }

    @Override
    public void removed() {
        if (this.openingConfirm) {
            this.openingConfirm = false;
        } else {
            this.controller.stopPolling();
        }
        super.removed();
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
