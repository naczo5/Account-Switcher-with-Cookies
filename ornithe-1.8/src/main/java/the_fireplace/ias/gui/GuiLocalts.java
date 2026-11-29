package the_fireplace.ias.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.locale.I18n;
import net.minecraft.text.Formatting;
import org.lwjgl.Sys;
import org.lwjgl.input.Keyboard;
import ru.vidtu.ias.auth.localts.LocaltsClient;
import ru.vidtu.ias.auth.localts.LocaltsException;
import ru.vidtu.ias.auth.localts.LocaltsMe;
import ru.vidtu.ias.auth.localts.LocaltsOrder;
import ru.vidtu.ias.auth.localts.LocaltsOrderSummary;
import ru.vidtu.ias.auth.localts.LocaltsProduct;
import ru.vidtu.ias.auth.localts.LocaltsPurchaseResult;
import ru.vidtu.ias.config.IASConfig;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * In-game Localts Store and account importing interface for Minecraft 1.8.9.
 * Allows viewing balance, purchasing alts in-game, and importing purchased accounts into IAS.
 */
public class GuiLocalts extends Screen {
    private final Screen parent;
    private boolean editingKey;
    private boolean buyingMode;
    private boolean loading;
    private boolean importing;
    private boolean purchasing;
    private boolean confirmingPurchase;
    private boolean initialRefreshTriggered;
    private volatile boolean closed;

    private TextFieldWidget apiKeyField;
    private String statusText = "";
    private int statusColor = 0xFFFFFF;

    private LocaltsMe user;
    private final List<String> packagedAccounts = new ArrayList<String>();
    private int packagedOrdersCount;

    // Delivered accounts that arrived while this screen was closed or a world was
    // loaded. Static so a later GuiLocalts can still import them from the menu.
    // Only touched from the client thread.
    private static final List<String> deferredDeliveries = new ArrayList<String>();

    // Buying mode state
    private final List<LocaltsProduct> products = new ArrayList<LocaltsProduct>();
    private int selectedProductIndex = 0;
    private int purchaseQty = 1;

    public GuiLocalts(Screen parent) {
        this.parent = parent;
        this.editingKey = IASConfig.localtsApiKey == null || IASConfig.localtsApiKey.trim().isEmpty();
    }

