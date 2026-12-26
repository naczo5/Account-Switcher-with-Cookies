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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Extended cached account validation data returned by {@code POST /alts/purchase/get-account-data}.
 * Cached for up to 24 hours after validation on the RaveAlts backend.
 */
public final class RaveAltsAccountData {
    private final String status;
    private final String email;
    private final Map<String, String> fields;
    private final String rawJson;

    public RaveAltsAccountData(String status, String email, Map<String, String> fields, String rawJson) {
        this.status = status != null ? status : "success";
        this.email = email != null ? email : "";
        this.fields = fields != null
                ? Collections.unmodifiableMap(new LinkedHashMap<String, String>(fields))
                : Collections.<String, String>emptyMap();
        this.rawJson = rawJson != null ? rawJson : "{}";
    }

    public String status() {
        return this.status;
    }

    public String email() {
        return this.email;
    }

    public Map<String, String> fields() {
        return this.fields;
    }

    public String rawJson() {
        return this.rawJson;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsAccountData that = (RaveAltsAccountData) o;
        return Objects.equals(status, that.status)
                && Objects.equals(email, that.email)
                && Objects.equals(fields, that.fields)
                && Objects.equals(rawJson, that.rawJson);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, email, fields, rawJson);
    }

    @Override
    public String toString() {
        return "RaveAltsAccountData[status=" + status + ", email=" + email + ", fields=" + fields.size() + "]";
    }
}
