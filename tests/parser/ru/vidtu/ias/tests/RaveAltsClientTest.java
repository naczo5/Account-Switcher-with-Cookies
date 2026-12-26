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

package ru.vidtu.ias.tests;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import ru.vidtu.ias.auth.ravealts.RaveAltsAccount;
import ru.vidtu.ias.auth.ravealts.RaveAltsAccountData;
import ru.vidtu.ias.auth.ravealts.RaveAltsClient;
import ru.vidtu.ias.auth.ravealts.RaveAltsController;
import ru.vidtu.ias.auth.ravealts.RaveAltsException;
import ru.vidtu.ias.auth.ravealts.RaveAltsHistoryEntry;
import ru.vidtu.ias.auth.ravealts.RaveAltsKeyInfo;
import ru.vidtu.ias.auth.ravealts.RaveAltsPurchaseResult;
import ru.vidtu.ias.auth.ravealts.RaveAltsStock;
import ru.vidtu.ias.utils.GSONUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Standalone unit tests for RaveAlts API client parsing, formatting, and error handling.
 */
public final class RaveAltsClientTest {
    private RaveAltsClientTest() {
        throw new AssertionError("No instances.");
    }

    public static void main(String[] args) throws Exception {
        List<String> failures = new ArrayList<>();
        run("parseStock", RaveAltsClientTest::testParseStock, failures);
        run("parseKeyInfoAndRedaction", RaveAltsClientTest::testParseKeyInfoAndRedaction, failures);
        run("parsePurchaseAllFormats", RaveAltsClientTest::testParsePurchaseAllFormats, failures);
        run("parsePurchasePartialRefund", RaveAltsClientTest::testParsePurchasePartialRefund, failures);
        run("parsePurchaseValidatingAndRefunded", RaveAltsClientTest::testParsePurchaseValidatingAndRefunded, failures);
        run("parseAccountDataAndRedaction", RaveAltsClientTest::testParseAccountDataAndRedaction, failures);
        run("parseHistoryVariants", RaveAltsClientTest::testParseHistoryVariants, failures);
        run("errorMappingAndHttp200BodyErrors", RaveAltsClientTest::testErrorMappingAndHttp200BodyErrors, failures);
        run("payloadExtractionAndRawNormalization", RaveAltsClientTest::testPayloadExtractionAndRawNormalization, failures);
        run("purchaseAmountValidation", RaveAltsClientTest::testPurchaseAmountValidation, failures);
        run("formattingAndNullSafety", RaveAltsClientTest::testFormattingAndNullSafety, failures);
        run("findOrderMatching", RaveAltsClientTest::testFindOrderMatching, failures);

        int total = 12;
        int passed = total - failures.size();
        System.out.println(passed + "/" + total + " RaveAltsClient tests passed.");
        if (!failures.isEmpty()) {
            for (String failure : failures) {
                System.err.println("FAIL: " + failure);
            }
            System.exit(1);
        }
    }

    private static void run(String name, TestCase test, List<String> failures) {
        try {
            test.run();
            System.out.println("PASS " + name);
        } catch (Throwable t) {
            System.out.println("FAIL " + name + ": " + t.getMessage());
            failures.add(name + ": " + t.getMessage());
        }
    }

    private static void testParseStock() {
        String jsonStr = """
                {
                  "status": "success",
                  "stock": {
                    "donutsmp_1m": 4,
                    "unban_cookies": 15,
                    "hypixel_banned": 0
                  }
                }
                """;
        JsonObject json = GSONUtils.GSON.fromJson(jsonStr, JsonObject.class);
        RaveAltsStock stock = RaveAltsClient.parseStock(json);
        assertEquals(3, stock.items().size(), "stock items count");
        assertEquals(19, stock.totalCount(), "total stock count");
        assertEquals(2, stock.inStockTypeCount(), "in-stock type count");
        assertEquals(15, stock.countFor("unban_cookies"), "unban_cookies count");
        assertEquals("DonutSMP 1M", stock.items().get(0).displayName(), "formatted donutsmp_1m");
        assertEquals("Unban Cookies", stock.items().get(1).displayName(), "formatted unban_cookies");
    }

