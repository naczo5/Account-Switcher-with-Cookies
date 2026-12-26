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

package ru.vidtu.ias.auth.provider;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Shared Java 8 HTTP and JSON helper utilities used by external account provider clients.
 */
public final class ProviderHttp {
    /**
     * Standard connection/read timeout in milliseconds.
     */
    public static final int TIMEOUT_MS = 15000;

    /**
     * Browser-like User-Agent shared across provider REST API clients.
     */
    public static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 CookieIAS/3.5.4";

    private ProviderHttp() {
        throw new AssertionError("No instances.");
    }

    /**
     * Opens a pre-configured JSON {@link HttpURLConnection} without following redirects.
     */
    public static HttpURLConnection openJsonConnection(String method, String urlStr,
                                                       int connectTimeoutMs, int readTimeoutMs) throws IOException {
        URL url = new URL(urlStr);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod(method);
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(connectTimeoutMs);
        conn.setReadTimeout(readTimeoutMs);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Accept", "application/json");
        return conn;
    }

    /**
     * Trims trailing slashes from an API base URL, falling back to {@code defaultUrl} when blank.
     */
    public static String normalizeBaseUrl(String baseUrl, String defaultUrl) {
        String normalized = (baseUrl != null && !baseUrl.trim().isEmpty()) ? baseUrl.trim() : defaultUrl;
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    /**
     * Reads an entire UTF-8 stream and closes it. Returns an empty string when {@code is == null}.
     */
    public static String readStream(InputStream is) throws IOException {
        if (is == null) return "";
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            is.close();
        }
    }

    /**
     * Joins lines with {@code \n} for clipboard export (Java 8 compatible).
     */
    public static String joinLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    public static String optString(JsonObject obj, String key, String def) {
        if (obj == null || !obj.has(key)) return def;
        JsonElement elem = obj.get(key);
        return (elem != null && !elem.isJsonNull() && elem.isJsonPrimitive()) ? elem.getAsString() : def;
    }

    public static String optNullableString(JsonObject obj, String key) {
        return optString(obj, key, null);
    }

    public static long optLong(JsonObject obj, String key, long def) {
        if (obj == null || !obj.has(key)) return def;
        JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull() || !elem.isJsonPrimitive()) return def;
        try {
            return elem.getAsLong();
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static int optInt(JsonObject obj, String key, int def) {
        if (obj == null || !obj.has(key)) return def;
        JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull() || !elem.isJsonPrimitive()) return def;
        try {
            return elem.getAsInt();
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static Integer optNullableInt(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) return null;
        JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull() || !elem.isJsonPrimitive()) return null;
        try {
            return elem.getAsInt();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static double optDouble(JsonObject obj, String key, double def) {
        if (obj == null || !obj.has(key)) return def;
        JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull() || !elem.isJsonPrimitive()) return def;
        try {
            return elem.getAsDouble();
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static boolean optBoolean(JsonObject obj, String key, boolean def) {
        if (obj == null || !obj.has(key)) return def;
        JsonElement elem = obj.get(key);
        if (elem == null || elem.isJsonNull() || !elem.isJsonPrimitive()) return def;
        try {
            return elem.getAsBoolean();
        } catch (Exception e) {
            return def;
        }
    }
}
