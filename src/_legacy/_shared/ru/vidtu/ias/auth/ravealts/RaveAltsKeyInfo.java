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
 * API key metadata and credit balance returned by {@code GET /alts/key-info}.
 */
public final class RaveAltsKeyInfo {
    private final String status;
    private final double availableCredits;
    private final double requiredCredits;
    private final String keyMasked;
    private final long timestamp;

    public RaveAltsKeyInfo(String status, double availableCredits, double requiredCredits, String keyChecked, long timestamp) {
        this.status = status != null ? status : "success";
        this.availableCredits = availableCredits;
        this.requiredCredits = requiredCredits;
        this.keyMasked = RaveAltsClient.maskApiKey(keyChecked);
        this.timestamp = timestamp;
    }

    public String status() {
        return this.status;
    }

    public double availableCredits() {
        return this.availableCredits;
    }

    public double requiredCredits() {
        return this.requiredCredits;
    }

    /**
     * Redacted representation of {@code request_summary.key_checked}. Never contains the full key.
     */
    public String keyMasked() {
        return this.keyMasked;
    }

    public long timestamp() {
        return this.timestamp;
    }

    public String formattedCredits() {
        return RaveAltsClient.formatCredits(this.availableCredits);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsKeyInfo that = (RaveAltsKeyInfo) o;
        return Double.compare(that.availableCredits, availableCredits) == 0
                && Double.compare(that.requiredCredits, requiredCredits) == 0
                && timestamp == that.timestamp
                && Objects.equals(status, that.status)
                && Objects.equals(keyMasked, that.keyMasked);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, availableCredits, requiredCredits, keyMasked, timestamp);
    }

    @Override
    public String toString() {
        return "RaveAltsKeyInfo[status=" + status + ", availableCredits=" + formattedCredits() + ", key=" + keyMasked + "]";
    }
}