    private static void testParseKeyInfoAndRedaction() {
        String jsonStr = """
                {
                  "status": "success",
                  "available_credits": 500,
                  "required_credits": 0,
                  "request_summary": {
                    "key_checked": "rave_secret_api_key_987654",
                    "timestamp": 1700000000
                  },
                  "accounts": []
                }
                """;
        JsonObject json = GSONUtils.GSON.fromJson(jsonStr, JsonObject.class);
        RaveAltsKeyInfo info = RaveAltsClient.parseKeyInfo(json);
        assertEquals("500", info.formattedCredits(), "credits formatting");
        assertEquals(1700000000L, info.timestamp(), "timestamp mismatch");
        assertTrue(!info.keyMasked().contains("secret_api_key"), "raw key must be redacted");
        assertTrue(!info.toString().contains("secret_api_key"), "toString must never leak key");
    }

    private static void testParsePurchaseAllFormats() {
        String jsonStr = """
                {
                  "status": "success",
                  "request_summary": {
                    "order_id": "abc-123-def",
                    "account_type": "mixed_test",
                    "amount": 4,
                    "credits_removed": 200,
                    "refunded": 0
                  },
                  "accounts": [
                    { "email": "user1@example.com", "password": "secretPassword1" },
                    { "email": "user2@example.com", "password": "secretPassword2", "auth_token": "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjMifQ.fakesig" },
                    { "cookie": "login.live.com\\tFALSE\\t/\\tTRUE\\t3784011825\\t__Host-MSAAUTHP\\t11-M.C000_EXAMPLE.FAKE", "filename": "acc.txt" },
                    { "raw": "M.C512_BAY.0.U.MsaArtifacts.FAKE-TEST-REFRESH-TOKEN-12345678901234567890" }
                  ]
                }
                """;
        JsonObject json = GSONUtils.GSON.fromJson(jsonStr, JsonObject.class);
        RaveAltsPurchaseResult res = RaveAltsClient.parsePurchaseResult(json);
        assertTrue(res.isSuccess(), "status success");
        assertEquals("abc-123-def", res.orderId(), "order_id mismatch");
        assertEquals(4, res.accounts().size(), "accounts count");
        assertEquals(RaveAltsAccount.Format.EMAIL_PASS, res.accounts().get(0).format(), "format 0");
        assertEquals(RaveAltsAccount.Format.EMAIL_PASS_TOKEN, res.accounts().get(1).format(), "format 1");
        assertEquals(RaveAltsAccount.Format.COOKIE, res.accounts().get(2).format(), "format 2");
        assertEquals(RaveAltsAccount.Format.RAW, res.accounts().get(3).format(), "format 3");

        assertTrue(!res.accounts().get(0).isImportable(), "email:pass alone is not cookie/token importable");
        assertTrue(res.accounts().get(1).isImportable(), "email:pass:token is importable");
        assertTrue(res.accounts().get(2).isImportable(), "cookie is importable");
        assertTrue(res.accounts().get(3).isImportable(), "raw refresh token is importable");

        assertEquals(3, res.importablePayloads().size(), "3 importable payloads");
        assertEquals(2, res.emails().size(), "2 distinct emails");
        assertTrue(!res.accounts().get(0).safeLabel().contains("secretPassword1"), "safeLabel must never include password");
        assertTrue(!res.accounts().get(0).toString().contains("secretPassword1"), "toString must never include password");
    }

    private static void testParsePurchasePartialRefund() {
        String jsonStr = """
                {
                  "status": "success",
                  "request_summary": {
                    "order_id": "ord-partial",
                    "account_type": "email_pass",
                    "amount": 2,
                    "credits_removed": 150,
                    "refunded": 50
                  },
                  "accounts": [
                    { "email": "a@example.com", "password": "p1" },
                    { "email": "b@example.com", "password": "p2" }
                  ]
                }
                """;
        JsonObject json = GSONUtils.GSON.fromJson(jsonStr, JsonObject.class);
        RaveAltsPurchaseResult res = RaveAltsClient.parsePurchaseResult(json);
        assertTrue(res.isSuccess(), "status success");
        assertTrue(res.hasPartialRefund(), "should detect partial refund");
        assertTrue(!res.isRefunded(), "not fully refunded");
        assertEquals("50", RaveAltsClient.formatCredits(res.refunded()), "refunded credits");
    }

