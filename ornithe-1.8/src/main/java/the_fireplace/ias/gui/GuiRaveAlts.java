package the_fireplace.ias.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.locale.I18n;
import net.minecraft.text.Formatting;
import org.lwjgl.input.Keyboard;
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
import the_fireplace.ias.tools.BrowserTools;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * In-game RaveAlts provider screen for Minecraft 1.8.9 (Ornithe / OneClient).
 * Thin UI shell backed by {@link RaveAltsController}.
 */
public class GuiRaveAlts extends Screen implements RaveAltsController.Host {
    private static final int MODE_KEY = 0;
    private static final int MODE_OVERVIEW = 1;
    private static final int MODE_BUY = 2;
    private static final int MODE_DELIVERY = 3;
    private static final int MODE_HISTORY = 4;
    private static final int MODE_ACCOUNT_DATA = 5;

    private final Screen parent;
    private final RaveAltsController controller;
    private int mode;
    private int dataReturnMode = MODE_OVERVIEW;
    private boolean confirmingPurchase;
    private boolean initialRefreshTriggered;

    private TextFieldWidget apiKeyField;
    private TextFieldWidget emailField;
    private String draftApiKey;
    private String statusText = "";
    private int statusColor = 0xFFFFFF;

    public GuiRaveAlts(Screen parent) {
        this.parent = parent;
        this.controller = new RaveAltsController(this);
        this.draftApiKey = IASConfig.raveAltsApiKey != null ? IASConfig.raveAltsApiKey : "";
        this.mode = this.controller.hasApiKey() ? MODE_OVERVIEW : MODE_KEY;
    }