    @Override
    public void init() {
        Keyboard.enableRepeatEvents(true);
        this.buttons.clear();

        int centerX = this.width / 2;
        int centerY = this.height / 2;

        if (this.editingKey) {
            this.apiKeyField = new TextFieldWidget(0, this.textRenderer, centerX - 100, centerY - 25, 200, 20);
            this.apiKeyField.setMaxLength(256);
            this.apiKeyField.setFocused(true);
            if (IASConfig.localtsApiKey != null && !IASConfig.localtsApiKey.isEmpty()) {
                this.apiKeyField.setText(IASConfig.localtsApiKey);
            }

            this.buttons.add(new ButtonWidget(1, centerX - 100, centerY + 2, 98, 20, I18n.translate("ias.localts.connect")));
            this.buttons.add(new ButtonWidget(2, centerX + 2, centerY + 2, 98, 20, I18n.translate("ias.localts.getKey")));
            this.buttons.add(new ButtonWidget(3, centerX - 50, centerY + 28, 100, 20, I18n.translate("gui.cancel")));
        } else if (this.buyingMode) {
            this.apiKeyField = null;

            if (this.confirmingPurchase) {
                ButtonWidget buyBtn = new ButtonWidget(26, centerX - 80, centerY + 32, 160, 20,
                        I18n.translate("ias.localts.buy.confirm.button"));
                boolean canBuy = canPurchaseSelected();
                buyBtn.active = canBuy && !this.loading && !this.purchasing;
                this.buttons.add(buyBtn);
                this.buttons.add(new ButtonWidget(27, centerX - 50, centerY + 58, 100, 20, I18n.translate("gui.cancel")));
            } else {
                int prodY = centerY - 50;
                this.buttons.add(new ButtonWidget(20, centerX - 110, prodY, 20, 20, "<"));
                this.buttons.add(new ButtonWidget(21, centerX + 90, prodY, 20, 20, ">"));

                int qtyY = centerY + 2;
                this.buttons.add(new ButtonWidget(22, centerX - 45, qtyY, 20, 20, "-"));
                this.buttons.add(new ButtonWidget(23, centerX + 25, qtyY, 20, 20, "+"));

                ButtonWidget buyBtn = new ButtonWidget(24, centerX - 80, centerY + 32, 160, 20,
                        I18n.translate("ias.localts.buy.confirm"));
                boolean canBuy = canPurchaseSelected();
                buyBtn.active = canBuy && !this.loading && !this.purchasing;
                this.buttons.add(buyBtn);

                this.buttons.add(new ButtonWidget(25, centerX - 50, centerY + 58, 100, 20, I18n.translate("gui.back")));
            }
        } else {
            this.apiKeyField = null;

            int btnW = 160;
            // Buy Alts button
            ButtonWidget buyAltsBtn = new ButtonWidget(10, centerX - btnW / 2, centerY - 24, btnW, 20, I18n.translate("ias.localts.buy"));
            buyAltsBtn.active = !this.loading && !this.importing;
            this.buttons.add(buyAltsBtn);

            // Import Accounts button
            int importableCount = importableAccounts().size();
            String importLabel = I18n.translate("ias.localts.importAccounts", importableCount);
            ButtonWidget importBtn = new ButtonWidget(11, centerX - btnW / 2, centerY, btnW, 20, importLabel);
            importBtn.active = importableCount > 0 && !this.loading && !this.importing;
            this.buttons.add(importBtn);

            // Row with Refresh, Store, Key
            int rowY = centerY + 26;
            ButtonWidget refreshBtn = new ButtonWidget(12, centerX - 98, rowY, 62, 20, I18n.translate("ias.localts.refresh"));
            refreshBtn.active = !this.loading && !this.purchasing && !this.importing;
            this.buttons.add(refreshBtn);
            this.buttons.add(new ButtonWidget(13, centerX - 32, rowY, 64, 20, I18n.translate("ias.localts.store")));
            this.buttons.add(new ButtonWidget(14, centerX + 36, rowY, 62, 20, I18n.translate("ias.localts.keyBtn")));

            // Back button
            this.buttons.add(new ButtonWidget(15, centerX - 50, centerY + 50, 100, 20, I18n.translate("gui.back")));

            if (!this.initialRefreshTriggered && this.user == null && !this.loading) {
                this.initialRefreshTriggered = true;
                refreshData();
            }
        }
    }

    private boolean canPurchaseSelected() {
        if (this.products.isEmpty() || this.selectedProductIndex >= this.products.size()) return false;
        LocaltsProduct prod = this.products.get(this.selectedProductIndex);
        if (prod.stock() >= 0 && prod.stock() < this.purchaseQty) return false;
        if (this.purchaseQty < 1) return false;
        if (this.user == null) return false;
        long totalCost = (long) prod.priceInCredits() * this.purchaseQty;
        return this.user.balance() >= totalCost;
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
        this.closed = true;
        super.removed();
    }