    private static void testParsePurchaseValidatingAndRefunded() {
        String validatingStr = """
                {
                  "status": "validating",
                  "request_summary": {
                    "order_id": "ord-val-1",
                    "account_type": "hypixel_unban",
                    "amount": 1,
                    "credits_removed": 50,
                    "refunded": 0
                  },
                  "accounts": []
                }
                """;
        RaveAltsPurchaseResult val = RaveAltsClient.parsePurchaseResult(GSONUtils.GSON.fromJson(validatingStr, JsonObject.class));
        assertTrue(val.isValidating(), "validating state");
        assertEquals("ord-val-1", val.orderId(), "validating order id");

        String refundedStr = """
                {
                  "status": "refunded",
                  "request_summary": {
                    "order_id": "ord-ref-1",
                    "account_type": "hypixel_unban",
                    "amount": 0,
                    "credits_removed": 50,
                    "refunded": 50
                  },
                  "accounts": []
                }
                """;
        RaveAltsPurchaseResult ref = RaveAltsClient.parsePurchaseResult(GSONUtils.GSON.fromJson(refundedStr, JsonObject.class));
        assertTrue(ref.isRefunded(), "refunded state");
        assertTrue(!ref.hasPartialRefund(), "full refund is not partial refund");
    }

    private static void testParseAccountDataAndRedaction() {
        String jsonStr = """
                {
                  "status": "success",
                  "data": {
                    "username": "SamplePlayer",
                    "hypixel": {
                      "rank": "VIP+",
                      "banned": false
                    },
                    "password": "should-never-display",
                    "pwd": "also-secret-pwd",
                    "api_key": "secret-api-key-val",
                    "api-key": "secret-hyphen-key",
                    "xsts": "secret-xsts-val",
                    "auth_token": "should-never-display-token",
                    "blob": "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjMifQ.fakesig",
                    "header": "Bearer eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiI0NTYifQ.bearersig",
                    "deep": {"a":{"b":{"c":{"d":{"e":{"f":{"g":{"h":{"i":"deep-secret"}}}}}}}}}
                  }
                }
                """;
        JsonObject json = GSONUtils.GSON.fromJson(jsonStr, JsonObject.class);
        RaveAltsAccountData data = RaveAltsClient.parseAccountData("user@example.com", json);
        assertEquals("SamplePlayer", data.fields().get("username"), "username field");
        assertEquals("VIP+", data.fields().get("hypixel.rank"), "nested rank field");
        assertEquals("false", data.fields().get("hypixel.banned"), "nested banned field");
        assertEquals("[redacted]", data.fields().get("password"), "password redacted in display map");
        assertEquals("[redacted]", data.fields().get("pwd"), "pwd redacted in display map");
        assertEquals("[redacted]", data.fields().get("api_key"), "api_key redacted in display map");
        assertEquals("[redacted]", data.fields().get("api-key"), "api-key redacted in display map");
        assertEquals("[redacted]", data.fields().get("xsts"), "xsts redacted in display map");
        assertEquals("[redacted]", data.fields().get("auth_token"), "token redacted in display map");
        assertEquals("[redacted]", data.fields().get("blob"), "jwt value redacted under generic key");
        assertEquals("[redacted]", data.fields().get("header"), "Bearer jwt value redacted under generic key");
        assertTrue(!data.rawJson().contains("should-never-display"), "rawJson must redact password");
        assertTrue(!data.rawJson().contains("also-secret-pwd"), "rawJson must redact pwd");
        assertTrue(!data.rawJson().contains("secret-api-key-val"), "rawJson must redact api_key");
        assertTrue(!data.rawJson().contains("secret-hyphen-key"), "rawJson must redact api-key");
        assertTrue(!data.rawJson().contains("secret-xsts-val"), "rawJson must redact xsts");
        assertTrue(!data.rawJson().contains("fakesig"), "rawJson must redact jwt values");
        assertTrue(!data.rawJson().contains("bearersig"), "rawJson must redact Bearer jwt values");
        assertTrue(!data.rawJson().contains("deep-secret"), "rawJson must truncate depth > 8");
        assertTrue(data.rawJson().contains("[truncated]"), "rawJson must mark deep truncation");
    }

