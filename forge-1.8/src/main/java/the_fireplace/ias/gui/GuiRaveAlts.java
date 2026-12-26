package the_fireplace.ias.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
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

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * In-game RaveAlts provider screen for Minecraft 1.8.9 (Forge).
 * Thin UI shell backed by {@link RaveAltsController}.
 */
public class GuiRaveAlts extends GuiScreen implements RaveAltsController.Host {
    private static final int MODE_KEY = 0;
    private static final int MODE_OVERVIEW = 1;
    private static final int MODE_BUY = 2;
    private static final int MODE_DELIVERY = 3;
    private static final int MODE_HISTORY = 4;
    private static final int MODE_ACCOUNT_DATA = 5;

    private final GuiScreen parent;
    private final RaveAltsController controller;
    private int mode;
    private int dataReturnMode = MODE_OVERVIEW;
    private boolean confirmingPurchase;
    private boolean initialRefreshTriggered;

    private GuiTextField apiKeyField;
    private GuiTextField emailField;
    private String draftApiKey;
    private String statusText = "";
    private int statusColor = 0xFFFFFF;

    public GuiRaveAlts(GuiScreen parent) {
        this.parent = parent;
        this.controller = new RaveAltsController(this);
        this.draftApiKey = IASConfig.raveAltsApiKey != null ? IASConfig.raveAltsApiKey : "";
        this.mode = this.controller.hasApiKey() ? MODE_OVERVIEW : MODE_KEY;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        boolean loading = this.controller.isLoading();
        boolean purchasing = this.controller.isPurchasing();
        boolean busy = loading || purchasing;

        if (this.mode == MODE_KEY) {
            this.emailField = null;
            this.apiKeyField = new GuiTextField(0, this.fontRendererObj, centerX - 104, centerY - 28, 208, 20);
            this.apiKeyField.setMaxStringLength(256);
            this.apiKeyField.setFocused(true);
            this.apiKeyField.setText(this.draftApiKey);

            this.buttonList.add(new GuiButton(1, centerX - 104, centerY - 2, 102, 20, I18n.format("ias.ravealts.connect")));
            this.buttonList.add(new GuiButton(2, centerX + 2, centerY - 2, 102, 20, I18n.format("ias.ravealts.getKey")));
            this.buttonList.add(new GuiButton(4, centerX - 104, centerY + 24, 208, 20, I18n.format("ias.ravealts.browseStock")));
            this.buttonList.add(new GuiButton(3, centerX - 50, centerY + 50, 100, 20, I18n.format("gui.cancel")));
        } else if (this.mode == MODE_OVERVIEW) {
            this.apiKeyField = null;
            this.emailField = null;
            int btnW = 190;

            GuiButton buyBtn = new GuiButton(10, centerX - btnW / 2, centerY - 34, btnW, 20, I18n.format("ias.ravealts.buy"));
            buyBtn.enabled = !busy;
            this.buttonList.add(buyBtn);

            GuiButton historyBtn = new GuiButton(16, centerX - btnW / 2, centerY - 10, btnW, 20,
                    I18n.format("ias.ravealts.historyBtn", this.controller.history().size()));
            historyBtn.enabled = !busy;
            this.buttonList.add(historyBtn);

            int importableCount = this.controller.collectAllImportablePayloads().size();
            GuiButton importBtn = new GuiButton(11, centerX - btnW / 2, centerY + 14, 93, 20,
                    I18n.format("ias.ravealts.importShort", importableCount));
            importBtn.enabled = importableCount > 0 && !busy;
            this.buttonList.add(importBtn);

            GuiButton dataBtn = new GuiButton(17, centerX + 2, centerY + 14, 93, 20, I18n.format("ias.ravealts.accountDataBtn"));
            dataBtn.enabled = !busy;
            this.buttonList.add(dataBtn);

            int rowY = centerY + 40;
            GuiButton refreshBtn = new GuiButton(12, centerX - 104, rowY, 66, 20, I18n.format("ias.ravealts.refresh"));
            refreshBtn.enabled = !busy;
            this.buttonList.add(refreshBtn);
            this.buttonList.add(new GuiButton(13, centerX - 33, rowY, 66, 20, I18n.format("ias.ravealts.store")));
            this.buttonList.add(new GuiButton(14, centerX + 38, rowY, 66, 20, I18n.format("ias.ravealts.keyBtn")));
            this.buttonList.add(new GuiButton(15, centerX - 50, centerY + 66, 100, 20, I18n.format("gui.back")));

            if (!this.initialRefreshTriggered && this.controller.keyInfo() == null && !loading) {
                this.initialRefreshTriggered = true;
                this.controller.refreshAll();
            }
        } else if (this.mode == MODE_BUY) {
            this.apiKeyField = null;
            this.emailField = null;
            if (this.confirmingPurchase) {
                GuiButton confirmBtn = new GuiButton(26, centerX - 84, centerY + 34, 168, 20,
                        I18n.format("ias.ravealts.buy.confirm.button"));
                confirmBtn.enabled = this.controller.canPurchaseSelected() && !busy;
                this.buttonList.add(confirmBtn);
                this.buttonList.add(new GuiButton(27, centerX - 50, centerY + 60, 100, 20, I18n.format("gui.cancel")));
            } else {
                int typeY = centerY - 52;
                GuiButton prevBtn = new GuiButton(20, centerX - 110, typeY, 20, 20, "<");
                prevBtn.enabled = this.controller.stockItems().size() > 1 && !purchasing;
                this.buttonList.add(prevBtn);
                GuiButton nextBtn = new GuiButton(21, centerX + 90, typeY, 20, 20, ">");
                nextBtn.enabled = this.controller.stockItems().size() > 1 && !purchasing;
                this.buttonList.add(nextBtn);

                int qtyY = centerY + 4;
                GuiButton decBtn = new GuiButton(22, centerX - 68, qtyY, 20, 20, "-");
                decBtn.enabled = this.controller.purchaseQty() > 1 && !purchasing;
                this.buttonList.add(decBtn);
                GuiButton incBtn = new GuiButton(23, centerX + 48, qtyY, 20, 20, "+");
                incBtn.enabled = this.controller.purchaseQty() < this.controller.maxPurchasableQty() && !purchasing;
                this.buttonList.add(incBtn);

                if (this.controller.hasPendingValidation()) {
                    GuiButton pollBtn = new GuiButton(28, centerX - 88, centerY + 36, 176, 20,
                            I18n.format("ias.ravealts.buy.checkStatus"));
                    pollBtn.enabled = !busy;
                    this.buttonList.add(pollBtn);
                } else {
                    GuiButton buyBtn = new GuiButton(24, centerX - 88, centerY + 36, 176, 20,
                            I18n.format("ias.ravealts.buy.confirm"));
                    buyBtn.enabled = this.controller.canPurchaseSelected() && !busy;
                    this.buttonList.add(buyBtn);
                }

                GuiButton refreshBtn = new GuiButton(29, centerX - 88, centerY + 62, 84, 20, I18n.format("ias.ravealts.refresh"));
                refreshBtn.enabled = !busy;
                this.buttonList.add(refreshBtn);
                this.buttonList.add(new GuiButton(25, centerX + 4, centerY + 62, 84, 20, I18n.format("gui.back")));
            }
        } else if (this.mode == MODE_DELIVERY) {
            this.apiKeyField = null;
            this.emailField = null;
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            List<RaveAltsAccount> accounts = last != null ? last.accounts() : Collections.<RaveAltsAccount>emptyList();
            List<String> importable = RaveAltsClient.extractImportablePayloads(accounts);
            List<String> creds = RaveAltsClient.extractCredentialLines(accounts);
            List<String> emails = RaveAltsClient.extractEmails(accounts);

            GuiButton importBtn = new GuiButton(30, centerX - 104, centerY + 14, 102, 20,
                    I18n.format("ias.ravealts.importShort", importable.size()));
            importBtn.enabled = !importable.isEmpty();
            this.buttonList.add(importBtn);

            GuiButton copyBtn = new GuiButton(31, centerX + 2, centerY + 14, 102, 20, I18n.format("ias.ravealts.copyAccounts"));
            copyBtn.enabled = !creds.isEmpty();
            this.buttonList.add(copyBtn);

            GuiButton dataBtn = new GuiButton(32, centerX - 104, centerY + 40, 208, 20, I18n.format("ias.ravealts.accountDataBtn"));
            dataBtn.enabled = !emails.isEmpty();
            this.buttonList.add(dataBtn);

            this.buttonList.add(new GuiButton(33, centerX - 50, centerY + 66, 100, 20, I18n.format("gui.back")));
        } else if (this.mode == MODE_HISTORY) {
            this.apiKeyField = null;
            this.emailField = null;

            int navY = centerY - 56;
            GuiButton prevBtn = new GuiButton(40, centerX - 110, navY, 20, 20, "<");
            prevBtn.enabled = this.controller.history().size() > 1;
            this.buttonList.add(prevBtn);
            GuiButton nextBtn = new GuiButton(41, centerX + 90, navY, 20, 20, ">");
            nextBtn.enabled = this.controller.history().size() > 1;
            this.buttonList.add(nextBtn);

            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            int importCount = selected != null ? selected.importablePayloads().size() : 0;
            int credCount = selected != null ? selected.credentialLines().size() : 0;
            int emailCount = selected != null ? selected.emails().size() : 0;

            GuiButton importOrderBtn = new GuiButton(42, centerX - 108, centerY + 16, 106, 20,
                    I18n.format("ias.ravealts.history.importOrder", importCount));
            importOrderBtn.enabled = importCount > 0 && !loading;
            this.buttonList.add(importOrderBtn);

            GuiButton copyOrderBtn = new GuiButton(43, centerX + 2, centerY + 16, 106, 20, I18n.format("ias.ravealts.copyAccounts"));
            copyOrderBtn.enabled = credCount > 0 && !loading;
            this.buttonList.add(copyOrderBtn);

            GuiButton dataBtn = new GuiButton(44, centerX - 108, centerY + 42, 106, 20, I18n.format("ias.ravealts.accountDataBtn"));
            dataBtn.enabled = emailCount > 0 && !loading;
            this.buttonList.add(dataBtn);

            GuiButton refreshBtn = new GuiButton(45, centerX + 2, centerY + 42, 106, 20, I18n.format("ias.ravealts.refresh"));
            refreshBtn.enabled = !loading;
            this.buttonList.add(refreshBtn);

            this.buttonList.add(new GuiButton(46, centerX - 50, centerY + 68, 100, 20, I18n.format("gui.back")));
        } else if (this.mode == MODE_ACCOUNT_DATA) {
            this.apiKeyField = null;
            boolean hasMultiEmails = this.controller.contextEmails().size() > 1;
            int boxX = hasMultiEmails ? centerX - 90 : centerX - 112;
            int boxW = hasMultiEmails ? 116 : 160;

            if (hasMultiEmails) {
                this.buttonList.add(new GuiButton(50, centerX - 112, centerY - 56, 20, 20, "<"));
                this.buttonList.add(new GuiButton(51, centerX + 28, centerY - 56, 20, 20, ">"));
            }

            this.emailField = new GuiTextField(2, this.fontRendererObj, boxX, centerY - 56, boxW, 20);
            this.emailField.setMaxStringLength(160);
            this.emailField.setFocused(true);
            this.emailField.setText(this.controller.savedEmailInput());

            GuiButton fetchBtn = new GuiButton(52, centerX + 50, centerY - 56, 62, 20, I18n.format("ias.ravealts.data.fetch"));
            fetchBtn.enabled = !loading;
            this.buttonList.add(fetchBtn);

            int totalPages = this.controller.totalDataPages();
            if (totalPages > 1) {
                GuiButton prevPage = new GuiButton(53, centerX - 108, centerY + 42, 24, 20, "<");
                prevPage.enabled = this.controller.dataPage() > 0;
                this.buttonList.add(prevPage);
                GuiButton nextPage = new GuiButton(54, centerX + 84, centerY + 42, 24, 20, ">");
                nextPage.enabled = this.controller.dataPage() + 1 < totalPages;
                this.buttonList.add(nextPage);
            }

            GuiButton copyJsonBtn = new GuiButton(55, centerX - 78, centerY + 42, 156, 20, I18n.format("ias.ravealts.data.copyJson"));
            copyJsonBtn.enabled = this.controller.accountData() != null;
            this.buttonList.add(copyJsonBtn);

            this.buttonList.add(new GuiButton(56, centerX - 50, centerY + 68, 100, 20, I18n.format("gui.back")));
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        this.controller.close();
        super.onGuiClosed();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (this.mode == MODE_KEY && this.apiKeyField != null) {
            this.apiKeyField.textboxKeyTyped(typedChar, keyCode);
            this.draftApiKey = this.apiKeyField.getText();
            if (keyCode == Keyboard.KEY_RETURN) {
                saveApiKey();
                return;
            }
        }
        if (this.mode == MODE_ACCOUNT_DATA && this.emailField != null) {
            this.emailField.textboxKeyTyped(typedChar, keyCode);
            this.controller.setSavedEmailInput(this.emailField.getText());
            if (keyCode == Keyboard.KEY_RETURN) {
                this.controller.lookupAccountData(this.emailField.getText());
                return;
            }
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (this.confirmingPurchase) {
                this.confirmingPurchase = false;
                initGui();
                return;
            }
            if (this.mode == MODE_ACCOUNT_DATA) {
                this.mode = this.dataReturnMode;
                initGui();
                return;
            }
            if (this.mode == MODE_BUY || this.mode == MODE_HISTORY || this.mode == MODE_DELIVERY) {
                this.controller.stopPolling();
                this.mode = this.controller.hasApiKey() ? MODE_OVERVIEW : MODE_KEY;
                initGui();
                return;
            }
            if (this.mode == MODE_KEY && this.controller.hasApiKey()) {
                this.mode = MODE_OVERVIEW;
                initGui();
                return;
            }
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (this.mode == MODE_KEY && this.apiKeyField != null) {
            this.apiKeyField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (this.mode == MODE_ACCOUNT_DATA && this.emailField != null) {
            this.emailField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void updateScreen() {
        if (this.mode == MODE_KEY && this.apiKeyField != null) {
            this.apiKeyField.updateCursorCounter();
        }
        if (this.mode == MODE_ACCOUNT_DATA && this.emailField != null) {
            this.emailField.updateCursorCounter();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (!button.enabled) return;

        int id = button.id;
        if (id == 1) {
            saveApiKey();
        } else if (id == 2) {
            BrowserTools.openUrl(RaveAltsClient.SETTINGS_URL);
        } else if (id == 3) {
            if (this.controller.hasApiKey()) {
                this.mode = MODE_OVERVIEW;
                initGui();
            } else {
                this.mc.displayGuiScreen(this.parent);
            }
        } else if (id == 4 || id == 10) {
            this.mode = MODE_BUY;
            this.confirmingPurchase = false;
            this.controller.resetQty();
            initGui();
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
            initGui();
        } else if (id == 15) {
            this.mc.displayGuiScreen(this.parent);
        } else if (id == 16) {
            this.mode = MODE_HISTORY;
            this.controller.clampHistorySelection();
            initGui();
            if (this.controller.history().isEmpty() && !this.controller.isLoading()) {
                this.controller.fetchHistory(false);
            }
        } else if (id == 17) {
            openAccountDataView(MODE_OVERVIEW, this.controller.collectAllEmails());
        } else if (id == 20) {
            if (this.controller.prevType()) initGui();
        } else if (id == 21) {
            if (this.controller.nextType()) initGui();
        } else if (id == 22) {
            if (this.controller.decrementQty()) initGui();
        } else if (id == 23) {
            if (this.controller.incrementQty()) initGui();
        } else if (id == 24) {
            this.confirmingPurchase = true;
            initGui();
        } else if (id == 25) {
            this.controller.stopPolling();
            this.confirmingPurchase = false;
            this.mode = this.controller.hasApiKey() ? MODE_OVERVIEW : MODE_KEY;
            initGui();
        } else if (id == 26) {
            this.confirmingPurchase = false;
            this.controller.executePurchase();
        } else if (id == 27) {
            this.confirmingPurchase = false;
            initGui();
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
                    setClipboardString(ProviderHttp.joinLines(creds));
                    this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.copied", creds.size()));
                }
            }
        } else if (id == 32) {
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            if (last != null) openAccountDataView(MODE_DELIVERY, last.emails());
        } else if (id == 33 || id == 46) {
            this.mode = MODE_OVERVIEW;
            initGui();
        } else if (id == 40) {
            if (this.controller.prevHistory()) initGui();
        } else if (id == 41) {
            if (this.controller.nextHistory()) initGui();
        } else if (id == 42) {
            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            if (selected != null) this.controller.importPayloads(selected.importablePayloads());
        } else if (id == 43) {
            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            if (selected != null && !selected.credentialLines().isEmpty()) {
                List<String> creds = selected.credentialLines();
                setClipboardString(ProviderHttp.joinLines(creds));
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.copied", creds.size()));
            }
        } else if (id == 44) {
            RaveAltsHistoryEntry selected = this.controller.currentHistoryEntry();
            if (selected != null) openAccountDataView(MODE_HISTORY, selected.emails());
        } else if (id == 45) {
            this.controller.fetchHistory(false);
        } else if (id == 50) {
            if (this.controller.prevEmail()) initGui();
        } else if (id == 51) {
            if (this.controller.nextEmail()) initGui();
        } else if (id == 52) {
            this.controller.lookupAccountData(this.emailField != null ? this.emailField.getText() : null);
        } else if (id == 53) {
            if (this.controller.prevDataPage()) initGui();
        } else if (id == 54) {
            if (this.controller.nextDataPage()) initGui();
        } else if (id == 55) {
            if (this.controller.accountData() != null) {
                setClipboardString(this.controller.accountData().rawJson());
                this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS, "ias.ravealts.data.copied"));
            }
        } else if (id == 56) {
            this.mode = this.dataReturnMode;
            initGui();
        }
    }

    private void openAccountDataView(int returnMode, List<String> emails) {
        this.dataReturnMode = returnMode;
        this.controller.prepareAccountData(emails);
        this.mode = MODE_ACCOUNT_DATA;
        initGui();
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
        IASConfig.save(this.mc.mcDataDir);
        this.mode = MODE_OVERVIEW;
        this.initialRefreshTriggered = true;
        this.controller.resetForNewApiKey();
        initGui();
        this.controller.refreshAll();
    }

    @Override
    public void runOnUiThread(Runnable task) {
        Minecraft.getMinecraft().addScheduledTask(task);
    }

    @Override
    public boolean isScreenActive() {
        return !this.controller.isClosed();
    }

    @Override
    public boolean canOpenImporter() {
        Minecraft mc = Minecraft.getMinecraft();
        return !this.controller.isClosed() && mc.currentScreen == this && mc.thePlayer == null;
    }

    @Override
    public String apiKey() {
        return IASConfig.raveAltsApiKey;
    }

    @Override
    public void onStateChanged() {
        initGui();
    }

    @Override
    public void onStatusChanged(ProviderStatus status) {
        this.statusText = GuiProviders.formatStatus(status);
        this.statusColor = status != null ? status.tone().rgb() : 0xFFFFFF;
    }

    @Override
    public void onOpenDelivery() {
        this.mode = MODE_DELIVERY;
        initGui();
    }

    @Override
    public void onOpenImporter(List<String> payloads) {
        GuiCookieImport screen = new GuiCookieImport(this.parent, true);
        this.mc.displayGuiScreen(screen);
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
        List<String> lines = this.fontRendererObj.listFormattedStringToWidth(text, this.width - 80);
        for (String line : lines) {
            this.drawCenteredString(this.fontRendererObj, line, centerX, y, color);
            y += 10;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (this.parent != null) {
            this.parent.drawScreen(0, 0, partialTicks);
        }
        this.drawDefaultBackground();

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        RaveAltsKeyInfo info = this.controller.keyInfo();

        if (this.mode == MODE_KEY) {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.title"), centerX, centerY - 64, 0xFFFFFF);
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.enterKey"), centerX, centerY - 46, 0xAAAAAA);
            if (this.apiKeyField != null) this.apiKeyField.drawTextBox();
        } else if (this.mode == MODE_OVERVIEW) {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.title"), centerX, centerY - 72, 0xFFFFFF);
            if (info != null) {
                String bal = this.fontRendererObj.trimStringToWidth(I18n.format("ias.ravealts.credits", info.formattedCredits()), this.width - 40);
                this.drawCenteredString(this.fontRendererObj, EnumChatFormatting.GREEN + bal, centerX, centerY - 54, 0xFFFFFF);
            } else if (this.controller.isLoading()) {
                this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.connecting"), centerX, centerY - 54, 0xFFFF55);
            }
        } else if (this.mode == MODE_BUY) {
            String creditsStr = info != null ? info.formattedCredits() : "---";
            RaveAltsStockItem item = this.controller.selectedStockItem();
            if (this.confirmingPurchase) {
                this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.buy.confirm.title"), centerX, centerY - 68, 0xFFFFFF);
                if (item != null) {
                    String prompt = I18n.format("ias.ravealts.buy.confirm.prompt",
                            this.controller.purchaseQty(), item.displayName(), item.type(), creditsStr);
                    this.drawWrappedCentered(prompt, centerX, centerY - 44, 0xFFFFFF);
                }
            } else {
                this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.buy.title"), centerX, centerY - 76, 0xFFFFFF);
                String header = info != null
                        ? EnumChatFormatting.GOLD + I18n.format("ias.ravealts.credits", creditsStr)
                        : EnumChatFormatting.GRAY + I18n.format("ias.ravealts.browseOnly");
                this.drawCenteredString(this.fontRendererObj, header, centerX, centerY - 64, 0xFFFFFF);

                if (item == null) {
                    String msg = this.controller.isLoading() ? I18n.format("ias.ravealts.loadingStock") : I18n.format("ias.ravealts.buy.noStock");
                    this.drawCenteredString(this.fontRendererObj, msg, centerX, centerY - 30, 0xAAAAAA);
                } else {
                    String nameLine = this.fontRendererObj.trimStringToWidth(
                            item.displayName() + " (" + (this.controller.selectedTypeIndex() + 1) + "/" + this.controller.stockItems().size() + ")", 168);
                    String stockLine = I18n.format("ias.ravealts.buy.stockLine", item.type(), item.count());
                    this.drawCenteredString(this.fontRendererObj, nameLine, centerX, centerY - 48, 0xFFFFAA);
                    this.drawCenteredString(this.fontRendererObj,
                            (item.count() > 0 ? EnumChatFormatting.GREEN : EnumChatFormatting.RED) + stockLine,
                            centerX, centerY - 26, 0xFFFFFF);
                    this.drawCenteredString(this.fontRendererObj,
                            this.fontRendererObj.trimStringToWidth(
                                    I18n.format("ias.ravealts.buy.qty", this.controller.purchaseQty(), RaveAltsClient.MAX_PURCHASE_AMOUNT), 92),
                            centerX, centerY + 10, 0xFFFFFF);
                }
                if (this.controller.isPollingValidation()) {
                    this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.buy.pollingNote"), centerX, centerY + 24, 0xAAAAAA);
                }
            }
        } else if (this.mode == MODE_DELIVERY) {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.title"), centerX, centerY - 76, 0xFFFFFF);
            RaveAltsPurchaseResult last = this.controller.lastPurchase();
            if (last != null) {
                String hdr = I18n.format("ias.ravealts.delivery.header", RaveAltsClient.formatAccountType(last.accountType()), last.accounts().size());
                this.drawCenteredString(this.fontRendererObj, EnumChatFormatting.YELLOW + hdr, centerX, centerY - 60, 0xFFFFFF);
                String cost = last.refunded() > 0.0
                        ? I18n.format("ias.ravealts.delivery.costRefunded", RaveAltsClient.formatCredits(last.creditsRemoved()), RaveAltsClient.formatCredits(last.refunded()))
                        : I18n.format("ias.ravealts.delivery.cost", RaveAltsClient.formatCredits(last.creditsRemoved()));
                this.drawCenteredString(this.fontRendererObj, cost, centerX, centerY - 46, 0xAAAAAA);
                int y = centerY - 30;
                List<RaveAltsAccount> accounts = last.accounts();
                int shown = Math.min(3, accounts.size());
                for (int i = 0; i < shown; i++) {
                    RaveAltsAccount acc = accounts.get(i);
                    String label = this.fontRendererObj.trimStringToWidth(
                            (i + 1) + ". " + acc.safeLabel() + " [" + acc.format().name().toLowerCase(Locale.ROOT) + "]", this.width - 60);
                    this.drawCenteredString(this.fontRendererObj, label, centerX, y, 0xDDDDDD);
                    y += 10;
                }
                if (accounts.size() > shown) {
                    this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.delivery.more", accounts.size() - shown), centerX, y, 0xAAAAAA);
                }
            }
        } else if (this.mode == MODE_HISTORY) {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.history.title"), centerX, centerY - 76, 0xFFFFFF);
            RaveAltsHistoryEntry entry = this.controller.currentHistoryEntry();
            if (entry == null) {
                String msg = this.controller.isLoading() ? I18n.format("ias.ravealts.history.loading") : I18n.format("ias.ravealts.history.empty");
                this.drawCenteredString(this.fontRendererObj, msg, centerX, centerY - 24, 0xAAAAAA);
            } else {
                String hdr = this.fontRendererObj.trimStringToWidth(
                        I18n.format("ias.ravealts.history.index",
                                this.controller.selectedHistoryIndex() + 1, this.controller.history().size(),
                                RaveAltsClient.formatAccountType(entry.accountType())), 172);
                this.drawCenteredString(this.fontRendererObj, EnumChatFormatting.YELLOW + hdr, centerX, centerY - 52, 0xFFFFFF);
                EnumChatFormatting fmt = entry.isRefunded() ? EnumChatFormatting.GOLD
                        : entry.isValidating() ? EnumChatFormatting.YELLOW : EnumChatFormatting.GREEN;
                String orderLabel = entry.orderId().isEmpty() ? "-" : entry.orderId();
                this.drawCenteredString(this.fontRendererObj, fmt + I18n.format("ias.ravealts.history.orderLine", orderLabel, entry.status()),
                        centerX, centerY - 30, 0xFFFFFF);
                String stats = entry.refunded() > 0.0
                        ? I18n.format("ias.ravealts.history.statsRefunded", entry.accounts().size(),
                                RaveAltsClient.formatCredits(entry.creditsRemoved()), RaveAltsClient.formatCredits(entry.refunded()))
                        : I18n.format("ias.ravealts.history.stats", entry.accounts().size(), RaveAltsClient.formatCredits(entry.creditsRemoved()));
                this.drawCenteredString(this.fontRendererObj, stats, centerX, centerY - 18, 0xDDDDDD);
                this.drawCenteredString(this.fontRendererObj,
                        I18n.format("ias.ravealts.history.formats", entry.importablePayloads().size(), entry.emails().size()),
                        centerX, centerY - 6, 0xAAAAAA);
            }
        } else if (this.mode == MODE_ACCOUNT_DATA) {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.data.title"), centerX, centerY - 82, 0xFFFFFF);
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.ravealts.data.cacheNote"), centerX, centerY - 70, 0xAAAAAA);
            if (this.emailField != null) this.emailField.drawTextBox();
            List<String> lines = this.controller.accountDataLines();
            if (!lines.isEmpty()) {
                int y = centerY - 28;
                int start = this.controller.dataPage() * RaveAltsController.DATA_LINES_PER_PAGE;
                int end = Math.min(lines.size(), start + RaveAltsController.DATA_LINES_PER_PAGE);
                for (int i = start; i < end; i++) {
                    String line = this.fontRendererObj.trimStringToWidth(lines.get(i), this.width - 60);
                    this.drawCenteredString(this.fontRendererObj, line, centerX, y, 0xE0E8FF);
                    y += 10;
                }
                if (this.controller.totalDataPages() > 1) {
                    this.drawCenteredString(this.fontRendererObj, (this.controller.dataPage() + 1) + "/" + this.controller.totalDataPages(),
                            centerX, centerY + 26, 0xAAAAAA);
                }
            }
        }

        if (this.statusText != null && !this.statusText.isEmpty()) {
            String statusLine = this.fontRendererObj.trimStringToWidth(this.statusText, this.width - 40);
            this.drawCenteredString(this.fontRendererObj, statusLine, centerX, this.height - 24, this.statusColor);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
