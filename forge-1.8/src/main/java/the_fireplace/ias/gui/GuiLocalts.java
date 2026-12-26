package the_fireplace.ias.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;
import ru.vidtu.ias.auth.localts.LocaltsController;
import ru.vidtu.ias.auth.localts.LocaltsMe;
import ru.vidtu.ias.auth.localts.LocaltsProduct;
import ru.vidtu.ias.auth.provider.ProviderStatus;
import ru.vidtu.ias.config.IASConfig;
import the_fireplace.ias.tools.BrowserTools;

import java.io.IOException;
import java.util.List;

/**
 * In-game Localts Store screen for Minecraft 1.8.9 (Forge).
 * Thin UI shell backed by {@link LocaltsController}.
 */
public class GuiLocalts extends GuiScreen implements LocaltsController.Host {
    private final GuiScreen parent;
    private final LocaltsController controller;
    private boolean editingKey;
    private boolean buyingMode;
    private boolean confirmingPurchase;
    private boolean initialRefreshTriggered;

    private GuiTextField apiKeyField;
    private String draftApiKey;
    private String statusText = "";
    private int statusColor = 0xFFFFFF;

    public GuiLocalts(GuiScreen parent) {
        this.parent = parent;
        this.controller = new LocaltsController(this);
        this.draftApiKey = IASConfig.localtsApiKey != null ? IASConfig.localtsApiKey : "";
        this.editingKey = !this.controller.hasApiKey();
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;
        boolean busy = this.controller.isLoading() || this.controller.isPurchasing();

        if (this.editingKey) {
            this.apiKeyField = new GuiTextField(0, this.fontRendererObj, centerX - 100, centerY - 25, 200, 20);
            this.apiKeyField.setMaxStringLength(256);
            this.apiKeyField.setFocused(true);
            this.apiKeyField.setText(this.draftApiKey);

            this.buttonList.add(new GuiButton(1, centerX - 100, centerY + 2, 98, 20, I18n.format("ias.localts.connect")));
            this.buttonList.add(new GuiButton(2, centerX + 2, centerY + 2, 98, 20, I18n.format("ias.localts.getKey")));
            this.buttonList.add(new GuiButton(3, centerX - 50, centerY + 28, 100, 20, I18n.format("gui.cancel")));
        } else if (this.buyingMode) {
            this.apiKeyField = null;
            if (this.confirmingPurchase) {
                GuiButton buyBtn = new GuiButton(26, centerX - 80, centerY + 32, 160, 20,
                        I18n.format("ias.localts.buy.confirm.button"));
                buyBtn.enabled = this.controller.canPurchaseSelected() && !busy;
                this.buttonList.add(buyBtn);
                this.buttonList.add(new GuiButton(27, centerX - 50, centerY + 58, 100, 20, I18n.format("gui.cancel")));
            } else {
                int prodY = centerY - 50;
                this.buttonList.add(new GuiButton(20, centerX - 110, prodY, 20, 20, "<"));
                this.buttonList.add(new GuiButton(21, centerX + 90, prodY, 20, 20, ">"));

                int qtyY = centerY + 2;
                this.buttonList.add(new GuiButton(22, centerX - 45, qtyY, 20, 20, "-"));
                this.buttonList.add(new GuiButton(23, centerX + 25, qtyY, 20, 20, "+"));

                GuiButton buyBtn = new GuiButton(24, centerX - 80, centerY + 32, 160, 20,
                        I18n.format("ias.localts.buy.confirm"));
                buyBtn.enabled = this.controller.canPurchaseSelected() && !busy;
                this.buttonList.add(buyBtn);

                this.buttonList.add(new GuiButton(25, centerX - 50, centerY + 58, 100, 20, I18n.format("gui.back")));
            }
        } else {
            this.apiKeyField = null;
            int btnW = 160;

            GuiButton buyAltsBtn = new GuiButton(10, centerX - btnW / 2, centerY - 24, btnW, 20, I18n.format("ias.localts.buy"));
            buyAltsBtn.enabled = !this.controller.isLoading();
            this.buttonList.add(buyAltsBtn);

            int importableCount = this.controller.importableAccounts().size();
            GuiButton importBtn = new GuiButton(11, centerX - btnW / 2, centerY, btnW, 20,
                    I18n.format("ias.localts.importAccounts", importableCount));
            importBtn.enabled = importableCount > 0 && !this.controller.isLoading();
            this.buttonList.add(importBtn);

            int rowY = centerY + 26;
            GuiButton refreshBtn = new GuiButton(12, centerX - 98, rowY, 62, 20, I18n.format("ias.localts.refresh"));
            refreshBtn.enabled = !busy;
            this.buttonList.add(refreshBtn);
            this.buttonList.add(new GuiButton(13, centerX - 32, rowY, 64, 20, I18n.format("ias.localts.store")));
            this.buttonList.add(new GuiButton(14, centerX + 36, rowY, 62, 20, I18n.format("ias.localts.keyBtn")));
            this.buttonList.add(new GuiButton(15, centerX - 50, centerY + 50, 100, 20, I18n.format("gui.back")));

            if (!this.initialRefreshTriggered && this.controller.user() == null && !this.controller.isLoading()) {
                this.initialRefreshTriggered = true;
                this.controller.refreshData();
            }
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
        if (this.editingKey && this.apiKeyField != null) {
            this.apiKeyField.textboxKeyTyped(typedChar, keyCode);
            this.draftApiKey = this.apiKeyField.getText();
            if (keyCode == Keyboard.KEY_RETURN) {
                saveApiKey();
                return;
            }
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (this.confirmingPurchase) {
                this.confirmingPurchase = false;
                initGui();
                return;
            }
            if (this.buyingMode) {
                this.buyingMode = false;
                initGui();
                return;
            }
            if (this.editingKey && this.controller.hasApiKey()) {
                this.editingKey = false;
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
        if (this.editingKey && this.apiKeyField != null) {
            this.apiKeyField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void updateScreen() {
        if (this.editingKey && this.apiKeyField != null) {
            this.apiKeyField.updateCursorCounter();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (!button.enabled) return;

        if (button.id == 1) {
            saveApiKey();
        } else if (button.id == 2) {
            BrowserTools.openUrl("https://localts.store/user/settings#api-keys");
        } else if (button.id == 3) {
            if (this.controller.hasApiKey()) {
                this.editingKey = false;
                initGui();
            } else {
                this.mc.displayGuiScreen(this.parent);
            }
        } else if (button.id == 10) {
            this.buyingMode = true;
            this.confirmingPurchase = false;
            this.controller.resetQty();
            initGui();
            this.controller.fetchProducts(false);
        } else if (button.id == 11) {
            this.controller.importPackagedAccounts();
        } else if (button.id == 12) {
            this.controller.refreshData();
        } else if (button.id == 13) {
            BrowserTools.openUrl("https://localts.store/store");
        } else if (button.id == 14) {
            this.draftApiKey = IASConfig.localtsApiKey != null ? IASConfig.localtsApiKey : "";
            this.editingKey = true;
            initGui();
        } else if (button.id == 15) {
            this.mc.displayGuiScreen(this.parent);
        } else if (button.id == 20) {
            if (this.controller.prevProduct()) initGui();
        } else if (button.id == 21) {
            if (this.controller.nextProduct()) initGui();
        } else if (button.id == 22) {
            if (this.controller.decrementQty()) initGui();
        } else if (button.id == 23) {
            if (this.controller.incrementQty()) initGui();
        } else if (button.id == 24) {
            this.confirmingPurchase = true;
            initGui();
        } else if (button.id == 25) {
            this.buyingMode = false;
            this.confirmingPurchase = false;
            initGui();
        } else if (button.id == 26) {
            this.confirmingPurchase = false;
            this.controller.executePurchase();
        } else if (button.id == 27) {
            this.confirmingPurchase = false;
            initGui();
        }
    }

    private void saveApiKey() {
        if (this.apiKeyField == null) return;
        String key = this.apiKeyField.getText().trim();
        if (key.isEmpty()) {
            this.controller.setStatus(ProviderStatus.translatable(ProviderStatus.Tone.ERROR, "ias.error.localts.missingKey"));
            return;
        }
        IASConfig.localtsApiKey = key;
        IASConfig.save(this.mc.mcDataDir);
        this.editingKey = false;
        this.initialRefreshTriggered = true;
        this.controller.resetForNewApiKey();
        initGui();
        this.controller.refreshData();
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
        return IASConfig.localtsApiKey;
    }

    @Override
    public String formatStatusText(ProviderStatus status) {
        return GuiProviders.formatStatus(status);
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
    public void onExitBuyingMode() {
        this.buyingMode = false;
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
        LocaltsMe user = this.controller.user();

        if (this.editingKey) {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.title"), centerX, centerY - 60, 0xFFFFFF);
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.key"), centerX, centerY - 40, 0xAAAAAA);
            if (this.apiKeyField != null) {
                this.apiKeyField.drawTextBox();
            }
        } else if (this.buyingMode) {
            String balanceStr = user != null ? String.valueOf(user.balance()) : "---";
            LocaltsProduct prod = this.controller.selectedProduct();
            int qty = this.controller.purchaseQty();

            if (this.confirmingPurchase) {
                this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.buy.confirm.title"),
                        centerX, centerY - 64, 0xFFFFFF);
                if (prod != null) {
                    long totalCost = (long) prod.priceInCredits() * qty;
                    String prompt = I18n.format("ias.localts.buy.confirm.prompt", qty, prod.name(), totalCost, balanceStr);
                    this.drawWrappedCentered(prompt, centerX, centerY - 40, 0xFFFFFF);
                }
            } else {
                this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.buy.title"),
                        centerX, centerY - 64, 0xFFFFFF);

                if (prod == null) {
                    String msg = this.controller.isLoading() ? I18n.format("ias.localts.loading") : I18n.format("ias.localts.buy.noProducts");
                    this.drawCenteredString(this.fontRendererObj, msg, centerX, centerY - 30, 0xAAAAAA);
                } else {
                    String stockStr = prod.stock() >= 0 ? String.valueOf(prod.stock()) : "∞";
                    String nameLine = this.fontRendererObj.trimStringToWidth(prod.name(), 150);
                    String priceLine = this.fontRendererObj.trimStringToWidth(I18n.format("ias.localts.buy.price", prod.priceInCredits(), stockStr), 220);
                    this.drawCenteredString(this.fontRendererObj, nameLine, centerX, centerY - 48, 0xFFFFAA);
                    this.drawCenteredString(this.fontRendererObj, priceLine, centerX, centerY - 28, 0xFFFFAA);
                    this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.buy.qty", qty), centerX, centerY + 8, 0xFFFFFF);

                    long totalCost = (long) prod.priceInCredits() * qty;
                    boolean affordable = user != null && user.balance() >= totalCost;
                    String totalLine = I18n.format("ias.localts.buy.total", totalCost, balanceStr);
                    this.drawCenteredString(this.fontRendererObj,
                            (affordable ? EnumChatFormatting.YELLOW : EnumChatFormatting.RED) + totalLine,
                            centerX, centerY + 20, 0xFFFFFF);
                }
            }
        } else {
            this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.title"), centerX, centerY - 64, 0xFFFFFF);
            if (user != null) {
                String userHeader = this.fontRendererObj.trimStringToWidth(
                        I18n.format("ias.localts.connected", user.username(), user.balance()), this.width - 40);
                this.drawCenteredString(this.fontRendererObj, EnumChatFormatting.GREEN + userHeader, centerX, centerY - 48, 0xFFFFFF);
            } else if (this.controller.isLoading()) {
                this.drawCenteredString(this.fontRendererObj, I18n.format("ias.localts.connecting"), centerX, centerY - 48, 0xFFFF55);
            }
        }

        if (this.statusText != null && !this.statusText.isEmpty()) {
            String statusLine = this.fontRendererObj.trimStringToWidth(this.statusText, this.width - 40);
            this.drawCenteredString(this.fontRendererObj, statusLine, centerX, this.height - 24, this.statusColor);
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