    @Override
    protected void keyPressed(char typedChar, int keyCode) {
        if (this.editingKey && this.apiKeyField != null) {
            this.apiKeyField.keyPressed(typedChar, keyCode);
            if (keyCode == Keyboard.KEY_RETURN) {
                saveApiKey();
                return;
            }
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (this.confirmingPurchase) {
                this.confirmingPurchase = false;
                init();
                return;
            }
            if (this.buyingMode) {
                this.buyingMode = false;
                init();
                return;
            }
            if (this.editingKey && IASConfig.localtsApiKey != null && !IASConfig.localtsApiKey.isEmpty()) {
                this.editingKey = false;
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
        if (this.editingKey && this.apiKeyField != null) {
            this.apiKeyField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void tick() {
        if (this.editingKey && this.apiKeyField != null) {
            this.apiKeyField.tick();
        }
    }

    @Override
    protected void buttonClicked(ButtonWidget button) {
        if (!button.active) return;

        if (button.id == 1) { // Connect
            saveApiKey();
        } else if (button.id == 2) { // Get API Key
            openUrl("https://localts.store/user/settings#api-keys");
        } else if (button.id == 3) { // Cancel
            if (IASConfig.localtsApiKey != null && !IASConfig.localtsApiKey.isEmpty()) {
                this.editingKey = false;
                init();
            } else {
                this.minecraft.openScreen(this.parent);
            }
        } else if (button.id == 10) { // Buy Alts
            this.buyingMode = true;
            this.confirmingPurchase = false;
            this.purchaseQty = 1;
            init();
            // Always re-fetch on entry so stale stock values cannot enable a purchase
            // that the server will reject as out of stock.
            fetchProducts(false);
        } else if (button.id == 11) { // Import Accounts
            importPackagedAccounts();
        } else if (button.id == 12) { // Refresh
            refreshData();
        } else if (button.id == 13) { // Store (open browser)
            openUrl("https://localts.store/store");
        } else if (button.id == 14) { // Edit API Key
            this.editingKey = true;
            init();
        } else if (button.id == 15) { // Back
            this.minecraft.openScreen(this.parent);
        } else if (button.id == 20) { // Prev product
            if (!this.products.isEmpty()) {
                this.selectedProductIndex = (this.selectedProductIndex - 1 + this.products.size()) % this.products.size();
                this.purchaseQty = 1;
                init();
            }
        } else if (button.id == 21) { // Next product
            if (!this.products.isEmpty()) {
                this.selectedProductIndex = (this.selectedProductIndex + 1) % this.products.size();
                this.purchaseQty = 1;
                init();
            }
        } else if (button.id == 22) { // Qty -
            if (this.purchaseQty > 1) {
                this.purchaseQty--;
                init();
            }
        } else if (button.id == 23) { // Qty +
            if (!this.products.isEmpty() && this.selectedProductIndex < this.products.size()) {
                LocaltsProduct prod = this.products.get(this.selectedProductIndex);
                if (prod.stock() < 0 || this.purchaseQty < prod.stock()) {
                    this.purchaseQty++;
                    init();
                }
            }
        } else if (button.id == 24) { // Ask for confirmation before buying
            this.confirmingPurchase = true;
            init();
        } else if (button.id == 25) { // Back from buy
            this.buyingMode = false;
            this.confirmingPurchase = false;
            init();
        } else if (button.id == 26) { // Confirm purchase
            executePurchase();
        } else if (button.id == 27) { // Cancel purchase confirmation
            this.confirmingPurchase = false;
            init();
        }
    }

    private void saveApiKey() {
        if (this.apiKeyField == null) return;
        String key = this.apiKeyField.getText().trim();
        if (key.isEmpty()) {
            this.statusText = I18n.translate("ias.error.localts.missingKey");
            this.statusColor = 0xFF5555;
            return;
        }
        IASConfig.localtsApiKey = key;
        IASConfig.save(this.minecraft.gameDir);
        this.editingKey = false;
        this.user = null;
        this.packagedAccounts.clear();
        this.packagedOrdersCount = 0;
        this.statusText = I18n.translate("ias.localts.connecting");
        this.statusColor = 0xFFFF55;
        init();
        refreshData();
    }

    private void refreshData() {
        if (this.loading || this.purchasing || this.importing || IASConfig.localtsApiKey == null || IASConfig.localtsApiKey.trim().isEmpty()) return;
        this.loading = true;
        this.statusText = I18n.translate("ias.localts.loading");
        this.statusColor = 0xFFFF55;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    LocaltsClient client = new LocaltsClient(IASConfig.localtsApiKey);
                    final LocaltsMe me = client.getMe();
                    final List<LocaltsProduct> prods = client.getProducts();

                    List<LocaltsOrderSummary> orders = client.listAllOrders();
                    final List<String> accounts = new ArrayList<String>();
                    int pkgOrders = 0;
                    int skippedOrders = 0;

                    for (LocaltsOrderSummary summary : orders) {
                        if (closed) return;
                        try {
                            LocaltsOrder order = client.getOrder(summary.id());
                            if (order.hasPackagedItems()) {
                                List<String> extracted = LocaltsClient.extractOrderAccounts(order);
                                if (!extracted.isEmpty()) {
                                    accounts.addAll(extracted);
                                    pkgOrders++;
                                }
                            }
                        } catch (Throwable t) {
                            skippedOrders++;
                            System.err.println("IAS: Unable to load Localts order " + summary.id() + ": " + t);
                        }
                    }

                    final int finalPkgOrders = pkgOrders;
                    final int finalSkippedOrders = skippedOrders;
                    Minecraft.getInstance().executeTask(new Runnable() {
                        @Override
                        public void run() {
                            if (closed) return;
                            user = me;
                            products.clear();
                            products.addAll(prods);
                            packagedAccounts.clear();
                            packagedAccounts.addAll(accounts);
                            packagedOrdersCount = finalPkgOrders;
                            loading = false;
                            if (finalSkippedOrders > 0) {
                                statusText = I18n.translate("ias.localts.ready.partial", packagedAccounts.size(), packagedOrdersCount, finalSkippedOrders);
                                statusColor = 0xFFFF55;
                            } else {
                                statusText = I18n.translate("ias.localts.ready", packagedAccounts.size(), packagedOrdersCount);
                                statusColor = 0x55FF55;
                            }
                            init();
                        }
                    });
                } catch (final Throwable t) {
                    Minecraft.getInstance().executeTask(new Runnable() {
                        @Override
                        public void run() {
                            if (closed) return;
                            loading = false;
                            statusText = formatError(t);
                            statusColor = 0xFF5555;
                            init();
                        }
                    });
                }
            }
        }, "IAS-Localts-Refresh").start();
    }

