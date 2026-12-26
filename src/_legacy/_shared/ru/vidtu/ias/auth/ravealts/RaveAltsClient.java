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

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import ru.vidtu.ias.auth.provider.ProviderHttp;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Client for the RaveAlts public Alts REST API ({@code https://ravealts.com/alts}).
 * <p>
 * Implements all endpoints documented at {@code https://ravealts.com/docs}:
 * <ul>
 *   <li>{@code GET /alts/stock} — public stock counts per account type (no auth required)</li>
 *   <li>{@code GET /alts/key-info} — validate API key and fetch available credits</li>
 *   <li>{@code POST /alts/purchase} — purchase 1–10 accounts with real-time validation &amp; auto-refunds</li>
 *   <li>{@code POST /alts/purchase/get-account-data} — fetch 24h cached extended validation/profile data</li>
 *   <li>{@code GET /alts/history?limit=20} — fetch recent purchases and poll {@code validating} orders</li>
 * </ul>
 * Built with standard Java 8 {@link HttpURLConnection} for compatibility with both modern Fabric and 1.8.9 builds.
 */
public final class RaveAltsClient {
    /**
     * Default base URL for the RaveAlts Alts API.
     */
    public static final String DEFAULT_BASE_URL = "https://ravealts.com/alts";

    /**
     * Dashboard URL where users view or rotate their API key ({@code Settings -> API key}).
     */
    public static final String SETTINGS_URL = "https://ravealts.com/settings";

    /**
     * Web storefront URL.
     */
    public static final String STORE_URL = "https://ravealts.com/dashboard/store";

    /**
     * API documentation URL.
     */
    public static final String DOCS_URL = "https://ravealts.com/docs";

    /**
     * Standard connection/read timeout in milliseconds.
     */
    public static final int TIMEOUT_MS = ProviderHttp.TIMEOUT_MS;

    /**
     * Extended read timeout for {@code POST /alts/purchase}, which may run live account prechecking.
     */
    public static final int PURCHASE_READ_TIMEOUT_MS = 60000;

    /**
     * Maximum accounts allowed per {@code POST /alts/purchase} request.
     */
    public static final int MAX_PURCHASE_AMOUNT = 10;

    /**
     * Default number of history entries requested from {@code GET /alts/history}.
     */
    public static final int DEFAULT_HISTORY_LIMIT = 20;

    /**
     * Browser-like User-Agent matching CookieIAS HTTP clients.
     */
    public static final String USER_AGENT = ProviderHttp.USER_AGENT;

    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();

    private final String apiKey;
    private final String baseUrl;

    /**
     * Creates a new RaveAlts client using the default base URL.
     *
     * @param apiKey User API key (may be empty/null when only calling {@link #getStock()})
     */
    public RaveAltsClient(String apiKey) {
        this(apiKey, DEFAULT_BASE_URL);
    }

    /**
     * Creates a new RaveAlts client with a custom base URL.
     *
     * @param apiKey  User API key
     * @param baseUrl Base URL ending with {@code /alts} (or {@code /api/alts})
     */
    public RaveAltsClient(String apiKey, String baseUrl) {
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = ProviderHttp.normalizeBaseUrl(baseUrl, DEFAULT_BASE_URL);
    }

    public String apiKey() {
        return this.apiKey;
    }

    public String baseUrl() {
        return this.baseUrl;
    }

    /**
     * Verifies that an API key is present before calling an authenticated endpoint.
     */
    public void requireApiKey() {
        if (this.apiKey.isEmpty()) {
            throw RaveAltsException.apiError("RaveAlts API key is required for this action.", "invalid_api_key", 401,
                    "ias.error.ravealts.missingKey");
        }
    }

    /**
     * Queries {@code GET /alts/stock}. Requires no authentication.
     */
    public RaveAltsStock getStock() {
        JsonElement elem = sendJson("GET", this.baseUrl + "/stock", null, false, TIMEOUT_MS, "GET /alts/stock");
        try {
            if (!elem.isJsonObject()) {
                throw new JsonParseException("Expected JSON object from /stock");
            }
            return parseStock(elem.getAsJsonObject());
        } catch (RaveAltsException e) {
            throw e;
        } catch (Throwable t) {
            throw new RaveAltsException("Failed to parse RaveAlts stock: " + t.getMessage(), t,
                    "ias.error.ravealts.failed", t.getMessage());
        }
    }

    /**
     * Queries {@code GET /alts/key-info} to validate the API key and retrieve available credits.
     */
    public RaveAltsKeyInfo getKeyInfo() {
        requireApiKey();
        JsonElement elem = sendJson("GET", this.baseUrl + "/key-info", null, true, TIMEOUT_MS, "GET /alts/key-info");
        try {
            if (!elem.isJsonObject()) {
                throw new JsonParseException("Expected JSON object from /key-info");
            }
            return parseKeyInfo(elem.getAsJsonObject());
        } catch (RaveAltsException e) {
            throw e;
        } catch (Throwable t) {
            throw new RaveAltsException("Failed to parse RaveAlts key info: " + t.getMessage(), t,
                    "ias.error.ravealts.failed", t.getMessage());
        }
    }

    /**
     * Purchases 1–10 accounts of the specified type via {@code POST /alts/purchase}.
     *
     * @param accountType Account type slug from {@link #getStock()}
     * @param amount      Number of accounts to purchase (1–10)
     * @return Purchase result with status ({@code success}, {@code validating}, or {@code refunded}),
     *         refund summary, and delivered accounts
     */
    public RaveAltsPurchaseResult purchase(String accountType, int amount) {
        requireApiKey();
        String trimmedType = accountType != null ? accountType.trim() : "";
        if (trimmedType.isEmpty()) {
            throw new IllegalArgumentException("Account type must not be empty.");
        }
        if (amount < 1 || amount > MAX_PURCHASE_AMOUNT) {
            throw new IllegalArgumentException("Amount must be between 1 and " + MAX_PURCHASE_AMOUNT + ": " + amount);
        }

        JsonObject userReq = new JsonObject();
        userReq.addProperty("account_type", trimmedType);
        userReq.addProperty("amount", amount);
        JsonObject payload = new JsonObject();
        payload.add("user_request", userReq);

        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);
        JsonElement elem = sendJson("POST", this.baseUrl + "/purchase", body, true,
                PURCHASE_READ_TIMEOUT_MS, "POST /alts/purchase");
        try {
            if (!elem.isJsonObject()) {
                throw new JsonParseException("Expected JSON object from /purchase");
            }
            return parsePurchaseResult(elem.getAsJsonObject());
        } catch (RaveAltsException e) {
            throw e;
        } catch (Throwable t) {
            throw new RaveAltsException("Failed to parse RaveAlts purchase result: " + t.getMessage(), t,
                    "ias.error.ravealts.failed", t.getMessage());
        }
    }

    /**
     * Retrieves cached extended validation/profile data for a previously purchased account via
     * {@code POST /alts/purchase/get-account-data}. Cached for 24 hours on the server.
     *
     * @param email Account email address
     * @return Extended account data
     */
    public RaveAltsAccountData getAccountData(String email) {
        requireApiKey();
        String trimmedEmail = email != null ? email.trim() : "";
        if (trimmedEmail.isEmpty()) {
            throw new IllegalArgumentException("Email must not be empty.");
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("email", trimmedEmail);
        byte[] body = payload.toString().getBytes(StandardCharsets.UTF_8);

        JsonElement elem = sendJson("POST", this.baseUrl + "/purchase/get-account-data", body, true,
                TIMEOUT_MS, "POST /alts/purchase/get-account-data");
        try {
            if (!elem.isJsonObject()) {
                throw new JsonParseException("Expected JSON object from /purchase/get-account-data");
            }
            return parseAccountData(trimmedEmail, elem.getAsJsonObject());
        } catch (RaveAltsException e) {
            throw e;
        } catch (Throwable t) {
            throw new RaveAltsException("Failed to parse RaveAlts account data: " + t.getMessage(), t,
                    "ias.error.ravealts.failed", t.getMessage());
        }
    }

    /**
     * Fetches recent purchases using the default limit (20).
     */
    public List<RaveAltsHistoryEntry> getHistory() {
        return getHistory(DEFAULT_HISTORY_LIMIT);
    }

    /**
     * Fetches recent purchases via {@code GET /alts/history?limit=N}.
     *
     * @param limit Maximum number of entries to return (clamped to 1–100)
     * @return Recent purchase history entries
     */
    public List<RaveAltsHistoryEntry> getHistory(int limit) {
        requireApiKey();
        int safeLimit = Math.max(1, Math.min(100, limit));
        JsonElement elem = sendJson("GET", this.baseUrl + "/history?limit=" + safeLimit, null, true,
                TIMEOUT_MS, "GET /alts/history");
        try {
            return parseHistory(elem);
        } catch (RaveAltsException e) {
            throw e;
        } catch (Throwable t) {
            throw new RaveAltsException("Failed to parse RaveAlts history: " + t.getMessage(), t,
                    "ias.error.ravealts.failed", t.getMessage());
        }
    }

    private JsonElement sendJson(String method, String urlStr, byte[] body, boolean sendAuth,
                                 int readTimeoutMs, String operation) {
        HttpURLConnection conn = null;
        try {
            conn = ProviderHttp.openJsonConnection(method, urlStr, TIMEOUT_MS, readTimeoutMs);

            if (sendAuth && !this.apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + this.apiKey);
            }

            if (body != null) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setFixedLengthStreamingMode(body.length);
                try {
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(body);
                        os.flush();
                    }
                } catch (IOException e) {
                    try {
                        int earlyCode = conn.getResponseCode();
                        if (earlyCode >= 400) {
                            handleHttpError(conn, earlyCode);
                        }
                    } catch (RaveAltsException re) {
                        throw re;
                    } catch (Throwable ignored) {
                    }
                    throw e;
                }
            }

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                handleHttpError(conn, code);
            }

            String respBody = ProviderHttp.readStream(conn.getInputStream());
            if (respBody.trim().isEmpty()) {
                throw new JsonParseException("Received empty response body from " + operation);
            }
            JsonElement parsed = new JsonParser().parse(respBody);
            if (parsed.isJsonObject()) {
                checkBodyError(parsed.getAsJsonObject(), code);
            }
            return parsed;
        } catch (RaveAltsException e) {
            throw scrubException(e);
        } catch (Throwable t) {
            String rawMsg = t.getMessage();
            boolean containsKey = !this.apiKey.isEmpty() && rawMsg != null && rawMsg.contains(this.apiKey);
            String safeMsg = scrubApiKey(rawMsg);
            throw new RaveAltsException("RaveAlts request failed: " + safeMsg, containsKey ? null : t,
                    "ias.error.ravealts.network", safeMsg);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private RaveAltsException scrubException(RaveAltsException e) {
        if (this.apiKey.isEmpty()) return e;
        String msg = e.getMessage();
        boolean needsScrub = msg != null && msg.contains(this.apiKey);
        Object[] args = e.args();
        if (!needsScrub && args != null) {
            for (Object arg : args) {
                if (arg instanceof String && ((String) arg).contains(this.apiKey)) {
                    needsScrub = true;
                    break;
                }
            }
        }
        if (!needsScrub) return e;
        Object[] cleanArgs = new Object[args != null ? args.length : 0];
        for (int i = 0; i < cleanArgs.length; i++) {
            cleanArgs[i] = (args[i] instanceof String) ? scrubApiKey((String) args[i]) : args[i];
        }
        return RaveAltsException.apiError(scrubApiKey(msg), e.errorType(), e.httpStatus(), e.translationKey(), cleanArgs);
    }

    private String scrubApiKey(String text) {
        if (text == null) return "";
        String cleaned = this.apiKey.isEmpty() ? text : text.replace(this.apiKey, "[redacted]");
        return cleaned.length() > 300 ? cleaned.substring(0, 300) + "..." : cleaned;
    }

    private static void handleHttpError(HttpURLConnection conn, int code) throws IOException {
        String errText = ProviderHttp.readStream(conn.getErrorStream());
        if (!errText.trim().isEmpty()) {
            try {
                JsonElement elem = new JsonParser().parse(errText);
                if (elem.isJsonObject()) {
                    JsonObject obj = elem.getAsJsonObject();
                    String errorType = optString(obj, "error_type", null);
                    String message = optString(obj, "message", optString(obj, "error", null));
                    if (errorType != null || message != null) {
                        throw mapError(errorType, message, code);
                    }
                }
            } catch (RaveAltsException re) {
                throw re;
            } catch (Throwable ignored) {
            }
        }
        throw mapError(null, null, code);
    }

    /**
     * Checks for RaveAlts error payloads returned with HTTP 200 (the default behavior on {@code /alts}).
     */
    public static void checkBodyError(JsonObject obj, int httpStatus) {
        if (obj == null) return;
        String status = optString(obj, "status", "");
        if ("error".equalsIgnoreCase(status)) {
            String errorType = optString(obj, "error_type", null);
            String message = optString(obj, "message", optString(obj, "error", "Request failed"));
            throw mapError(errorType, message, httpStatus);
        }
        if (obj.has("success")) {
            JsonElement succ = obj.get("success");
            if (succ != null && !succ.isJsonNull() && succ.isJsonPrimitive()
                    && succ.getAsJsonPrimitive().isBoolean() && !succ.getAsBoolean()) {
                String errorType = optString(obj, "error_type", null);
                String message = optString(obj, "message", optString(obj, "error", "Request failed"));
                throw mapError(errorType, message, httpStatus);
            }
        }
        boolean knownNonErrorStatus = "success".equalsIgnoreCase(status)
                || "validating".equalsIgnoreCase(status)
                || "refunded".equalsIgnoreCase(status);
        if (!knownNonErrorStatus) {
            String errorType = optString(obj, "error_type", null);
            String errorMsg = optString(obj, "error", null);
            if ((errorType != null && !errorType.trim().isEmpty())
                    || (errorMsg != null && !errorMsg.trim().isEmpty())) {
                String message = optString(obj, "message", errorMsg);
                throw mapError(errorType, message, httpStatus);
            }
        }
    }

    /**
     * Maps a RaveAlts {@code error_type} and/or HTTP status code to a localized {@link RaveAltsException}.
     */
    public static RaveAltsException mapError(String errorType, String message, int httpStatus) {
        String normalizedType = errorType != null ? errorType.trim().toLowerCase(Locale.ROOT) : "";
        String detail = (message != null && !message.trim().isEmpty()) ? message.trim() : null;

        if ("invalid_api_key".equals(normalizedType) || httpStatus == 401) {
            return RaveAltsException.apiError(detail != null ? detail : "Invalid API key",
                    "invalid_api_key", httpStatus > 0 ? httpStatus : 401, "ias.error.ravealts.invalidKey");
        }
        if ("rate_limited".equals(normalizedType) || httpStatus == 429) {
            return RaveAltsException.apiError(detail != null ? detail : "Too many requests",
                    "rate_limited", httpStatus > 0 ? httpStatus : 429, "ias.error.ravealts.rateLimited");
        }
        if ("insufficient_balance".equals(normalizedType) || httpStatus == 402) {
            return RaveAltsException.apiError(detail != null ? detail : "Insufficient balance",
                    "insufficient_balance", httpStatus > 0 ? httpStatus : 402, "ias.error.ravealts.insufficientBalance");
        }
        if ("out_of_stock".equals(normalizedType) || httpStatus == 409) {
            return RaveAltsException.apiError(detail != null ? detail : "Out of stock",
                    "out_of_stock", httpStatus > 0 ? httpStatus : 409, "ias.error.ravealts.outOfStock");
        }
        if ("not_found".equals(normalizedType) || httpStatus == 404) {
            return RaveAltsException.apiError(detail != null ? detail : "Resource not found",
                    "not_found", httpStatus > 0 ? httpStatus : 404, "ias.error.ravealts.notFound");
        }
        if ("invalid_input".equals(normalizedType) || httpStatus == 400) {
            return RaveAltsException.apiError(detail != null ? detail : "Invalid input",
                    "invalid_input", httpStatus > 0 ? httpStatus : 400,
                    "ias.error.ravealts.invalidInput", detail != null ? detail : "Invalid parameters");
        }
        if ("internal_error".equals(normalizedType) || httpStatus >= 500) {
            return RaveAltsException.apiError(detail != null ? detail : "Internal server error",
                    "internal_error", httpStatus > 0 ? httpStatus : 500, "ias.error.ravealts.internalError");
        }
        if (detail != null) {
            return RaveAltsException.apiError(detail, normalizedType.isEmpty() ? null : normalizedType,
                    httpStatus, "ias.error.ravealts.failed", detail);
        }
        return RaveAltsException.apiError("RaveAlts returned HTTP " + httpStatus,
                null, httpStatus, "ias.error.ravealts.http", httpStatus);
    }

    public static RaveAltsStock parseStock(JsonObject obj) {
        if (obj == null) {
            return new RaveAltsStock("success", Collections.<String, Integer>emptyMap());
        }
        checkBodyError(obj, 200);
        String status = optString(obj, "status", "success");
        Map<String, Integer> stockMap = new LinkedHashMap<String, Integer>();
        if (obj.has("stock") && obj.get("stock").isJsonObject()) {
            JsonObject stockObj = obj.getAsJsonObject("stock");
            for (Map.Entry<String, JsonElement> entry : stockObj.entrySet()) {
                JsonElement val = entry.getValue();
                if (val != null && val.isJsonPrimitive()) {
                    try {
                        stockMap.put(entry.getKey(), val.getAsInt());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return new RaveAltsStock(status, stockMap);
    }

    public static RaveAltsKeyInfo parseKeyInfo(JsonObject obj) {
        if (obj == null) {
            return new RaveAltsKeyInfo("success", 0.0, 0.0, "", 0L);
        }
        checkBodyError(obj, 200);
        String status = optString(obj, "status", "success");
        double available = optDouble(obj, "available_credits", optDouble(obj, "credits", 0.0));
        double required = optDouble(obj, "required_credits", 0.0);
        String keyChecked = "";
        long timestamp = 0L;
        if (obj.has("request_summary") && obj.get("request_summary").isJsonObject()) {
            JsonObject summary = obj.getAsJsonObject("request_summary");
            keyChecked = optString(summary, "key_checked", "");
            timestamp = optLong(summary, "timestamp", 0L);
        }
        return new RaveAltsKeyInfo(status, available, required, keyChecked, timestamp);
    }

    public static RaveAltsPurchaseResult parsePurchaseResult(JsonObject obj) {
        if (obj == null) {
            return new RaveAltsPurchaseResult("success", "", "", 0, 0.0, 0.0, Collections.<RaveAltsAccount>emptyList());
        }
        checkBodyError(obj, 200);
        String status = optString(obj, "status", "success");
        String orderId = optString(obj, "order_id", optString(obj, "orderId", ""));
        String accountType = optString(obj, "account_type", optString(obj, "accountType", ""));
        int amount = optInt(obj, "amount", 0);
        double creditsRemoved = optDouble(obj, "credits_removed", 0.0);
        double refunded = optDouble(obj, "refunded", 0.0);

        if (obj.has("request_summary") && obj.get("request_summary").isJsonObject()) {
            JsonObject summary = obj.getAsJsonObject("request_summary");
            String summaryOrderId = optString(summary, "order_id", optString(summary, "orderId", ""));
            if (!summaryOrderId.trim().isEmpty()) {
                orderId = summaryOrderId.trim();
            }
            String summaryType = optString(summary, "account_type", optString(summary, "accountType", ""));
            if (!summaryType.trim().isEmpty()) {
                accountType = summaryType.trim();
            }
            amount = optInt(summary, "amount", amount);
            creditsRemoved = optDouble(summary, "credits_removed", creditsRemoved);
            refunded = optDouble(summary, "refunded", refunded);
        }

        List<RaveAltsAccount> accounts = parseAccountsField(obj);
        if (amount == 0 && !accounts.isEmpty()) {
            amount = accounts.size();
        }
        return new RaveAltsPurchaseResult(status, orderId, accountType, amount, creditsRemoved, refunded, accounts);
    }

    public static RaveAltsAccountData parseAccountData(String email, JsonObject obj) {
        if (obj == null) {
            return new RaveAltsAccountData("success", email, Collections.<String, String>emptyMap(), "{}");
        }
        checkBodyError(obj, 200);
        String status = optString(obj, "status", "success");
        JsonElement dataElem = obj.has("data") ? obj.get("data") : obj;
        Map<String, String> fields = new LinkedHashMap<String, String>();
        String rawJson = "{}";
        if (dataElem != null && !dataElem.isJsonNull()) {
            JsonElement redacted = redactJson(dataElem, 0);
            rawJson = PRETTY_GSON.toJson(redacted);
            flattenJson("", redacted, fields, 0);
        }
        return new RaveAltsAccountData(status, email, fields, rawJson);
    }

    public static List<RaveAltsHistoryEntry> parseHistory(JsonElement root) {
        List<RaveAltsHistoryEntry> entries = new ArrayList<RaveAltsHistoryEntry>();
        if (root == null || root.isJsonNull()) {
            return entries;
        }
        JsonArray array = null;
        if (root.isJsonArray()) {
            array = root.getAsJsonArray();
        } else if (root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();
            checkBodyError(obj, 200);
            String[] keys = new String[]{"history", "purchases", "orders", "data", "results", "items"};
            for (String key : keys) {
                if (obj.has(key) && obj.get(key).isJsonArray()) {
                    array = obj.getAsJsonArray(key);
                    break;
                }
            }
        }
        if (array == null) {
            return entries;
        }

        for (JsonElement elem : array) {
            if (elem == null || !elem.isJsonObject()) continue;
            JsonObject item = elem.getAsJsonObject();
            JsonObject summary = (item.has("request_summary") && item.get("request_summary").isJsonObject())
                    ? item.getAsJsonObject("request_summary") : null;

            String orderId = firstString(item, summary, "order_id", "orderId", "id");
            String accountType = firstString(item, summary, "account_type", "accountType", "product", "type");
            String status = firstString(item, summary, "status", "state");
            if (status.isEmpty()) status = "success";

            int amount = optInt(item, "amount", optInt(item, "quantity", optInt(item, "count", 0)));
            if (amount == 0 && summary != null) {
                amount = optInt(summary, "amount", 0);
            }

            double creditsRemoved = optDouble(item, "credits_removed",
                    optDouble(item, "creditsRemoved",
                            optDouble(item, "cost",
                                    optDouble(item, "credits",
                                            optDouble(item, "price", 0.0)))));
            if (creditsRemoved == 0.0 && summary != null) {
                creditsRemoved = optDouble(summary, "credits_removed", 0.0);
            }

            double refunded = optDouble(item, "refunded",
                    optDouble(item, "refunded_credits",
                            optDouble(item, "credits_refunded", 0.0)));
            if (refunded == 0.0 && summary != null) {
                refunded = optDouble(summary, "refunded", 0.0);
            }

            long timestamp = optLong(item, "timestamp", 0L);
            if (timestamp == 0L && summary != null) {
                timestamp = optLong(summary, "timestamp", 0L);
            }
            String timestampText = firstString(item, summary, "created_at", "createdAt", "date", "timestamp");

            List<RaveAltsAccount> accounts = parseAccountsField(item);
            if (amount == 0 && !accounts.isEmpty()) {
                amount = accounts.size();
            }

            entries.add(new RaveAltsHistoryEntry(orderId, accountType, status, amount,
                    creditsRemoved, refunded, timestamp, timestampText, accounts));
        }
        return entries;
    }

    public static List<RaveAltsAccount> parseAccounts(JsonArray array) {
        List<RaveAltsAccount> result = new ArrayList<RaveAltsAccount>();
        if (array == null) return result;
        for (JsonElement elem : array) {
            if (elem == null || elem.isJsonNull()) continue;
            if (elem.isJsonPrimitive()) {
                String raw = elem.getAsString();
                if (raw != null && !raw.trim().isEmpty()) {
                    result.add(new RaveAltsAccount(RaveAltsAccount.Format.RAW, "", "", "", "", "", raw));
                }
                continue;
            }
            if (!elem.isJsonObject()) continue;
            JsonObject a = elem.getAsJsonObject();

            String cookie = optString(a, "cookie", "");
            String filename = optString(a, "filename", "");
            String email = optString(a, "email", "");
            String password = optString(a, "password", "");
            String authToken = optString(a, "auth_token", optString(a, "authToken", optString(a, "token", "")));
            String raw = optString(a, "raw", "");

            RaveAltsAccount.Format format;
            if (!cookie.trim().isEmpty()) {
                format = RaveAltsAccount.Format.COOKIE;
            } else if (!authToken.trim().isEmpty()) {
                format = RaveAltsAccount.Format.EMAIL_PASS_TOKEN;
            } else if (!email.trim().isEmpty() || !password.trim().isEmpty()) {
                format = RaveAltsAccount.Format.EMAIL_PASS;
            } else {
                format = RaveAltsAccount.Format.RAW;
            }
            result.add(new RaveAltsAccount(format, email, password, authToken, cookie, filename, raw));
        }
        return result;
    }

    private static List<RaveAltsAccount> parseAccountsField(JsonObject obj) {
        if (obj == null) return Collections.emptyList();
        String[] keys = new String[]{"accounts", "items", "delivered"};
        for (String key : keys) {
            if (obj.has(key) && obj.get(key).isJsonArray()) {
                return parseAccounts(obj.getAsJsonArray(key));
            }
        }
        return Collections.emptyList();
    }

    /**
     * Extracts all cookie/token payloads that can be directly imported into IAS.
     */
    public static List<String> extractImportablePayloads(List<RaveAltsAccount> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> payloads = new ArrayList<String>();
        for (RaveAltsAccount account : accounts) {
            if (account == null) continue;
            String payload = account.importPayload();
            if (payload != null && !payload.isEmpty()) {
                payloads.add(payload);
            }
        }
        return payloads;
    }

    /**
     * Extracts clipboard-friendly credential strings for all accounts in the list.
     */
    public static List<String> extractCredentialLines(List<RaveAltsAccount> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> lines = new ArrayList<String>();
        for (RaveAltsAccount account : accounts) {
            if (account == null) continue;
            String line = account.credentialLine();
            if (line != null && !line.trim().isEmpty()) {
                lines.add(line);
            }
        }
        return lines;
    }

    /**
     * Extracts distinct non-empty account emails (for {@code /purchase/get-account-data}).
     */
    public static List<String> extractEmails(List<RaveAltsAccount> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> emails = new LinkedHashSet<String>();
        for (RaveAltsAccount account : accounts) {
            if (account != null && account.hasEmail()) {
                emails.add(account.email().trim());
            }
        }
        return new ArrayList<String>(emails);
    }

    /**
     * Checks whether a {@code raw} account string looks like a Netscape cookie, HTTP cookie header,
     * Minecraft access token JWT ({@code eyJ...}), or Microsoft refresh token ({@code M.C...}).
     */
    public static boolean looksLikeImportablePayload(String text) {
        if (text == null) return false;
        String trimmed = text.trim();
        if (trimmed.isEmpty()) return false;
        if (trimmed.contains("__Host-MSAAUTHP") || trimmed.contains("__Host-MSAAUTH")) {
            return true;
        }
        if (trimmed.contains("\t") && (trimmed.contains("login.live.com") || trimmed.contains(".live.com"))) {
            return true;
        }
        if (trimmed.contains("\"mcToken\"")) {
            return true;
        }
        // Check bare token, username:token, or email:pass:token (including passwords containing ':').
        if (!trimmed.contains("\n")) {
            int lastColon = trimmed.lastIndexOf(':');
            if (lastColon > 0 && lastColon < trimmed.length() - 1) {
                String tail = trimmed.substring(lastColon + 1).trim();
                if (looksLikeBareToken(tail)) {
                    return true;
                }
            }
            int firstColon = trimmed.indexOf(':');
            if (firstColon > 0 && firstColon < trimmed.length() - 1) {
                String after = trimmed.substring(firstColon + 1).trim();
                if (looksLikeBareToken(after)) {
                    return true;
                }
            }
        }
        return looksLikeBareToken(trimmed);
    }

    /**
     * Normalizes a {@code raw} importable string so {@code email:pass:token} payloads strip the
     * credential prefix before reaching the token importer, while leaving Netscape cookies intact.
     */
    public static String extractRawImportPayload(String text) {
        if (text == null) return "";
        String trimmed = text.trim();
        if (trimmed.contains("\n") || trimmed.contains("\t") || trimmed.contains("__Host-MSAAUTH")) {
            return trimmed;
        }
        int lastColon = trimmed.lastIndexOf(':');
        if (lastColon > 0 && lastColon < trimmed.length() - 1) {
            String tail = trimmed.substring(lastColon + 1).trim();
            if (looksLikeBareToken(tail)) {
                return tail;
            }
        }
        int firstColon = trimmed.indexOf(':');
        if (firstColon > 0 && firstColon < trimmed.length() - 1) {
            String after = trimmed.substring(firstColon + 1).trim();
            if (looksLikeBareToken(after)) {
                return after;
            }
        }
        return trimmed;
    }

    private static boolean looksLikeBareToken(String token) {
        if (token == null || token.isEmpty() || token.contains("\t") || token.contains(" ")) {
            return false;
        }
        if (token.startsWith("eyJ")) {
            int dot1 = token.indexOf('.');
            return dot1 > 3 && token.indexOf('.', dot1 + 1) > dot1 + 1;
        }
        if (token.startsWith("M.C") || token.startsWith("M.") || token.startsWith("0.")) {
            return token.length() > 40;
        }
        return false;
    }

    /**
     * Turns an API account type slug (such as {@code unban_cookies} or {@code donutsmp_50m})
     * into a readable display label.
     */
    public static String formatAccountType(String rawType) {
        if (rawType == null || rawType.trim().isEmpty()) {
            return "";
        }
        String[] parts = rawType.trim().split("[_\\-]+");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            String lower = part.toLowerCase(Locale.ROOT);
            if ("donutsmp".equals(lower)) {
                sb.append("DonutSMP");
            } else if ("mfa".equals(lower)) {
                sb.append("MFA");
            } else if ("nfa".equals(lower)) {
                sb.append("NFA");
            } else if ("sfa".equals(lower)) {
                sb.append("SFA");
            } else if (lower.matches("\\d+[km]")) {
                sb.append(lower.toUpperCase(Locale.ROOT));
            } else {
                sb.append(Character.toUpperCase(lower.charAt(0)));
                if (lower.length() > 1) {
                    sb.append(lower.substring(1));
                }
            }
        }
        return sb.length() > 0 ? sb.toString() : rawType;
    }

    /**
     * Formats credit values cleanly (whole integers without decimals, fractional values trimmed).
     */
    public static String formatCredits(double credits) {
        if (Math.abs(credits - Math.rint(credits)) < 1e-6) {
            return String.valueOf(Math.round(credits));
        }
        String formatted = String.format(Locale.ROOT, "%.2f", credits);
        if (formatted.endsWith("0")) {
            formatted = formatted.substring(0, formatted.length() - 1);
        }
        return formatted;
    }

    /**
     * Masks an API key so it is never logged or displayed in full.
     */
    public static String maskApiKey(String key) {
        if (key == null) return "";
        String trimmed = key.trim();
        if (trimmed.isEmpty()) return "";
        if (trimmed.length() <= 12) return "******";
        return trimmed.substring(0, 3) + "..." + trimmed.substring(trimmed.length() - 3);
    }

    private static boolean isSensitiveKey(String key) {
        if (key == null) return false;
        String lower = key.toLowerCase(Locale.ROOT);
        return lower.contains("password")
                || lower.contains("passphrase")
                || lower.equals("pass")
                || lower.endsWith("_pass")
                || lower.contains("pwd")
                || lower.contains("cookie")
                || lower.contains("token")
                || lower.contains("secret")
                || lower.contains("authorization")
                || lower.contains("api_key")
                || lower.contains("api-key")
                || lower.contains("apikey")
                || lower.contains("session")
                || lower.contains("jwt")
                || lower.contains("credential")
                || lower.contains("bearer")
                || lower.contains("refresh")
                || lower.contains("xsts")
                || lower.equals("uhs");
    }

    private static boolean isSensitiveValue(String value) {
        if (value == null || value.isEmpty()) return false;
        String trimmed = value.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            trimmed = trimmed.substring(7).trim();
        } else if (trimmed.regionMatches(true, 0, "MCToken ", 0, 8)) {
            trimmed = trimmed.substring(8).trim();
        }
        return looksLikeImportablePayload(trimmed);
    }

    private static JsonElement redactJson(JsonElement elem, int depth) {
        if (elem == null || elem.isJsonNull()) {
            return elem;
        }
        if (depth > 8) {
            return new com.google.gson.JsonPrimitive("[truncated]");
        }
        if (elem.isJsonPrimitive()) {
            if (elem.getAsJsonPrimitive().isString() && isSensitiveValue(elem.getAsString())) {
                return new com.google.gson.JsonPrimitive("[redacted]");
            }
            return elem;
        }
        if (elem.isJsonArray()) {
            JsonArray out = new JsonArray();
            for (JsonElement item : elem.getAsJsonArray()) {
                out.add(redactJson(item, depth + 1));
            }
            return out;
        }
        if (elem.isJsonObject()) {
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : elem.getAsJsonObject().entrySet()) {
                if (isSensitiveKey(entry.getKey())) {
                    out.addProperty(entry.getKey(), "[redacted]");
                } else {
                    out.add(entry.getKey(), redactJson(entry.getValue(), depth + 1));
                }
            }
            return out;
        }
        return elem;
    }

    private static void flattenJson(String prefix, JsonElement elem, Map<String, String> out, int depth) {
        if (elem == null || elem.isJsonNull() || depth > 5 || out.size() >= 64) {
            return;
        }
        if (elem.isJsonPrimitive()) {
            String key = prefix.isEmpty() ? "value" : prefix;
            String val = elem.getAsString();
            out.put(key, isSensitiveValue(val) ? "[redacted]" : val);
            return;
        }
        if (elem.isJsonArray()) {
            JsonArray arr = elem.getAsJsonArray();
            if (arr.size() == 0) {
                if (!prefix.isEmpty()) out.put(prefix, "[]");
                return;
            }
            boolean allPrimitive = true;
            for (JsonElement item : arr) {
                if (item == null || !item.isJsonPrimitive()) {
                    allPrimitive = false;
                    break;
                }
            }
            if (allPrimitive) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < arr.size(); i++) {
                    if (i > 0) sb.append(", ");
                    String val = arr.get(i).getAsString();
                    sb.append(isSensitiveValue(val) ? "[redacted]" : val);
                }
                out.put(prefix.isEmpty() ? "items" : prefix, sb.toString());
            } else {
                for (int i = 0; i < arr.size() && out.size() < 64; i++) {
                    String nextPrefix = prefix.isEmpty() ? ("[" + i + "]") : (prefix + "[" + i + "]");
                    flattenJson(nextPrefix, arr.get(i), out, depth + 1);
                }
            }
            return;
        }
        if (elem.isJsonObject()) {
            JsonObject obj = elem.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                if (out.size() >= 64) break;
                String k = entry.getKey();
                if (isSensitiveKey(k)) {
                    out.put(prefix.isEmpty() ? k : (prefix + "." + k), "[redacted]");
                    continue;
                }
                String nextPrefix = prefix.isEmpty() ? k : (prefix + "." + k);
                flattenJson(nextPrefix, entry.getValue(), out, depth + 1);
            }
        }
    }

    private static String firstString(JsonObject primary, JsonObject secondary, String... keys) {
        for (String key : keys) {
            String val = optString(primary, key, null);
            if (val != null && !val.trim().isEmpty()) return val.trim();
        }
        if (secondary != null) {
            for (String key : keys) {
                String val = optString(secondary, key, null);
                if (val != null && !val.trim().isEmpty()) return val.trim();
            }
        }
        return "";
    }

    public static String optString(JsonObject obj, String key, String def) {
        return ProviderHttp.optString(obj, key, def);
    }

    public static long optLong(JsonObject obj, String key, long def) {
        return ProviderHttp.optLong(obj, key, def);
    }

    public static int optInt(JsonObject obj, String key, int def) {
        return ProviderHttp.optInt(obj, key, def);
    }

    public static double optDouble(JsonObject obj, String key, double def) {
        return ProviderHttp.optDouble(obj, key, def);
    }
}