    private static void testParseHistoryVariants() {
        String objStr = """
                {
                  "status": "success",
                  "history": [
                    {
                      "order_id": "h-1",
                      "account_type": "unban_cookies",
                      "status": "success",
                      "amount": 1,
                      "credits_removed": 25,
                      "refunded": 0,
                      "accounts": [
                        { "cookie": "login.live.com\\tFALSE\\t/\\tTRUE\\t3784011825\\t__Host-MSAAUTHP\\t11-M.C000_FAKE", "filename": "c.txt" }
                      ]
                    },
                    {
                      "order_id": "h-2",
                      "account_type": "hypixel_unban",
                      "status": "refunded",
                      "credits_removed": 25,
                      "refunded": 25,
                      "accounts": [
                        { "cookie": "login.live.com\\tFALSE\\t/\\tTRUE\\t3784011825\\t__Host-MSAAUTHP\\t11-M.C000_DEAD", "filename": "dead.txt" }
                      ]
                    }
                  ]
                }
                """;
        JsonElement root = GSONUtils.GSON.fromJson(objStr, JsonElement.class);
        List<RaveAltsHistoryEntry> entries = RaveAltsClient.parseHistory(root);
        assertEquals(2, entries.size(), "history count");
        assertEquals(1, entries.get(0).importablePayloads().size(), "success order importable");
        assertEquals(0, entries.get(1).importablePayloads().size(), "refunded order must not yield importable payloads");

        // Also accept top-level array response shape.
        String arrStr = """
                [
                  { "id": "arr-1", "product": "donutsmp_1m", "status": "validating", "cost": 12.5 }
                ]
                """;
        List<RaveAltsHistoryEntry> arrEntries = RaveAltsClient.parseHistory(GSONUtils.GSON.fromJson(arrStr, JsonElement.class));
        assertEquals(1, arrEntries.size(), "array history count");
        assertEquals("arr-1", arrEntries.get(0).orderId(), "array orderId");
        assertTrue(arrEntries.get(0).isValidating(), "array validating");
        assertEquals("12.5", RaveAltsClient.formatCredits(arrEntries.get(0).creditsRemoved()), "decimal cost");
    }

    private static void testErrorMappingAndHttp200BodyErrors() {
        assertEquals("ias.error.ravealts.invalidKey", RaveAltsClient.mapError("invalid_api_key", "Invalid API key", 200).translationKey(), "invalid_api_key");
        assertEquals("ias.error.ravealts.rateLimited", RaveAltsClient.mapError("rate_limited", "Too many", 200).translationKey(), "rate_limited");
        assertEquals("ias.error.ravealts.invalidInput", RaveAltsClient.mapError("invalid_input", "Bad", 200).translationKey(), "invalid_input");
        assertEquals("ias.error.ravealts.insufficientBalance", RaveAltsClient.mapError("insufficient_balance", "No credits", 200).translationKey(), "insufficient_balance");
        assertEquals("ias.error.ravealts.outOfStock", RaveAltsClient.mapError("out_of_stock", "Empty", 200).translationKey(), "out_of_stock");
        assertEquals("ias.error.ravealts.notFound", RaveAltsClient.mapError("not_found", "Missing", 200).translationKey(), "not_found");
        assertEquals("ias.error.ravealts.internalError", RaveAltsClient.mapError("internal_error", "Boom", 200).translationKey(), "internal_error");

        // Legacy /alts returns HTTP 200 with status="error".
        String bodyErr = """
                {
                  "status": "error",
                  "error_type": "insufficient_balance",
                  "message": "Not enough credits"
                }
                """;
        boolean threw = false;
        try {
            RaveAltsClient.parsePurchaseResult(GSONUtils.GSON.fromJson(bodyErr, JsonObject.class));
        } catch (RaveAltsException e) {
            threw = true;
            assertEquals("insufficient_balance", e.errorType(), "body error type");
            assertEquals("ias.error.ravealts.insufficientBalance", e.translationKey(), "body error translation key");
        }
        assertTrue(threw, "status=error JSON body must throw RaveAltsException");

        // Numeric success: 1 must NOT throw (Gson 2.2.4 getAsBoolean() quirk).
        JsonObject numericSuccess = GSONUtils.GSON.fromJson("{\"success\":1}", JsonObject.class);
        RaveAltsClient.checkBodyError(numericSuccess, 200);

        // Boolean success: false and bare {"error":"..."} must throw.
        boolean threwFalse = false;
        try {
            RaveAltsClient.checkBodyError(GSONUtils.GSON.fromJson("{\"success\":false,\"error\":\"API not found\"}", JsonObject.class), 200);
        } catch (RaveAltsException e) {
            threwFalse = true;
        }
        assertTrue(threwFalse, "success=false must throw");

        boolean threwBare = false;
        try {
            RaveAltsClient.checkBodyError(GSONUtils.GSON.fromJson("{\"error\":\"Something failed\"}", JsonObject.class), 200);
        } catch (RaveAltsException e) {
            threwBare = true;
        }
        assertTrue(threwBare, "bare error field must throw");
    }