    private void fetchProducts(final boolean preserveStatus) {
        if (this.loading || this.purchasing) return;
        this.loading = true;
        if (!preserveStatus) {
            this.statusText = I18n.translate("ias.localts.loading");
            this.statusColor = 0xFFFF55;
        }
        init();

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    LocaltsClient client = new LocaltsClient(IASConfig.localtsApiKey);
                    final List<LocaltsProduct> prods = client.getProducts();
                    LocaltsMe updatedMe = null;
                    try {
                        updatedMe = client.getMe();
                    } catch (Throwable ignored) {
                    }
                    final LocaltsMe finalMe = updatedMe;
                    Minecraft.getInstance().executeTask(new Runnable() {
                        @Override
                        public void run() {
                            if (closed) return;
                            products.clear();
                            products.addAll(prods);
                            if (finalMe != null) {
                                user = finalMe;
                            }
                            clampSelection();
                            loading = false;
                            if (!preserveStatus) {
                                statusText = "";
                            }
                            init();
                        }
                    });
                } catch (final Throwable t) {
                    Minecraft.getInstance().executeTask(new Runnable() {
                        @Override
                        public void run() {
                            if (closed) return;
                            loading = false;
                            if (!preserveStatus) {
                                statusText = formatError(t);
                                statusColor = 0xFF5555;
                            }
                            init();
                        }
                    });
                }
            }
        }, "IAS-Localts-Products").start();
    }

    private void clampSelection() {
        if (this.products.isEmpty()) {
            this.selectedProductIndex = 0;
            this.purchaseQty = 1;
            return;
        }
        if (this.selectedProductIndex < 0 || this.selectedProductIndex >= this.products.size()) {
            this.selectedProductIndex = 0;
        }
        LocaltsProduct prod = this.products.get(this.selectedProductIndex);
        if (prod.stock() == 0) {
            this.purchaseQty = 1;
        } else if (prod.stock() > 0 && this.purchaseQty > prod.stock()) {
            this.purchaseQty = prod.stock();
        }
        if (this.purchaseQty < 1) {
            this.purchaseQty = 1;
        }
    }

    private void executePurchase() {
        if (this.loading || !canPurchaseSelected() || this.purchasing || this.importing) return;
        final LocaltsProduct prod = this.products.get(this.selectedProductIndex);
        final int qty = this.purchaseQty;

        this.purchasing = true;
        this.confirmingPurchase = false;
        this.statusText = I18n.translate("ias.localts.buy.purchasing");
        this.statusColor = 0xFFFF55;
        init();

        new Thread(new Runnable() {
            @Override
            public void run() {
                LocaltsPurchaseResult purchaseResult = null;
                try {
                    LocaltsClient client = new LocaltsClient(IASConfig.localtsApiKey);
                    purchaseResult = client.purchase(prod.id(), qty);
                    LocaltsOrder order = client.getOrder(purchaseResult.orderId());
                    final List<String> rawAccounts = LocaltsClient.extractOrderAccounts(order);

                    LocaltsMe updatedMe = null;
                    try {
                        updatedMe = client.getMe();
                    } catch (Throwable ignored) {
                    }
                    final LocaltsMe finalMe = updatedMe;

                    Minecraft.getInstance().executeTask(new Runnable() {
                        @Override
                        public void run() {
                            purchasing = false;
                            if (finalMe != null) {
                                user = finalMe;
                            }
                            // Credits are already spent, so never drop the delivery: hand it to the
                            // importer when this screen can legally replace itself, otherwise keep it
                            // for the Localts menu instead of opening a screen over a loaded world.
                            if (!rawAccounts.isEmpty()) {
                                buyingMode = false;
                                if (canOpenImporter()) {
                                    openPayloadImport(rawAccounts);
                                    return;
                                }
                                deferredDeliveries.addAll(rawAccounts);
                                System.err.println("IAS: Localts delivered " + rawAccounts.size()
                                        + " account(s) outside the store screen; use Import Accounts in the Localts menu.");
                                if (!closed) {
                                    init();
                                }
                                return;
                            }
                            if (closed) {
                                System.err.println("IAS: Localts purchase finished without delivered accounts after the screen closed.");
                                return;
                            }
                            buyingMode = false;
                            statusText = I18n.translate("ias.localts.buy.pending");
                            statusColor = 0xFFAA00;
                            init();
                            fetchProducts(true);
                        }
                    });
                } catch (final Throwable t) {
                    final LocaltsPurchaseResult res = purchaseResult;
                    Minecraft.getInstance().executeTask(new Runnable() {
                        @Override
                        public void run() {
                            purchasing = false;
                            if (closed) {
                                System.err.println("IAS: Localts purchase failed after the screen closed: " + formatError(t));
                                return;
                            }
                            if (res != null && res.orderId() != null && !res.orderId().isEmpty()) {
                                statusText = "Order " + res.orderId() + " created, delivery failed: " + formatError(t) + ". Click Refresh to retrieve.";
                                statusColor = 0xFFAA00;
                            } else {
                                statusText = formatError(t);
                                statusColor = 0xFF5555;
                            }
                            init();
                            // Refresh stock/balance right away, especially after an out-of-stock
                            // rejection, so the buy screen reflects reality without leaving it.
                            fetchProducts(true);
                        }
                    });
                }
            }
        }, "IAS-Localts-Purchase").start();
    }

    private void importPackagedAccounts() {
        List<String> payloads = importableAccounts();
        if (payloads.isEmpty() || this.importing || this.purchasing) return;
        openPayloadImport(payloads);
        // The importer owns these payloads now; offering them again would re-import
        // the same accounts for the rest of the session.
        deferredDeliveries.removeAll(payloads);
    }

    /**
     * Payloads the store menu can hand to the importer: accounts packaged by the
     * server plus deliveries that arrived while the player was elsewhere.
     *
     * @return Combined payloads without duplicates
     */
    private List<String> importableAccounts() {
        List<String> combined = new ArrayList<String>(this.packagedAccounts);
        for (String payload : deferredDeliveries) {
            if (!combined.contains(payload)) {
                combined.add(payload);
            }
        }
        return combined;
    }

    /**
     * @return true when this screen may hand a delivery to the importer
     */
    private boolean canOpenImporter() {
        Minecraft mc = Minecraft.getInstance();
        return !this.closed && mc.screen == this && mc.player == null;
    }

    /**
     * Hands purchased or packaged payloads to the cookie importer so failures,
     * rate-limit retries, and the scrollable failure list stay visible.
     *
     * @param payloads Raw token or cookie texts
     */
    private void openPayloadImport(List<String> payloads) {
        GuiCookieImport screen = new GuiCookieImport(this.parent, true);
        this.minecraft.openScreen(screen);
        screen.beginPayloads(payloads);
    }

    private static String formatError(Throwable t) {
        if (t == null) return "Unknown error";
        if (t instanceof LocaltsException) {
            LocaltsException le = (LocaltsException) t;
            if (le.translationKey() != null && !le.translationKey().isEmpty()) {
                try {
                    return I18n.translate(le.translationKey(), le.args());
                } catch (Throwable ignored) {
                }
            }
        }
        String msg = t.getMessage();
        return (msg != null && !msg.isEmpty()) ? msg : t.toString();
    }

    private static void openUrl(String url) {
        try {
            Sys.openURL(url);
        } catch (Throwable t) {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URI(url));
                }
            } catch (Throwable ignored) {
            }
        }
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

        if (this.editingKey) {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.title"), centerX, centerY - 60, 0xFFFFFF);
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.key"), centerX, centerY - 40, 0xAAAAAA);
            if (this.apiKeyField != null) {
                this.apiKeyField.render();
            }
        } else if (this.buyingMode) {
            String balanceStr = this.user != null ? String.valueOf(this.user.balance()) : "---";

            if (this.confirmingPurchase) {
                this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.buy.confirm.title"),
                        centerX, centerY - 64, 0xFFFFFF);
                if (!this.products.isEmpty() && this.selectedProductIndex < this.products.size()) {
                    LocaltsProduct prod = this.products.get(this.selectedProductIndex);
                    long totalCost = (long) prod.priceInCredits() * this.purchaseQty;
                    String prompt = I18n.translate("ias.localts.buy.confirm.prompt", this.purchaseQty,
                            prod.name(), totalCost, balanceStr);
                    this.drawWrappedCentered(prompt, centerX, centerY - 40, 0xFFFFFF);
                }
            } else {
                this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.buy.title"),
                        centerX, centerY - 64, 0xFFFFFF);

                if (this.products.isEmpty()) {
                    String msg = this.loading ? I18n.translate("ias.localts.loading") : I18n.translate("ias.localts.buy.noProducts");
                    this.drawCenteredString(this.textRenderer, msg, centerX, centerY - 30, 0xAAAAAA);
                } else if (this.selectedProductIndex < this.products.size()) {
                    LocaltsProduct prod = this.products.get(this.selectedProductIndex);

                    String stockStr = prod.stock() >= 0 ? String.valueOf(prod.stock()) : "∞";
                    String nameLine = this.textRenderer.trim(prod.name(), 150);
                    String priceLine = this.textRenderer.trim(I18n.translate("ias.localts.buy.price", prod.priceInCredits(), stockStr), 220);
                    this.drawCenteredString(this.textRenderer, nameLine, centerX, centerY - 48, 0xFFFFAA);
                    this.drawCenteredString(this.textRenderer, priceLine, centerX, centerY - 28, 0xFFFFAA);

                    this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.buy.qty", this.purchaseQty), centerX, centerY + 8, 0xFFFFFF);

                    long totalCost = (long) prod.priceInCredits() * this.purchaseQty;
                    boolean affordable = this.user != null && this.user.balance() >= totalCost;
                    String totalLine = I18n.translate("ias.localts.buy.total", totalCost, balanceStr);
                    this.drawCenteredString(this.textRenderer, (affordable ? Formatting.YELLOW : Formatting.RED) + totalLine, centerX, centerY + 20, 0xFFFFFF);
                }
            }
        } else {
            this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.title"), centerX, centerY - 64, 0xFFFFFF);

            if (this.user != null) {
                String userHeader = this.textRenderer.trim(I18n.translate("ias.localts.connected", this.user.username(), this.user.balance()), this.width - 40);
                this.drawCenteredString(this.textRenderer, Formatting.GREEN + userHeader, centerX, centerY - 48, 0xFFFFFF);
            } else if (this.loading) {
                this.drawCenteredString(this.textRenderer, I18n.translate("ias.localts.connecting"), centerX, centerY - 48, 0xFFFF55);
            }
        }

        if (this.statusText != null && !this.statusText.isEmpty()) {
            String statusLine = this.textRenderer.trim(this.statusText, this.width - 40);
            this.drawCenteredString(this.textRenderer, statusLine, centerX, this.height - 24, this.statusColor);
        }

        super.render(mouseX, mouseY, partialTicks);
    }
}