    @Override
    public void init() {
        Keyboard.enableRepeatEvents(true);
        this.buttons.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        boolean loading = this.controller.isLoading();
        boolean purchasing = this.controller.isPurchasing();
        boolean busy = loading || purchasing;

        if (this.mode == MODE_KEY) {
            this.emailField = null;
            this.apiKeyField = new TextFieldWidget(0, this.textRenderer, centerX - 104, centerY - 28, 208, 20);
            this.apiKeyField.setMaxLength(256);
            this.apiKeyField.setFocused(true);
            this.apiKeyField.setText(this.draftApiKey);

            this.buttons.add(new ButtonWidget(1, centerX - 104, centerY - 2, 102, 20, I18n.translate("ias.ravealts.connect")));
            this.buttons.add(new ButtonWidget(2, centerX + 2, centerY - 2, 102, 20, I18n.translate("ias.ravealts.getKey")));
            this.buttons.add(new ButtonWidget(4, centerX - 104, centerY + 24, 208, 20, I18n.translate("ias.ravealts.browseStock")));
            this.buttons.add(new ButtonWidget(3, centerX - 50, centerY + 50, 100, 20, I18n.translate("gui.cancel")));
        } else if (this.mode == MODE_OVERVIEW) {
            this.apiKeyField = null;
            this.emailField = null;
            int btnW = 190;

            ButtonWidget buyBtn = new ButtonWidget(10, centerX - btnW / 2, centerY - 34, btnW, 20, I18n.translate("ias.ravealts.buy"));
            buyBtn.active = !busy;
            this.buttons.add(buyBtn);

            ButtonWidget historyBtn = new ButtonWidget(16, centerX - btnW / 2, centerY - 10, btnW, 20,
                    I18n.translate("ias.ravealts.historyBtn", this.controller.history().size()));
            historyBtn.active = !busy;
            this.buttons.add(historyBtn);

            int importableCount = this.controller.collectAllImportablePayloads().size();
            ButtonWidget importBtn = new ButtonWidget(11, centerX - btnW / 2, centerY + 14, 93, 20,
                    I18n.translate("ias.ravealts.importShort", importableCount));
            importBtn.active = importableCount > 0 && !busy;
            this.buttons.add(importBtn);

            ButtonWidget dataBtn = new ButtonWidget(17, centerX + 2, centerY + 14, 93, 20, I18n.translate("ias.ravealts.accountDataBtn"));
            dataBtn.active = !busy;
            this.buttons.add(dataBtn);

            int rowY = centerY + 40;
            ButtonWidget refreshBtn = new ButtonWidget(12, centerX - 104, rowY, 66, 20, I18n.translate("ias.ravealts.refresh"));
            refreshBtn.active = !busy;
            this.buttons.add(refreshBtn);
            this.buttons.add(new ButtonWidget(13, centerX - 33, rowY, 66, 20, I18n.translate("ias.ravealts.store")));
            this.buttons.add(new ButtonWidget(14, centerX + 38, rowY, 66, 20, I18n.translate("ias.ravealts.keyBtn")));
            this.buttons.add(new ButtonWidget(15, centerX - 50, centerY + 66, 100, 20, I18n.translate("gui.back")));

            if (!this.initialRefreshTriggered && this.controller.keyInfo() == null && !loading) {
                this.initialRefreshTriggered = true;
                this.controller.refreshAll();
            }
        } else if (this.mode == MODE_BUY) {
            this.apiKeyField = null;
            this.emailField = null;
            if (this.confirmingPurchase) {
                ButtonWidget confirmBtn = new ButtonWidget(26, centerX - 84, centerY + 34, 168, 20,
                        I18n.translate("ias.ravealts.buy.confirm.button"));
                confirmBtn.active = this.controller.canPurchaseSelected() && !busy;
                this.buttons.add(confirmBtn);
                this.buttons.add(new ButtonWidget(27, centerX - 50, centerY + 60, 100, 20, I18n.translate("gui.cancel")));
            } else {
                int typeY = centerY - 52;
                ButtonWidget prevBtn = new ButtonWidget(20, centerX - 110, typeY, 20, 20, "<");
                prevBtn.active = this.controller.stockItems().size() > 1 && !purchasing;
                this.buttons.add(prevBtn);
                ButtonWidget nextBtn = new ButtonWidget(21, centerX + 90, typeY, 20, 20, ">");
                nextBtn.active = this.controller.stockItems().size() > 1 && !purchasing;
                this.buttons.add(nextBtn);

                int qtyY = centerY + 4;
                ButtonWidget decBtn = new ButtonWidget(22, centerX - 68, qtyY, 20, 20, "-");
                decBtn.active = this.controller.purchaseQty() > 1 && !purchasing;
                this.buttons.add(decBtn);
                ButtonWidget incBtn = new ButtonWidget(23, centerX + 48, qtyY, 20, 20, "+");
                incBtn.active = this.controller.purchaseQty() < this.controller.maxPurchasableQty() && !purchasing;
                this.buttons.add(incBtn);

                if (this.controller.hasPendingValidation()) {
                    ButtonWidget pollBtn = new ButtonWidget(28, centerX - 88, centerY + 36, 176, 20,
                            I18n.translate("ias.ravealts.buy.checkStatus"));
                    pollBtn.active = !busy;
                    this.buttons.add(pollBtn);
                } else {
                    ButtonWidget buyBtn = new ButtonWidget(24, centerX - 88, centerY + 36, 176, 20,
                            I18n.translate("ias.ravealts.buy.confirm"));
                    buyBtn.active = this.controller.canPurchaseSelected() && !busy;
                    this.buttons.add(buyBtn);
                }

                ButtonWidget refreshBtn = new ButtonWidget(29, centerX - 88, centerY + 62, 84, 20, I18n.translate("ias.ravealts.refresh"));
                refreshBtn.active = !busy;
                this.buttons.add(refreshBtn);
                this.buttons.add(new ButtonWidget(25, centerX + 4, centerY + 62, 84, 20, I18n.translate("gui.back")));
            }
        } else if (this.mode == MODE_DELIVERY) {
            this.apiKeyField = null;
            this.emailField = null;
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            List<RaveAltsAccount> accounts = last != null ? last.accounts() : Collections.<RaveAltsAccount>emptyList();
            List<String> importable = RaveAltsClient.extractImportablePayloads(accounts);
            List<String> creds = RaveAltsClient.extractCredentialLines(accounts);
            List<String> emails = RaveAltsClient.extractEmails(accounts);

            ButtonWidget importBtn = new ButtonWidget(30, centerX - 104, centerY + 14, 102, 20,
                    I18n.translate("ias.ravealts.importShort", importable.size()));
            importBtn.active = !importable.isEmpty();
            this.buttons.add(importBtn);

            ButtonWidget copyBtn = new ButtonWidget(31, centerX + 2, centerY + 14, 102, 20, I18n.translate("ias.ravealts.copyAccounts"));
            copyBtn.active = !creds.isEmpty();
            this.buttons.add(copyBtn);

            ButtonWidget dataBtn = new ButtonWidget(32, centerX - 104, centerY + 40, 208, 20, I18n.translate("ias.ravealts.accountDataBtn"));
            dataBtn.active = !emails.isEmpty();
            this.buttons.add(dataBtn);

            this.buttons.add(new ButtonWidget(33, centerX - 50, centerY + 66, 100, 20, I18n.translate("gui.back")));
        } else if (this.mode == MODE_HISTORY) {
            this.apiKeyField = null;
            this.emailField = null;

            int navY = centerY - 56;
            ButtonWidget prevBtn = new ButtonWidget(40, centerX - 110, navY, 20, 20, "<");
            prevBtn.active = this.controller.history().size() > 1;
            this.buttons.add(prevBtn);
            ButtonWidget nextBtn = new ButtonWidget(41, centerX + 90, navY, 20, 20, ">");
            nextBtn.active = this.controller.history().size() > 1;
            this.buttons.add(nextBtn);

            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            int importCount = selected != null ? selected.importablePayloads().size() : 0;
            int credCount = selected != null ? selected.credentialLines().size() : 0;
            int emailCount = selected != null ? selected.emails().size() : 0;

            ButtonWidget importOrderBtn = new ButtonWidget(42, centerX - 108, centerY + 16, 106, 20,
                    I18n.translate("ias.ravealts.history.importOrder", importCount));
            importOrderBtn.active = importCount > 0 && !loading;
            this.buttons.add(importOrderBtn);

            ButtonWidget copyOrderBtn = new ButtonWidget(43, centerX + 2, centerY + 16, 106, 20, I18n.translate("ias.ravealts.copyAccounts"));
            copyOrderBtn.active = credCount > 0 && !loading;
            this.buttons.add(copyOrderBtn);

            ButtonWidget dataBtn = new ButtonWidget(44, centerX - 108, centerY + 42, 106, 20, I18n.translate("ias.ravealts.accountDataBtn"));
            dataBtn.active = emailCount > 0 && !loading;
            this.buttons.add(dataBtn);

            ButtonWidget refreshBtn = new ButtonWidget(45, centerX + 2, centerY + 42, 106, 20, I18n.translate("ias.ravealts.refresh"));
            refreshBtn.active = !loading;
            this.buttons.add(refreshBtn);

            this.buttons.add(new ButtonWidget(46, centerX - 50, centerY + 68, 100, 20, I18n.translate("gui.back")));
        } else if (this.mode == MODE_ACCOUNT_DATA) {
            this.apiKeyField = null;
            boolean hasMultiEmails = this.controller.contextEmails().size() > 1;
            int boxX = hasMultiEmails ? centerX - 90 : centerX - 112;
            int boxW = hasMultiEmails ? 116 : 160;

            if (hasMultiEmails) {
                this.buttons.add(new ButtonWidget(50, centerX - 112, centerY - 56, 20, 20, "<"));
                this.buttons.add(new ButtonWidget(51, centerX + 28, centerY - 56, 20, 20, ">"));
            }

            this.emailField = new TextFieldWidget(2, this.textRenderer, boxX, centerY - 56, boxW, 20);
            this.emailField.setMaxLength(160);
            this.emailField.setFocused(true);
            this.emailField.setText(this.controller.savedEmailInput());

            ButtonWidget fetchBtn = new ButtonWidget(52, centerX + 50, centerY - 56, 62, 20, I18n.translate("ias.ravealts.data.fetch"));
            fetchBtn.active = !loading;
            this.buttons.add(fetchBtn);

            int totalPages = this.controller.totalDataPages();
            if (totalPages > 1) {
                ButtonWidget prevPage = new ButtonWidget(53, centerX - 108, centerY + 42, 24, 20, "<");
                prevPage.active = this.controller.dataPage() > 0;
                this.buttons.add(prevPage);
                ButtonWidget nextPage = new ButtonWidget(54, centerX + 84, centerY + 42, 24, 20, ">");
                nextPage.active = this.controller.dataPage() + 1 < totalPages;
                this.buttons.add(nextPage);
            }

            ButtonWidget copyJsonBtn = new ButtonWidget(55, centerX - 78, centerY + 42, 156, 20, I18n.translate("ias.ravealts.data.copyJson"));
            copyJsonBtn.active = this.controller.accountData() != null;
            this.buttons.add(copyJsonBtn);

            this.buttons.add(new ButtonWidget(56, centerX - 50, centerY + 68, 100, 20, I18n.translate("gui.back")));
        }
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
        this.controller.close();
        super.removed();
    }