    private static void testPayloadExtractionAndRawNormalization() {
        String rawTriple = "user@example.com:pass123:eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig";
        assertTrue(RaveAltsClient.looksLikeImportablePayload(rawTriple), "email:pass:jwt detected as importable");
        assertEquals("eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjMifQ.sig", RaveAltsClient.extractRawImportPayload(rawTriple), "jwt extracted from email:pass:jwt");

        String colonPass = "user@example.com:pa:ss:word:M.C512_BAY.0.U.MsaArtifacts.FAKE-TOKEN-12345678901234567890";
        assertTrue(RaveAltsClient.looksLikeImportablePayload(colonPass), "colon-in-password raw token detected");
        assertEquals("M.C512_BAY.0.U.MsaArtifacts.FAKE-TOKEN-12345678901234567890",
                RaveAltsClient.extractRawImportPayload(colonPass), "token extracted past colons in password");
        assertTrue(!RaveAltsClient.looksLikeImportablePayload("user@example.com:justapassword"), "plain email:pass is not importable");

        RaveAltsAccount malformed = new RaveAltsAccount(RaveAltsAccount.Format.EMAIL_PASS, "user@example.com:leakedPass", "", "", "", "", "");
        assertEquals("user@example.com", malformed.safeLabel(), "safeLabel must truncate at colon");
        assertEquals("user@example.com:leakedPass", malformed.credentialLine(), "empty password must not append trailing colon");

        RaveAltsAccount leadingColon = new RaveAltsAccount(RaveAltsAccount.Format.EMAIL_PASS, ":leakedPass", "", "", "", "", "");
        assertEquals("account", leadingColon.safeLabel(), "leading colon must fall back instead of empty string");
    }

    private static void testPurchaseAmountValidation() {
        RaveAltsClient client = new RaveAltsClient("dummy-key");
        boolean rejectedZero = false;
        try {
            client.purchase("unban_cookies", 0);
        } catch (IllegalArgumentException expected) {
            rejectedZero = true;
        }
        assertTrue(rejectedZero, "amount 0 must be rejected");

        boolean rejectedEleven = false;
        try {
            client.purchase("unban_cookies", 11);
        } catch (IllegalArgumentException expected) {
            rejectedEleven = true;
        }
        assertTrue(rejectedEleven, "amount 11 (>10) must be rejected");
    }

    private static void testFormattingAndNullSafety() {
        assertEquals("500", RaveAltsClient.formatCredits(500.0), "whole credits");
        assertEquals("12.5", RaveAltsClient.formatCredits(12.5), "half credits");
        assertEquals("12.75", RaveAltsClient.formatCredits(12.75), "quarter credits");
        assertEquals("DonutSMP 50M", RaveAltsClient.formatAccountType("donutsmp_50m"), "format donutsmp_50m");
        assertEquals("Hypixel Unban", RaveAltsClient.formatAccountType("hypixel_unban"), "format hypixel_unban");
        assertEquals("******", RaveAltsClient.maskApiKey("abcdefg"), "short keys <=12 chars fully masked");
        assertEquals("rav...789", RaveAltsClient.maskApiKey("rave_key_123456789"), "long key partially masked");

        JsonObject empty = new JsonObject();
        assertTrue(RaveAltsClient.parseStock(empty).items().isEmpty(), "empty stock");
        assertEquals(0.0, RaveAltsClient.parseKeyInfo(empty).availableCredits(), "empty key info");
        assertTrue(RaveAltsClient.parseHistory(empty).isEmpty(), "empty history");
        assertTrue(RaveAltsClient.parsePurchaseResult(empty).accounts().isEmpty(), "empty purchase");
    }

    private static void testFindOrderMatching() {
        List<RaveAltsHistoryEntry> entries = new ArrayList<>();
        entries.add(new RaveAltsHistoryEntry("old-1", "unban_cookies", "success", 1, 25, 0, 0, "", List.of()));
        entries.add(new RaveAltsHistoryEntry("new-2", "unban_cookies", "validating", 1, 25, 0, 0, "", List.of()));

        assertEquals("new-2", RaveAltsController.findOrder(entries, "new-2").orderId(), "exact orderId match");
        assertEquals(null, RaveAltsController.findOrder(entries, "missing-3"), "missing orderId must return null, not old order");
        assertEquals("old-1", RaveAltsController.findOrder(entries, "").orderId(), "empty orderId falls back to newest entry");
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (expected == null && actual == null) return;
        if (expected != null && expected.equals(actual)) return;
        throw new AssertionError(message + " (expected: " + expected + ", actual: " + actual + ")");
    }

    @FunctionalInterface
    private interface TestCase {
        void run() throws Exception;
    }
}
