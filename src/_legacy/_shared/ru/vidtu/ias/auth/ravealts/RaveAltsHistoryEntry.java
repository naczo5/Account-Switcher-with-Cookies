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
import java.util.List;
import java.util.Objects;

/**
 * A recent purchase entry returned by {@code GET /alts/history}.
 */
public final class RaveAltsHistoryEntry {
    private final String orderId;
    private final String accountType;
    private final String status;
    private final int amount;
    private final double creditsRemoved;
    private final double refunded;
    private final long timestamp;
    private final String timestampText;
    private final List<RaveAltsAccount> accounts;

    public RaveAltsHistoryEntry(String orderId, String accountType, String status, int amount,
                                double creditsRemoved, double refunded, long timestamp,
                                String timestampText, List<RaveAltsAccount> accounts) {
        this.orderId = orderId != null ? orderId : "";
        this.accountType = accountType != null ? accountType : "";
        this.status = status != null ? status : "";
        this.amount = Math.max(0, amount);
        this.creditsRemoved = creditsRemoved;
        this.refunded = refunded;
        this.timestamp = timestamp;
        this.timestampText = timestampText != null ? timestampText : "";
        this.accounts = accounts != null ? Collections.unmodifiableList(accounts) : Collections.<RaveAltsAccount>emptyList();
    }

    public String orderId() {
        return this.orderId;
    }

    public String accountType() {
        return this.accountType;
    }

    public String status() {
        return this.status;
    }

    public int amount() {
        return this.amount;
    }

    public double creditsRemoved() {
        return this.creditsRemoved;
    }

    public double refunded() {
        return this.refunded;
    }

    public long timestamp() {
        return this.timestamp;
    }

    public String timestampText() {
        return this.timestampText;
    }

    public List<RaveAltsAccount> accounts() {
        return this.accounts;
    }

    public boolean isValidating() {
        return "validating".equalsIgnoreCase(this.status) || "pending".equalsIgnoreCase(this.status);
    }

    public boolean isRefunded() {
        return "refunded".equalsIgnoreCase(this.status);
    }

    public boolean hasPartialRefund() {
        return !isRefunded() && this.refunded > 0.0;
    }

    public List<String> importablePayloads() {
        if (isRefunded()) {
            return Collections.emptyList();
        }
        return RaveAltsClient.extractImportablePayloads(this.accounts);
    }

    public List<String> emails() {
        return RaveAltsClient.extractEmails(this.accounts);
    }

    public List<String> credentialLines() {
        return RaveAltsClient.extractCredentialLines(this.accounts);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsHistoryEntry that = (RaveAltsHistoryEntry) o;
        return amount == that.amount
                && Double.compare(that.creditsRemoved, creditsRemoved) == 0
                && Double.compare(that.refunded, refunded) == 0
                && timestamp == that.timestamp
                && Objects.equals(orderId, that.orderId)
                && Objects.equals(accountType, that.accountType)
                && Objects.equals(status, that.status)
                && Objects.equals(timestampText, that.timestampText)
                && Objects.equals(accounts, that.accounts);
    }

    @Override
    public int hashCode() {
        return Objects.hash(orderId, accountType, status, amount, creditsRemoved, refunded, timestamp, timestampText, accounts);
    }

    @Override
    public String toString() {
        return "RaveAltsHistoryEntry[orderId=" + orderId + ", accountType=" + accountType
                + ", status=" + status + ", accounts=" + accounts.size() + "]";
    }
}