    @Override
    protected void keyPressed(char typedChar, int keyCode) {
        if (this.mode == MODE_KEY && this.apiKeyField != null) {
            this.apiKeyField.keyPressed(typedChar, keyCode);
            this.draftApiKey = this.apiKeyField.getText();
            if (keyCode == Keyboard.KEY_RETURN) {
                saveApiKey();
                return;
            }
        }
        if (this.mode == MODE_ACCOUNT_DATA && this.emailField != null) {
            this.emailField.keyPressed(typedChar, keyCode);
            this.controller.setSavedEmailInput(this.emailField.getText());
            if (keyCode == Keyboard.KEY_RETURN) {
                this.controller.lookupAccountData(this.emailField.getText());
                return;
            }
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (this.confirmingPurchase) {
                this.confirmingPurchase = false;
                init();
                return;
            }
            if (this.mode == MODE_ACCOUNT_DATA) {
                this.mode = this.dataReturnMode;
                init();
                return;
            }
            if (this.mode == MODE_BUY || this.mode == MODE_HISTORY || this.mode == MODE_DELIVERY) {
                this.controller.stopPolling();
                this.mode = this.controller.hasApiKey() ? MODE_OVERVIEW : MODE_KEY;
                init();
                return;
            }
            if (this.mode == MODE_KEY && this.controller.hasApiKey()) {
                this.mode = MODE_OVERVIEW;
                init();
                return;
            }
            this.minecraft.openScreen(this.parent);
            return;
        }
        super.keyPressed(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (this.mode == MODE_KEY && this.apiKeyField != null) {
            this.apiKeyField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (this.mode == MODE_ACCOUNT_DATA && this.emailField != null) {
            this.emailField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void tick() {
        if (this.mode == MODE_KEY && this.apiKeyField != null) {
            this.apiKeyField.tick();
        }
        if (this.mode == MODE_ACCOUNT_DATA && this.emailField != null) {
            this.emailField.tick();
        }
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (!button.active) return;

        int id = button.id;
        if (id == 1) {
            saveApiKey();
        } else if (id == 2) {
            BrowserTools.openUrl(RaveAltsClient.SETTINGS_URL);
        } else if (id == 3) {
            if (this.controller.hasApiKey()) {
                this.mode = MODE_OVERVIEW;
                init();
            } else {
                this.minecraft.openScreen(this.parent);
            }
        } else if (id == 4 || id == 10) {
            this.mode = MODE_BUY;
            this.confirmingPurchase = false;
            this.controller.resetQty();
            init();
            this.controller.fetchStockAndBalance(false);
        } else if (id == 11) {
            this.controller.importAllAvailable();
        } else if (id == 12) {
            this.controller.refreshAll();
        } else if (id == 13) {
            BrowserTools.openUrl(RaveAltsClient.STORE_URL);
        } else if (id == 14) {
            this.draftApiKey = IASConfig.raveAltsApiKey != null ? IASConfig.raveAltsApiKey : "";
            this.mode = MODE_KEY;
            init();
        } else if (id == 15) {
            this.minecraft.openScreen(this.parent);
        } else if (id == 16) {
            this.mode = MODE_HISTORY;
            this.controller.clampHistorySelection();
            init();
            if (this.controller.history().isEmpty() && !this.controller.isLoading()) {
                this.controller.fetchHistory(false);
            }
        } else if (id == 17) {
            openAccountDataView(MODE_OVERVIEW, this.controller.collectAllEmails());
        } else if (id == 20) {
            if (this.controller.prevType()) init();
        } else if (id == 21) {
            if (this.controller.nextType()) init();
        } else if (id == 22) {
            if (this.controller.decrementQty()) init();
        } else if (id == 23) {
            if (this.controller.incrementQty()) init();
        } else if (id == 24) {
            this.confirmingPurchase = true;
            init();
        } else if (id == 25) {
            this.controller.stopPolling();
            this.confirmingPurchase = false;
            this.mode = this.controller.hasApiKey() ? MODE_OVERVIEW : MODE_KEY;
            init();
        } else if (id == 26) {
            this.confirmingPurchase = false;
            this.controller.executePurchase();
        } else if (id == 27) {
            this.confirmingPurchase = false;
            init();
        } else if (id == 28) {
            this.controller.pollValidatingOrderOnce();
        } else if (id == 29) {
            this.controller.fetchStockAndBalance(false);
        } else if (id == 30) {
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            if (last != null) this.controller.importPayloads(last.importablePayloads());
        } else if (id == 31) {
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            if (last != null) {
                List<String> creds = RaveAltsClient.extractCredentialLines(last.accounts());
                if (!creds.isEmpty()) {
                    setClipboard(ProviderHttp.joinLines(creds));
                    this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.copied", creds.size()));
                }
            }
        } else if (id == 32) {
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            if (last != null) openAccountDataView(MODE_DELIVERY, last.emails());
        } else if (id == 33 || id == 46) {
            this.mode = MODE_OVERVIEW;
            init();
        } else if (id == 40) {
            if (this.controller.prevHistory()) init();
        } else if (id == 41) {
            if (this.controller.nextHistory()) init();
        } else if (id == 42) {
            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            if (selected != null) this.controller.importPayloads(selected.importablePayloads());
        } else if (id == 43) {
            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            if (selected != null && !selected.credentialLines().isEmpty()) {
                List<String> creds = selected.credentialLines();
                setClipboard(ProviderHttp.joinLines(creds));
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.copied", creds.size()));
            }
        } else if (id == 44) {
            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            if (selected != null) openAccountDataView(MODE_HISTORY, selected.emails());
        } else if (id == 45) {
            this.controller.fetchHistory(false);
        } else if (id == 50) {
            if (this.controller.prevEmail()) init();
        } else if (id == 51) {
            if (this.controller.nextEmail()) init();
        } else if (id == 52) {
            this.controller.lookupAccountData(this.emailField != null ? this.emailField.getText() : null);
        } else if (id == 53) {
            if (this.controller.prevDataPage()) init();
        } else if (id == 54) {
            if (this.controller.nextDataPage()) init();
        } else if (id == 55) {
            if (this.controller.accountData() != null) {
                setClipboard(this.controller.accountData().rawJson());
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.data.copied"));
            }
        } else if (id == 56) {
            this.mode = this.dataReturnMode;
            init();
        }
    }

    private void openAccountDataView(int returnMode, List<String> emails) {
        this.dataReturnMode = returnMode;
        this.controller.prepareAccountData(emails);
        this.mode = MODE_ACCOUNT_DATA;
        init();
        if (!this.controller.savedEmailInput().trim().isEmpty()) {
            this.controller.lookupAccountData(this.controller.savedEmailInput());
        }
    }

    private void saveApiKey() {
        if (this.apiKeyField == null) return;
        String key = this.apiKeyField.getText().trim();
        if (key.isEmpty()) {
            this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.ERROR, "ias.error.ravealts.missingKey"));
            return;
        }
        IASConfig.raveAltsApiKey = key;
        IASConfig.save(this.minecraft.gameDir);
        this.mode = MODE_OVERVIEW;
        this.initialRefreshTriggered = true;
        this.controller.resetForNewApiKey();
        init();
        this.controller.refreshAll();
    }

    @Override
    public void runOnUiThread(Runnable task) {
        Minecraft.getInstance().executeTask(task);
    }

    @Override
    public boolean isScreenActive() {
        return !this.controller.isClosed();
    }

    @Override
    public boolean canOpenImporter() {
        Minecraft mc = Minecraft.getInstance();
        return !this.controller.isClosed() && mc.screen == this && mc.player == null;
    }

    @Override
    public String apiKey() {
        return IASConfig.raveAltsApiKey;
    }

    @Override
    public void onStateChanged() {
        init();
    }

    @Override
    public void onStatusChanged(ProviderStatus status) {
        this.statusText = GuiProviders.formatStatus(status);
        this.statusColor = status != null ? status.tone().rgb() : 0xFFFFFF;
    }

    @Override
    public void onOpenDelivery() {
        this.mode = MODE_DELIVERY;
        init();
    }

    @Override
    public void onOpenImporter(List<String> payloads) {
        GuiCookieImport screen = new GuiCookieImport(this.parent, true);
        this.minecraft.openScreen(screen);
        screen.beginPayloads(payloads);
    }

    @Override
    public void onLogWarn(String message, Throwable t) {
        System.err.println(t != null ? (message + " " + t) : message);
    }

    @Override
    public void onLogError(String message, Throwable t) {
        System.err.println(t != null ? (message + " " + t) : message);
    }

    private void drawWrappedCentered(String text, int centerX, int y, int color) {
        List<String> lines = this.textRenderer.split(text, this.width - 80);
        for (String line : lines) {
            this.drawCenteredString(this.textRenderer, line, centerX, y, color);
            y += 10;
        }
    }

    @Override
    public void render(int mouseX, int mouseY, float partialTicks) {
        if (this.parent != null) {
            this.parent.render(0, 0, partialTicks);
        }
        this.renderBackground();

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        RaveAltsKeyInfo info = this.controller.keyInfo();

        if (this.mode == MODE_KEY) {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.title"), centerX, centerY - 64, 0xFFFFFF);
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.enterKey"), centerX, centerY - 46, 0xAAAAAA);
            if (this.apiKeyField != null) this.apiKeyField.render();
        } else if (this.mode == MODE_OVERVIEW) {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.title"), centerX, centerY - 72, 0xFFFFFF);
            if (info != null) {
                String bal = this.textRenderer.trim(I18n.translate("ias.ravealts.credits", info.formattedCredits()), this.width - 40);
                this.drawCenteredString(this.textRenderer, Formatting.GREEN + bal, centerX, centerY - 54, 0xFFFFFF);
            } else if (this.controller.isLoading()) {
                this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.connecting"), centerX, centerY - 54, 0xFFFF55);
            }
        } else if (this.mode == MODE_BUY) {
            String creditsStr = info != null ? info.formattedCredits() : "---";
            RaveAltsStockItem item = this.controller.selectedStockItem();
            if (this.confirmingPurchase) {
                this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.buy.confirm.title"), centerX, centerY - 68, 0xFFFFFF);
                if (item != null) {
                    String prompt = I18n.translate("ias.ravealts.buy.confirm.prompt",
                            this.controller.purchaseQty(), item.displayName(), item.type(), creditsStr);
                    this.drawWrappedCentered(prompt, centerX, centerY - 44, 0xFFFFFF);
                }
            } else {
                this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.buy.title"), centerX, centerY - 76, 0xFFFFFF);
                String header = info != null
                        ? Formatting.GOLD + I18n.translate("ias.ravealts.credits", creditsStr)
                        : Formatting.GRAY + I18n.translate("ias.ravealts.browseOnly");
                this.drawCenteredString(this.textRenderer, header, centerX, centerY - 64, 0xFFFFFF);

                if (item == null) {
                    String msg = this.controller.isLoading() ? I18n.translate("ias.ravealts.loadingStock") : I18n.translate("ias.ravealts.buy.noStock");
                    this.drawCenteredString(this.textRenderer, msg, centerX, centerY - 30, 0xAAAAAA);
                } else {
                    String nameLine = this.textRenderer.trim(
                            item.displayName() + " (" + (this.controller.selectedTypeIndex() + 1) + "/" + this.controller.stockItems().size() + ")", 168);
                    String stockLine = I18n.translate("ias.ravealts.buy.stockLine", item.type(), item.count());
                    this.drawCenteredString(this.textRenderer, nameLine, centerX, centerY - 48, 0xFFFFAA);
                    this.drawCenteredString(this.textRenderer,
                            (item.count() > 0 ? Formatting.GREEN : Formatting.RED) + stockLine,
                            centerX, centerY - 26, 0xFFFFFF);
                    this.drawCenteredString(this.textRenderer,
                            this.textRenderer.trim(
                                    I18n.translate("ias.ravealts.buy.qty", this.controller.purchaseQty(), RaveAltsClient.MAX_PURCHASE_AMOUNT), 92),
                            centerX, centerY + 10, 0xFFFFFF);
                }
                if (this.controller.isPollingValidation()) {
                    this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.buy.pollingNote"), centerX, centerY + 24, 0xAAAAAA);
                }
            }
        } else if (this.mode == MODE_DELIVERY) {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.title"), centerX, centerY - 76, 0xFFFFFF);
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            if (last != null) {
                String hdr = I18n.translate("ias.ravealts.delivery.header", RaveAltsClient.formatAccountType(last.accountType()), last.accounts().size());
                this.drawCenteredString(this.textRenderer, Formatting.YELLOW + hdr, centerX, centerY - 60, 0xFFFFFF);
                String cost = last.refunded() > 0.0
                        ? I18n.translate("ias.ravealts.delivery.costRefunded", RaveAltsClient.formatCredits(last.creditsRemoved()), RaveAltsClient.formatCredits(last.refunded()))
                        : I18n.translate("ias.ravealts.delivery.cost", RaveAltsClient.formatCredits(last.creditsRemoved()));
                this.drawCenteredString(this.textRenderer, cost, centerX, centerY - 46, 0xAAAAAA);
                int y = centerY - 30;
                List<RaveAltsAccount> accounts = last.accounts();
                int shown = Math.min(3, accounts.size());
                for (int i = 0; i < shown; i++) {
                    RaveAltsAccount acc = accounts.get(i);
                    String label = this.textRenderer.trim(
                            (i + 1) + ". " + acc.safeLabel() + " [" + acc.format().name().toLowerCase(Locale.ROOT) + "]", this.width - 60);
                    this.drawCenteredString(this.textRenderer, label, centerX, y, 0xDDDDDD);
                    y += 10;
                }
                if (accounts.size() > shown) {
                    this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.delivery.more", accounts.size() - shown), centerX, y, 0xAAAAAA);
                }
            }
        } else if (this.mode == MODE_HISTORY) {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.history.title"), centerX, centerY - 76, 0xFFFFFF);
            RaveAltsHistoryEntry entry = this.controller.currentHistoryEntry();
            if (entry == null) {
                String msg = this.controller.isLoading() ? I18n.translate("ias.ravealts.history.loading") : I18n.translate("ias.ravealts.history.empty");
                this.drawCenteredString(this.textRenderer, msg, centerX, centerY - 24, 0xAAAAAA);
            } else {
                String hdr = this.textRenderer.trim(
                        I18n.translate("ias.ravealts.history.index",
                                this.controller.selectedHistoryIndex() + 1, this.controller.history().size(),
                                RaveAltsClient.formatAccountType(entry.accountType())), 172);
                this.drawCenteredString(this.textRenderer, Formatting.YELLOW + hdr, centerX, centerY - 52, 0xFFFFFF);
                Formatting fmt = entry.isRefunded() ? Formatting.GOLD
                        : entry.isValidating() ? Formatting.YELLOW : Formatting.GREEN;
                String orderLabel = entry.orderId().isEmpty() ? "-" : entry.orderId();
                this.drawCenteredString(this.textRenderer, fmt + I18n.translate("ias.ravealts.history.orderLine", orderLabel, entry.status()),
                        centerX, centerY - 30, 0xFFFFFF);
                String stats = entry.refunded() > 0.0
                        ? I18n.translate("ias.ravealts.history.statsRefunded", entry.accounts().size(),
                                RaveAltsClient.formatCredits(entry.creditsRemoved()), RaveAltsClient.formatCredits(entry.refunded()))
                        : I18n.translate("ias.ravealts.history.stats", entry.accounts().size(), RaveAltsClient.formatCredits(entry.creditsRemoved()));
                this.drawCenteredString(this.textRenderer, stats, centerX, centerY - 18, 0xDDDDDD);
                this.drawCenteredString(this.textRenderer,
                        I18n.translate("ias.ravealts.history.formats", entry.importablePayloads().size(), entry.emails().size()),
                        centerX, centerY - 6, 0xAAAAAA);
            }
        } else if (this.mode == MODE_ACCOUNT_DATA) {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.data.title"), centerX, centerY - 82, 0xFFFFFF);
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.ravealts.data.cacheNote"), centerX, centerY - 70, 0xAAAAAA);
            if (this.emailField != null) this.emailField.render();
            List<String> lines = this.controller.accountDataLines();
            if (!lines.isEmpty()) {
                int y = centerY - 28;
                int start = this.controller.dataPage() * RaveAltsController.DATA_LINES_PER_PAGE;
                int end = Math.min(lines.size(), start + RaveAltsController.DATA_LINES_PER_PAGE);
                for (int i = start; i < end; i++) {
                    String line = this.textRenderer.trim(lines.get(i), this.width - 60);
                    this.drawCenteredString(this.textRenderer, line, centerX, y, 0xE0E8FF);
                    y += 10;
                }
                if (this.controller.totalDataPages() > 1) {
                    this.drawCenteredString(this.textRenderer, (this.controller.dataPage() + 1) + "/" + this.controller.totalDataPages(),
                            centerX, centerY + 26, 0xAAAAAA);
                }
            }
        }

        if (this.statusText != null && !this.statusText.isEmpty()) {
            String statusLine = this.textRenderer.trim(this.statusText, this.width - 40);
            this.drawCenteredString(this.textRenderer, statusLine, centerX, this.height - 24, this.statusColor);
        }

        super.render(mouseX, mouseY, partialTicks);
    }
}
