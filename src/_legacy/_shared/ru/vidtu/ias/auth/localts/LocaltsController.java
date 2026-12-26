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

package ru.vidtu.ias.auth.localts;

import ru.vidtu.ias.auth.provider.ProviderStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * Shared Minecraft-free state &amp; workflow controller for Localts screens across
 * modern Fabric, Forge 1.8.9, and Ornithe 1.8.9.
 */
public final class LocaltsController {
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "IAS-Localts");
            t.setDaemon(true);
            return t;
        }
    });

    /**
     * Delivered accounts that arrived while the store screen was closed or a world was loaded.
     * Only accessed from the client UI thread.
     */
    private static final List<String> DEFERRED_DELIVERIES = new ArrayList<String>();

    public interface Host {
        void runOnUiThread(Runnable task);

        boolean isScreenActive();

        boolean canOpenImporter();

        String apiKey();

        String formatStatusText(ProviderStatus status);

        void onStateChanged();

        void onStatusChanged(ProviderStatus status);

        void onExitBuyingMode();

        void onOpenImporter(List<String> payloads);

        void onLogWarn(String message, Throwable t);

        void onLogError(String message, Throwable t);
    }

    private final Host host;

    private boolean loading;
    private boolean purchasing;
    private volatile boolean closed;

    private ProviderStatus status = ProviderStatus.EMPTY;
    private LocaltsMe user;
    private final List<String> packagedAccounts = new ArrayList<String>();
    private int packagedOrdersCount;

    private final List<LocaltsProduct> products = new ArrayList<LocaltsProduct>();
    private int selectedProductIndex;
    private int purchaseQty = 1;

    public LocaltsController(Host host) {
        this.host = host;
    }

    public boolean hasApiKey() {
        String key = this.host.apiKey();
        return key != null && !key.trim().isEmpty();
    }

    public ProviderStatus status() {
        return this.status;
    }

    public void setStatus(ProviderStatus status) {
        this.status = status != null ? status : ProviderStatus.EMPTY;
        this.host.onStatusChanged(this.status);
    }

    public boolean isLoading() {
        return this.loading;
    }

    public boolean isPurchasing() {
        return this.purchasing;
    }

    public boolean isClosed() {
        return this.closed;
    }

    public void close() {
        this.closed = true;
    }

    public LocaltsMe user() {
        return this.user;
    }

    public List<LocaltsProduct> products() {
        return Collections.unmodifiableList(this.products);
    }

    public LocaltsProduct selectedProduct() {
        if (this.products.isEmpty() || this.selectedProductIndex < 0 || this.selectedProductIndex >= this.products.size()) {
            return null;
        }
        return this.products.get(this.selectedProductIndex);
    }

    public int purchaseQty() {
        return this.purchaseQty;
    }

    public void resetQty() {
        this.purchaseQty = 1;
    }

    public int packagedOrdersCount() {
        return this.packagedOrdersCount;
    }

    public List<String> importableAccounts() {
        List<String> combined = new ArrayList<String>(this.packagedAccounts);
        for (String payload : DEFERRED_DELIVERIES) {
            if (!combined.contains(payload)) {
                combined.add(payload);
            }
        }
        return combined;
    }

    public void importPackagedAccounts() {
        List<String> payloads = importableAccounts();
        if (payloads.isEmpty() || this.purchasing) return;
        this.host.onOpenImporter(payloads);
        DEFERRED_DELIVERIES.removeAll(payloads);
    }

    public boolean canPurchaseSelected() {
        LocaltsProduct prod = selectedProduct();
        if (prod == null || this.user == null) return false;
        if (prod.stock() >= 0 && prod.stock() < this.purchaseQty) return false;
        if (this.purchaseQty < 1) return false;
        long totalCost = (long) prod.priceInCredits() * this.purchaseQty;
        return this.user.balance() >= totalCost;
    }

    public boolean prevProduct() {
        if (this.products.isEmpty()) return false;
        this.selectedProductIndex = (this.selectedProductIndex - 1 + this.products.size()) % this.products.size();
        this.purchaseQty = 1;
        return true;
    }

    public boolean nextProduct() {
        if (this.products.isEmpty()) return false;
        this.selectedProductIndex = (this.selectedProductIndex + 1) % this.products.size();
        this.purchaseQty = 1;
        return true;
    }

    public boolean decrementQty() {
        if (this.purchaseQty <= 1) return false;
        this.purchaseQty--;
        return true;
    }

    public boolean incrementQty() {
        LocaltsProduct prod = selectedProduct();
        if (prod == null) return false;
        if (prod.stock() < 0 || this.purchaseQty < prod.stock()) {
            this.purchaseQty++;
            return true;
        }
        return false;
    }

    public void clampSelection() {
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

    public void resetForNewApiKey() {
        this.user = null;
        this.packagedAccounts.clear();
        this.packagedOrdersCount = 0;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.localts.connecting"));
    }

    public void refreshData() {
        if (this.closed || this.loading || this.purchasing || !hasApiKey()) return;
        this.loading = true;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.localts.loading"));
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    LocaltsClient client = new LocaltsClient(key);
                    final LocaltsMe me = client.getMe();
                    final List<LocaltsProduct> prods = client.getProducts();

                    List<LocaltsOrderSummary> orders = client.listAllOrders();
                    final List<String> accounts = new ArrayList<String>();
                    int packagedOrders = 0;
                    int skippedOrders = 0;

                    for (LocaltsOrderSummary summary : orders) {
                        if (closed) return;
                        try {
                            LocaltsOrder order = client.getOrder(summary.id());
                            if (order.hasPackagedItems()) {
                                List<String> extracted = LocaltsClient.extractOrderAccounts(order);
                                if (!extracted.isEmpty()) {
                                    accounts.addAll(extracted);
                                    packagedOrders++;
                                }
                            }
                        } catch (Throwable t) {
                            skippedOrders++;
                            host.onLogWarn("IAS: Unable to load Localts order " + summary.id() + ".", t);
                        }
                    }

                    final int finalPackagedOrders = packagedOrders;
                    final int finalSkippedOrders = skippedOrders;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            user = me;
                            products.clear();
                            products.addAll(prods);
                            packagedAccounts.clear();
                            packagedAccounts.addAll(accounts);
                            packagedOrdersCount = finalPackagedOrders;
                            clampSelection();
                            if (!host.isScreenActive()) return;
                            if (finalSkippedOrders > 0) {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO,
                                        "ias.localts.ready.partial", packagedAccounts.size(), packagedOrdersCount, finalSkippedOrders));
                            } else {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                                        "ias.localts.ready", packagedAccounts.size(), packagedOrdersCount));
                            }
                            host.onStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Failed to refresh Localts data.", t);
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            if (!host.isScreenActive()) return;
                            setStatus(formatError(t));
                            host.onStateChanged();
                        }
                    });
                }
            }
        });
    }

    public void fetchProducts(final boolean preserveStatus) {
        if (this.closed || this.loading || this.purchasing) return;
        this.loading = true;
        if (!preserveStatus) {
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.localts.loading"));
        }
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    LocaltsClient client = new LocaltsClient(key);
                    final List<LocaltsProduct> prods = client.getProducts();
                    LocaltsMe updatedMe = null;
                    try {
                        updatedMe = client.getMe();
                    } catch (Throwable ignored) {
                    }
                    final LocaltsMe finalMe = updatedMe;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            products.clear();
                            products.addAll(prods);
                            if (finalMe != null) {
                                user = finalMe;
                            }
                            clampSelection();
                            if (!host.isScreenActive()) return;
                            if (!preserveStatus) {
                                setStatus(ProviderStatus.EMPTY);
                            }
                            host.onStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Failed to refresh Localts products.", t);
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            if (!host.isScreenActive()) return;
                            if (!preserveStatus) {
                                setStatus(formatError(t));
                            }
                            host.onStateChanged();
                        }
                    });
                }
            }
        });
    }

    public void executePurchase() {
        if (this.loading || this.purchasing || !canPurchaseSelected()) return;
        final LocaltsProduct prod = selectedProduct();
        if (prod == null) return;
        final int qty = this.purchaseQty;

        this.purchasing = true;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.localts.buy.purchasing"));
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                LocaltsPurchaseResult purchaseResult = null;
                try {
                    LocaltsClient client = new LocaltsClient(key);
                    purchaseResult = client.purchase(prod.id(), qty);
                    LocaltsOrder order = client.getOrder(purchaseResult.orderId());
                    final List<String> rawAccounts = LocaltsClient.extractOrderAccounts(order);

                    LocaltsMe updatedMe = null;
                    try {
                        updatedMe = client.getMe();
                    } catch (Throwable ignored) {
                    }
                    final LocaltsMe finalMe = updatedMe;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            purchasing = false;
                            if (finalMe != null) {
                                user = finalMe;
                            }
                            // Credits are already spent: never drop the delivery.
                            if (!rawAccounts.isEmpty()) {
                                host.onExitBuyingMode();
                                if (host.canOpenImporter()) {
                                    host.onOpenImporter(rawAccounts);
                                    return;
                                }
                                DEFERRED_DELIVERIES.addAll(rawAccounts);
                                host.onLogWarn("IAS: Localts delivered " + rawAccounts.size()
                                        + " account(s) outside the store screen or while in-world; use Import Accounts in the Localts menu.", null);
                                if (host.isScreenActive()) {
                                    setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                                            "ias.localts.buy.deferred", rawAccounts.size()));
                                    host.onStateChanged();
                                }
                                return;
                            }
                            if (!host.isScreenActive()) {
                                host.onLogWarn("IAS: Localts purchase finished without delivered accounts after the screen closed.", null);
                                return;
                            }
                            host.onExitBuyingMode();
                            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING, "ias.localts.buy.pending"));
                            host.onStateChanged();
                            fetchProducts(true);
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Localts purchase failed.", t);
                    final LocaltsPurchaseResult res = purchaseResult;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            purchasing = false;
                            if (!host.isScreenActive()) {
                                host.onLogWarn("IAS: Localts purchase failed after the screen closed.", t);
                                return;
                            }
                            if (res != null && res.orderId() != null && !res.orderId().isEmpty()) {
                                String errMsg = host.formatStatusText(formatError(t));
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                                        "ias.localts.buy.deliveryFailed", res.orderId(), errMsg));
                            } else {
                                setStatus(formatError(t));
                            }
                            host.onStateChanged();
                            fetchProducts(true);
                        }
                    });
                }
            }
        });
    }

    public static ProviderStatus formatError(Throwable t) {
        if (t instanceof LocaltsException) {
            LocaltsException le = (LocaltsException) t;
            return ProviderStatus.fromThrowable(t, le.translationKey(), le.args());
        }
        return ProviderStatus.fromThrowable(t, null, null);
    }
}
