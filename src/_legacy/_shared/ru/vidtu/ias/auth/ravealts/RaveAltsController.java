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

package ru.vidtu.ias.auth.ravealts;

import ru.vidtu.ias.auth.provider.ProviderStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared Minecraft-free state &amp; workflow controller for RaveAlts screens across
 * modern Fabric, Forge 1.8.9, and Ornithe 1.8.9.
 */
public final class RaveAltsController {
    public static final int DATA_LINES_PER_PAGE = 5;

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "IAS-RaveAlts");
            t.setDaemon(true);
            return t;
        }
    });

    /**
     * Delivered importable accounts that arrived while the store screen was closed or a world
     * was loaded. Only accessed from the client UI thread.
     */
    private static final List<String> DEFERRED_DELIVERIES = new ArrayList<String>();

    public interface Host {
        void runOnUiThread(Runnable task);

        boolean isScreenActive();

        boolean canOpenImporter();

        String apiKey();

        void onStateChanged();

        void onStatusChanged(ProviderStatus status);

        void onOpenDelivery();

        void onOpenImporter(List<String> payloads);

        void onLogWarn(String message, Throwable t);

        void onLogError(String message, Throwable t);
    }

    private final Host host;
    private final AtomicInteger pollGeneration = new AtomicInteger();

    private boolean loading;
    private boolean purchasing;
    private boolean pollingValidation;
    private volatile boolean closed;

    private ProviderStatus status = ProviderStatus.EMPTY;
    private RaveAltsKeyInfo keyInfo;
    private RaveAltsStock stock;
    private final List<RaveAltsStockItem> stockItems = new ArrayList<RaveAltsStockItem>();
    private final List<RaveAltsHistoryEntry> history = new ArrayList<RaveAltsHistoryEntry>();
    private RaveAltsPurchaseResult lastPurchase;
    private String pendingValidationOrderId;

    private int selectedTypeIndex;
    private int purchaseQty = 1;
    private int selectedHistoryIndex;

    private final List<String> contextEmails = new ArrayList<String>();
    private int selectedEmailIndex;
    private String savedEmailInput = "";
    private RaveAltsAccountData accountData;
    private final List<String> accountDataLines = new ArrayList<String>();
    private int dataPage;

    public RaveAltsController(Host host) {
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

    public boolean isPollingValidation() {
        return this.pollingValidation;
    }

    public boolean isClosed() {
        return this.closed;
    }

    public void close() {
        this.closed = true;
        stopPolling();
    }

    public void stopPolling() {
        this.pollGeneration.incrementAndGet();
        this.pollingValidation = false;
        this.pendingValidationOrderId = null;
    }

    public RaveAltsKeyInfo keyInfo() {
        return this.keyInfo;
    }

    public RaveAltsStock stock() {
        return this.stock;
    }

    public List<RaveAltsStockItem> stockItems() {
        return Collections.unmodifiableList(this.stockItems);
    }

    public List<RaveAltsHistoryEntry> history() {
        return Collections.unmodifiableList(this.history);
    }

    public RaveAltsPurchaseResult lastPurchase() {
        return this.lastPurchase;
    }

    public String pendingValidationOrderId() {
        return this.pendingValidationOrderId;
    }

    public boolean hasPendingValidation() {
        return this.pendingValidationOrderId != null && !this.pendingValidationOrderId.isEmpty();
    }

    public int selectedTypeIndex() {
        return this.selectedTypeIndex;
    }

    public RaveAltsStockItem selectedStockItem() {
        if (this.stockItems.isEmpty() || this.selectedTypeIndex < 0 || this.selectedTypeIndex >= this.stockItems.size()) {
            return null;
        }
        return this.stockItems.get(this.selectedTypeIndex);
    }

    public int purchaseQty() {
        return this.purchaseQty;
    }

    public void resetQty() {
        this.purchaseQty = 1;
    }

    public int maxPurchasableQty() {
        RaveAltsStockItem item = selectedStockItem();
        if (item == null || item.count() <= 0) {
            return 1;
        }
        return Math.min(RaveAltsClient.MAX_PURCHASE_AMOUNT, item.count());
    }

    public boolean canPurchaseSelected() {
        if (!hasApiKey()) return false;
        RaveAltsStockItem item = selectedStockItem();
        if (item == null) return false;
        return item.count() >= this.purchaseQty
                && this.purchaseQty >= 1
                && this.purchaseQty <= RaveAltsClient.MAX_PURCHASE_AMOUNT;
    }

    public boolean prevType() {
        if (this.stockItems.isEmpty()) return false;
        this.selectedTypeIndex = (this.selectedTypeIndex - 1 + this.stockItems.size()) % this.stockItems.size();
        this.purchaseQty = 1;
        return true;
    }

    public boolean nextType() {
        if (this.stockItems.isEmpty()) return false;
        this.selectedTypeIndex = (this.selectedTypeIndex + 1) % this.stockItems.size();
        this.purchaseQty = 1;
        return true;
    }

    public boolean decrementQty() {
        if (this.purchaseQty <= 1) return false;
        this.purchaseQty--;
        return true;
    }

    public boolean incrementQty() {
        if (this.purchaseQty >= maxPurchasableQty()) return false;
        this.purchaseQty++;
        return true;
    }

    public void clampStockSelection() {
        if (this.stockItems.isEmpty()) {
            this.selectedTypeIndex = 0;
            this.purchaseQty = 1;
            return;
        }
        if (this.selectedTypeIndex < 0 || this.selectedTypeIndex >= this.stockItems.size()) {
            this.selectedTypeIndex = 0;
        }
        int maxQty = maxPurchasableQty();
        if (this.purchaseQty > maxQty) this.purchaseQty = maxQty;
        if (this.purchaseQty < 1) this.purchaseQty = 1;
    }

    public int selectedHistoryIndex() {
        return this.selectedHistoryIndex;
    }

    public RaveAltsHistoryEntry currentHistoryEntry() {
        if (this.history.isEmpty() || this.selectedHistoryIndex < 0 || this.selectedHistoryIndex >= this.history.size()) {
            return null;
        }
        return this.history.get(this.selectedHistoryIndex);
    }

    public boolean prevHistory() {
        if (this.history.isEmpty()) return false;
        this.selectedHistoryIndex = (this.selectedHistoryIndex - 1 + this.history.size()) % this.history.size();
        return true;
    }

    public boolean nextHistory() {
        if (this.history.isEmpty()) return false;
        this.selectedHistoryIndex = (this.selectedHistoryIndex + 1) % this.history.size();
        return true;
    }

    public void clampHistorySelection() {
        if (this.history.isEmpty()) {
            this.selectedHistoryIndex = 0;
            return;
        }
        if (this.selectedHistoryIndex < 0 || this.selectedHistoryIndex >= this.history.size()) {
            this.selectedHistoryIndex = 0;
        }
    }

    public List<String> contextEmails() {
        return Collections.unmodifiableList(this.contextEmails);
    }

    public String savedEmailInput() {
        return this.savedEmailInput;
    }

    public void setSavedEmailInput(String value) {
        this.savedEmailInput = value != null ? value : "";
    }

    public boolean prevEmail() {
        if (this.contextEmails.isEmpty()) return false;
        this.selectedEmailIndex = (this.selectedEmailIndex - 1 + this.contextEmails.size()) % this.contextEmails.size();
        this.savedEmailInput = this.contextEmails.get(this.selectedEmailIndex);
        return true;
    }

    public boolean nextEmail() {
        if (this.contextEmails.isEmpty()) return false;
        this.selectedEmailIndex = (this.selectedEmailIndex + 1) % this.contextEmails.size();
        this.savedEmailInput = this.contextEmails.get(this.selectedEmailIndex);
        return true;
    }

    public RaveAltsAccountData accountData() {
        return this.accountData;
    }

    public List<String> accountDataLines() {
        return Collections.unmodifiableList(this.accountDataLines);
    }

    public int dataPage() {
        return this.dataPage;
    }

    public int totalDataPages() {
        if (this.accountDataLines.isEmpty()) return 1;
        return (this.accountDataLines.size() + DATA_LINES_PER_PAGE - 1) / DATA_LINES_PER_PAGE;
    }

    public boolean prevDataPage() {
        if (this.dataPage <= 0) return false;
        this.dataPage--;
        return true;
    }

    public boolean nextDataPage() {
        if (this.dataPage + 1 >= totalDataPages()) return false;
        this.dataPage++;
        return true;
    }

    public void prepareAccountData(List<String> emails) {
        this.contextEmails.clear();
        if (emails != null) {
            this.contextEmails.addAll(emails);
        }
        this.selectedEmailIndex = 0;
        if (!this.contextEmails.isEmpty()) {
            this.savedEmailInput = this.contextEmails.get(0);
        }
        this.accountData = null;
        this.accountDataLines.clear();
        this.dataPage = 0;
        setStatus(ProviderStatus.EMPTY);
    }

    public List<String> collectAllImportablePayloads() {
        Set<String> unique = new LinkedHashSet<String>();
        if (this.lastPurchase != null && !this.lastPurchase.isRefunded()) {
            unique.addAll(this.lastPurchase.importablePayloads());
        }
        for (RaveAltsHistoryEntry entry : this.history) {
            unique.addAll(entry.importablePayloads());
        }
        unique.addAll(DEFERRED_DELIVERIES);
        return new ArrayList<String>(unique);
    }

    public List<String> collectAllEmails() {
        Set<String> unique = new LinkedHashSet<String>();
        if (this.lastPurchase != null) {
            unique.addAll(this.lastPurchase.emails());
        }
        for (RaveAltsHistoryEntry entry : this.history) {
            unique.addAll(entry.emails());
        }
        return new ArrayList<String>(unique);
    }

    public void importAllAvailable() {
        importPayloads(collectAllImportablePayloads());
    }

    public void importPayloads(List<String> payloads) {
        if (payloads == null || payloads.isEmpty() || this.purchasing) return;
        this.host.onOpenImporter(payloads);
        DEFERRED_DELIVERIES.removeAll(payloads);
    }

    public void resetForNewApiKey() {
        this.keyInfo = null;
        this.history.clear();
        this.selectedHistoryIndex = 0;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.connecting"));
    }

    public void refreshAll() {
        if (this.closed || this.loading || this.purchasing || !hasApiKey()) return;
        this.loading = true;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.loading"));
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RaveAltsClient client = new RaveAltsClient(key);
                    final RaveAltsKeyInfo info = client.getKeyInfo();
                    RaveAltsStock fetchedStock = null;
                    try {
                        fetchedStock = client.getStock();
                    } catch (Throwable t) {
                        host.onLogWarn("IAS: Unable to fetch RaveAlts stock.", t);
                    }
                    List<RaveAltsHistoryEntry> fetchedHistory = null;
                    boolean historyFailed = false;
                    try {
                        fetchedHistory = client.getHistory(RaveAltsClient.DEFAULT_HISTORY_LIMIT);
                    } catch (Throwable t) {
                        historyFailed = true;
                        host.onLogWarn("IAS: Unable to fetch RaveAlts history.", t);
                    }
                    final RaveAltsStock finalStock = fetchedStock;
                    final List<RaveAltsHistoryEntry> finalHistory = fetchedHistory;
                    final boolean finalHistoryFailed = historyFailed;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            keyInfo = info;
                            if (finalStock != null) {
                                stock = finalStock;
                                stockItems.clear();
                                stockItems.addAll(finalStock.items());
                                clampStockSelection();
                            }
                            if (finalHistory != null) {
                                history.clear();
                                history.addAll(finalHistory);
                                clampHistorySelection();
                            }
                            if (!host.isScreenActive()) return;
                            int totalStock = stock != null ? stock.totalCount() : 0;
                            if (finalHistoryFailed) {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO,
                                        "ias.ravealts.ready.noHistory", totalStock, stockItems.size()));
                            } else {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                                        "ias.ravealts.ready", totalStock, stockItems.size(), history.size()));
                            }
                            host.onStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Failed to refresh RaveAlts data.", t);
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

    public void fetchStockAndBalance(final boolean preserveStatus) {
        if (this.closed || this.loading || this.purchasing) return;
        this.loading = true;
        if (!preserveStatus) {
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.loadingStock"));
        }
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RaveAltsClient client = new RaveAltsClient(key);
                    final RaveAltsStock fetchedStock = client.getStock();
                    RaveAltsKeyInfo updatedInfo = null;
                    if (key != null && !key.trim().isEmpty()) {
                        try {
                            updatedInfo = client.getKeyInfo();
                        } catch (Throwable ignored) {
                        }
                    }
                    final RaveAltsKeyInfo finalInfo = updatedInfo;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            stock = fetchedStock;
                            stockItems.clear();
                            stockItems.addAll(fetchedStock.items());
                            if (finalInfo != null) {
                                keyInfo = finalInfo;
                            }
                            clampStockSelection();
                            if (!host.isScreenActive()) return;
                            if (!preserveStatus) {
                                setStatus(ProviderStatus.EMPTY);
                            }
                            host.onStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Failed to fetch RaveAlts stock.", t);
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

    public void fetchHistory(final boolean preserveStatus) {
        if (this.closed || this.loading || !hasApiKey()) return;
        this.loading = true;
        if (!preserveStatus) {
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.history.loading"));
        }
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RaveAltsClient client = new RaveAltsClient(key);
                    final List<RaveAltsHistoryEntry> entries = client.getHistory(RaveAltsClient.DEFAULT_HISTORY_LIMIT);
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            history.clear();
                            history.addAll(entries);
                            clampHistorySelection();
                            if (!host.isScreenActive()) return;
                            if (!preserveStatus) {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                                        "ias.ravealts.history.loaded", entries.size()));
                            }
                            host.onStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Failed to fetch RaveAlts history.", t);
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

    public void lookupAccountData(String rawEmail) {
        if (this.closed || this.loading || !hasApiKey()) return;
        final String email = rawEmail != null ? rawEmail.trim() : this.savedEmailInput.trim();
        this.savedEmailInput = email;
        if (email.isEmpty()) {
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.ERROR, "ias.ravealts.data.enterEmail"));
            return;
        }

        this.loading = true;
        this.accountData = null;
        this.accountDataLines.clear();
        this.dataPage = 0;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.data.loading"));
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RaveAltsClient client = new RaveAltsClient(key);
                    final RaveAltsAccountData data = client.getAccountData(email);
                    final List<String> lines = new ArrayList<String>();
                    for (Map.Entry<String, String> entry : data.fields().entrySet()) {
                        lines.add(entry.getKey() + ": " + entry.getValue());
                    }
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            accountData = data;
                            accountDataLines.clear();
                            accountDataLines.addAll(lines);
                            dataPage = 0;
                            if (!host.isScreenActive()) return;
                            if (lines.isEmpty()) {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.data.empty"));
                            } else {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                                        "ias.ravealts.data.loaded", lines.size()));
                            }
                            host.onStateChanged();
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: Failed to query RaveAlts account data.", t);
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            if (!host.isScreenActive()) return;
                            if (t instanceof RaveAltsException
                                    && "not_found".equalsIgnoreCase(((RaveAltsException) t).errorType())) {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                                        "ias.ravealts.data.notFound"));
                            } else {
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
        final RaveAltsStockItem item = selectedStockItem();
        if (item == null) return;
        final int qty = this.purchaseQty;

        stopPolling();
        this.purchasing = true;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.buy.purchasing"));
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RaveAltsClient client = new RaveAltsClient(key);
                    final RaveAltsPurchaseResult result = client.purchase(item.type(), qty);
                    RaveAltsKeyInfo updatedInfo = null;
                    try {
                        updatedInfo = client.getKeyInfo();
                    } catch (Throwable ignored) {
                    }
                    final RaveAltsKeyInfo finalInfo = updatedInfo;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            purchasing = false;
                            if (finalInfo != null) {
                                keyInfo = finalInfo;
                            }
                            lastPurchase = result;

                            if (result.isRefunded()) {
                                if (!host.isScreenActive()) return;
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                                        "ias.ravealts.buy.refunded", RaveAltsClient.formatCredits(result.refunded())));
                                host.onStateChanged();
                                fetchStockAndBalance(true);
                                return;
                            }

                            if (result.isValidating()) {
                                pendingValidationOrderId = result.orderId();
                                if (!host.isScreenActive()) {
                                    host.onLogWarn("IAS: RaveAlts order " + result.orderId()
                                            + " is still validating after the screen closed; check Purchase History to retrieve it.", null);
                                    return;
                                }
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                                        "ias.ravealts.buy.validating",
                                        result.orderId().isEmpty() ? "..." : result.orderId()));
                                startPollingValidation(result.orderId());
                                host.onStateChanged();
                                return;
                            }

                            deliverPurchaseResult(result);
                        }
                    });
                } catch (final Throwable t) {
                    host.onLogError("IAS: RaveAlts purchase failed.", t);
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            purchasing = false;
                            if (!host.isScreenActive()) return;
                            setStatus(formatError(t));
                            host.onStateChanged();
                            fetchStockAndBalance(true);
                        }
                    });
                }
            }
        });
    }

    public void pollValidatingOrderOnce() {
        if (this.loading || this.purchasing || !hasApiKey()) return;
        final String orderId = this.pendingValidationOrderId;
        final int expectedGen = this.pollGeneration.get();
        this.loading = true;
        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.INFO, "ias.ravealts.buy.checkingStatus"));
        this.host.onStateChanged();

        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    RaveAltsClient client = new RaveAltsClient(key);
                    final List<RaveAltsHistoryEntry> entries = client.getHistory(RaveAltsClient.DEFAULT_HISTORY_LIMIT);
                    final RaveAltsHistoryEntry match = findOrder(entries, orderId);
                    RaveAltsKeyInfo updatedInfo = null;
                    try {
                        updatedInfo = client.getKeyInfo();
                    } catch (Throwable ignored) {
                    }
                    final RaveAltsKeyInfo finalInfo = updatedInfo;
                    host.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            loading = false;
                            if (finalInfo != null) {
                                keyInfo = finalInfo;
                            }
                            history.clear();
                            history.addAll(entries);
                            clampHistorySelection();
                            boolean stillExpected = pollGeneration.get() == expectedGen
                                    && (orderId == null ? pendingValidationOrderId == null : orderId.equals(pendingValidationOrderId));
                            if (!stillExpected) {
                                if (host.isScreenActive()) {
                                    host.onStateChanged();
                                }
                                return;
                            }
                            if (match != null && !match.isValidating()) {
                                stopPolling();
                                handleResolvedValidatingOrder(match);
                            } else if (host.isScreenActive()) {
                                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                                        "ias.ravealts.buy.stillValidating"));
                                host.onStateChanged();
                            }
                        }
                    });
                } catch (final Throwable t) {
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

    private void startPollingValidation(final String orderId) {
        final int gen = this.pollGeneration.incrementAndGet();
        this.pollingValidation = true;
        final String key = this.host.apiKey();
        EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                for (int attempt = 1; attempt <= 10; attempt++) {
                    try {
                        Thread.sleep(3000L);
                    } catch (InterruptedException ignored) {
                        return;
                    }
                    if (closed || pollGeneration.get() != gen) return;
                    try {
                        RaveAltsClient client = new RaveAltsClient(key);
                        final List<RaveAltsHistoryEntry> entries = client.getHistory(RaveAltsClient.DEFAULT_HISTORY_LIMIT);
                        final RaveAltsHistoryEntry match = findOrder(entries, orderId);
                        if (match != null && !match.isValidating()) {
                            RaveAltsKeyInfo updatedInfo = null;
                            try {
                                updatedInfo = client.getKeyInfo();
                            } catch (Throwable ignored) {
                            }
                            final RaveAltsKeyInfo finalInfo = updatedInfo;
                            host.runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (pollGeneration.get() != gen) return;
                                    stopPolling();
                                    if (finalInfo != null) {
                                        keyInfo = finalInfo;
                                    }
                                    history.clear();
                                    history.addAll(entries);
                                    clampHistorySelection();
                                    handleResolvedValidatingOrder(match);
                                }
                            });
                            return;
                        }
                    } catch (Throwable t) {
                        host.onLogWarn("IAS: RaveAlts validation poll attempt " + attempt + " failed.", t);
                    }
                }
                host.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (pollGeneration.get() != gen) return;
                        pollingValidation = false;
                        if (!host.isScreenActive()) return;
                        setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                                "ias.ravealts.buy.validatingTimeout"));
                        host.onStateChanged();
                    }
                });
            }
        });
    }

    private void handleResolvedValidatingOrder(RaveAltsHistoryEntry match) {
        if (match.isRefunded()) {
            if (!this.host.isScreenActive()) return;
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                    "ias.ravealts.buy.refunded", RaveAltsClient.formatCredits(match.refunded())));
            this.host.onStateChanged();
            fetchStockAndBalance(true);
            return;
        }
        RaveAltsPurchaseResult asPurchase = new RaveAltsPurchaseResult(
                match.status(), match.orderId(), match.accountType(), match.amount(),
                match.creditsRemoved(), match.refunded(), match.accounts());
        this.lastPurchase = asPurchase;
        deliverPurchaseResult(asPurchase);
    }

    private void deliverPurchaseResult(RaveAltsPurchaseResult result) {
        List<String> importable = result.importablePayloads();
        boolean allImportable = !importable.isEmpty() && importable.size() == result.accounts().size();

        // Jump straight to the importer only when all delivered accounts are importable AND there is
        // no partial-refund notice the user would miss (otherwise show the Delivery view first).
        if (allImportable && !result.hasPartialRefund()) {
            if (this.host.canOpenImporter()) {
                this.host.onOpenImporter(importable);
                return;
            }
            DEFERRED_DELIVERIES.addAll(importable);
            this.host.onLogWarn("IAS: RaveAlts delivered " + importable.size()
                    + " account(s) outside the store screen or while in-world; use Import Accounts in the RaveAlts menu.", null);
            if (this.host.isScreenActive()) {
                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                        "ias.ravealts.buy.delivered", result.accounts().size()));
                this.host.onOpenDelivery();
            }
            return;
        }

        if (!this.host.isScreenActive()) {
            if (!importable.isEmpty()) {
                DEFERRED_DELIVERIES.addAll(importable);
                this.host.onLogWarn("IAS: RaveAlts delivered " + importable.size()
                        + " importable account(s) outside the store screen; use Import Accounts in the RaveAlts menu.", null);
            }
            int nonImportable = result.accounts().size() - importable.size();
            if (nonImportable > 0) {
                this.host.onLogWarn("IAS: RaveAlts delivered " + nonImportable
                        + " non-cookie/token account(s) while the screen was closed; view them in Purchase History.", null);
            }
            if (result.hasPartialRefund()) {
                this.host.onLogWarn("IAS: RaveAlts order " + result.orderId() + " had a partial refund of "
                        + RaveAltsClient.formatCredits(result.refunded()) + " credits.", null);
            }
            return;
        }

        if (!result.accounts().isEmpty()) {
            if (result.hasPartialRefund()) {
                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                        "ias.ravealts.buy.partialRefund",
                        result.accounts().size(), RaveAltsClient.formatCredits(result.refunded())));
            } else {
                setStatus(ProviderStatus.translatable(ProviderStatus.Tone.SUCCESS,
                        "ias.ravealts.buy.delivered", result.accounts().size()));
            }
            this.host.onOpenDelivery();
        } else if (result.refunded() > 0.0) {
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING,
                    "ias.ravealts.buy.refunded", RaveAltsClient.formatCredits(result.refunded())));
            this.host.onStateChanged();
            fetchStockAndBalance(true);
        } else {
            setStatus(ProviderStatus.translatable(ProviderStatus.Tone.WARNING, "ias.ravealts.buy.emptyDelivery"));
            this.host.onStateChanged();
            fetchStockAndBalance(true);
        }
    }

    public static RaveAltsHistoryEntry findOrder(List<RaveAltsHistoryEntry> entries, String orderId) {
        if (entries == null || entries.isEmpty()) return null;
        if (orderId != null && !orderId.isEmpty()) {
            for (RaveAltsHistoryEntry entry : entries) {
                if (orderId.equals(entry.orderId())) return entry;
            }
            return null;
        }
        return entries.get(0);
    }

    public static ProviderStatus formatError(Throwable t) {
        if (t instanceof RaveAltsException) {
            RaveAltsException re = (RaveAltsException) t;
            return ProviderStatus.fromThrowable(t, re.translationKey(), re.args());
        }
        return ProviderStatus.fromThrowable(t, null, null);
    }
}
