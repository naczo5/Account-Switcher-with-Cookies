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

import java.util.Objects;

/**
 * A delivered RaveAlts account entry in any of the four documented formats:
 * {@code email:pass}, {@code email:pass:token}, {@code cookie / file}, or {@code raw}.
 */
public final class RaveAltsAccount {
    public enum Format {
        EMAIL_PASS,
        EMAIL_PASS_TOKEN,
        COOKIE,
        RAW
    }

    private final Format format;
    private final String email;
    private final String password;
    private final String authToken;
    private final String cookie;
    private final String filename;
    private final String raw;

    public RaveAltsAccount(Format format, String email, String password, String authToken,
                           String cookie, String filename, String raw) {
        this.format = format != null ? format : Format.RAW;
        this.email = email != null ? email : "";
        this.password = password != null ? password : "";
        this.authToken = authToken != null ? authToken : "";
        this.cookie = cookie != null ? cookie : "";
        this.filename = filename != null ? filename : "";
        this.raw = raw != null ? raw : "";
    }

    public Format format() {
        return this.format;
    }

    public String email() {
        return this.email;
    }

    public String password() {
        return this.password;
    }

    public String authToken() {
        return this.authToken;
    }

    public String cookie() {
        return this.cookie;
    }

    public String filename() {
        return this.filename;
    }

    public String raw() {
        return this.raw;
    }

    public boolean hasEmail() {
        return !this.email.trim().isEmpty();
    }

    /**
     * Returns a cookie or token payload suitable for IAS's Cookie/Token importer, or {@code null}
     * if this account only carries non-token credentials (such as {@code email:pass}).
     */
    public String importPayload() {
        if (!this.cookie.trim().isEmpty()) {
            return this.cookie.trim();
        }
        if (!this.authToken.trim().isEmpty()) {
            return this.authToken.trim();
        }
        if (!this.raw.trim().isEmpty() && RaveAltsClient.looksLikeImportablePayload(this.raw)) {
            return RaveAltsClient.extractRawImportPayload(this.raw);
        }
        return null;
    }

    public boolean isImportable() {
        return importPayload() != null;
    }

    /**
     * Returns a clipboard-ready representation of this delivered account.
     */
    public String credentialLine() {
        if (this.format == Format.COOKIE && !this.cookie.isEmpty()) {
            return this.cookie;
        }
        if (this.format == Format.EMAIL_PASS_TOKEN && !this.email.isEmpty()) {
            return this.email + ":" + this.password + ":" + this.authToken;
        }
        if (this.format == Format.EMAIL_PASS && !this.email.isEmpty()) {
            return this.password.isEmpty() ? this.email : (this.email + ":" + this.password);
        }
        if (!this.raw.isEmpty()) {
            return this.raw;
        }
        if (!this.cookie.isEmpty()) {
            return this.cookie;
        }
        if (!this.authToken.isEmpty()) {
            return this.authToken;
        }
        if (!this.email.isEmpty()) {
            return this.password.isEmpty() ? this.email : (this.email + ":" + this.password);
        }
        return "";
    }

    /**
     * Safe UI label that never includes passwords, cookies, or access/refresh tokens.
     * Truncates at {@code :} so malformed {@code email:password} strings never leak credentials.
     */
    public String safeLabel() {
        if (hasEmail()) {
            String clean = stripAfterColon(this.email.trim());
            if (!clean.isEmpty()) return clean;
        }
        if (!this.filename.trim().isEmpty()) {
            String clean = stripAfterColon(this.filename.trim());
            if (!clean.isEmpty()) return clean;
        }
        if (this.format == Format.COOKIE) {
            return "cookie";
        }
        if (this.format == Format.EMAIL_PASS_TOKEN) {
            return "token";
        }
        return "account";
    }

    private static String stripAfterColon(String text) {
        int colon = text.indexOf(':');
        return colon >= 0 ? text.substring(0, colon).trim() : text;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsAccount that = (RaveAltsAccount) o;
        return format == that.format
                && Objects.equals(email, that.email)
                && Objects.equals(password, that.password)
                && Objects.equals(authToken, that.authToken)
                && Objects.equals(cookie, that.cookie)
                && Objects.equals(filename, that.filename)
                && Objects.equals(raw, that.raw);
    }

    @Override
    public int hashCode() {
        return Objects.hash(format, email, password, authToken, cookie, filename, raw);
    }

    @Override
    public String toString() {
        return "RaveAltsAccount[format=" + format + ", label=" + safeLabel() + ", importable=" + isImportable() + "]";
    }
}
