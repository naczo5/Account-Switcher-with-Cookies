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
 * Result of {@code POST /alts/purchase}, including validation/refund summary and delivered accounts.
 */
public final class RaveAltsPurchaseResult {
    private final String status;
    private final String orderId;
    private final String accountType;
    private final int amount;
    private final double creditsRemoved;
    private final double refunded;
    private final List<RaveAltsAccount> accounts;

    public RaveAltsPurchaseResult(String status, String orderId, String accountType, int amount,
                                  double creditsRemoved, double refunded, List<RaveAltsAccount> accounts) {
        this.status = status != null ? status : "success";
        this.orderId = orderId != null ? orderId : "";
        this.accountType = accountType != null ? accountType : "";
        this.amount = Math.max(0, amount);
        this.creditsRemoved = creditsRemoved;
        this.refunded = refunded;
        this.accounts = accounts != null ? Collections.unmodifiableList(accounts) : Collections.<RaveAltsAccount>emptyList();
    }

    public String status() {
        return this.status;
    }

    public String orderId() {
        return this.orderId;
    }

    public String accountType() {
        return this.accountType;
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

    public List<RaveAltsAccount> accounts() {
        return this.accounts;
    }

    public boolean isSuccess() {
        return "success".equalsIgnoreCase(this.status);
    }

    public boolean isValidating() {
        return "validating".equalsIgnoreCase(this.status);
    }

    public boolean isRefunded() {
        return "refunded".equalsIgnoreCase(this.status);
    }

    public boolean hasPartialRefund() {
        return !isRefunded() && this.refunded > 0.0;
    }

    public List<String> importablePayloads() {
        return RaveAltsClient.extractImportablePayloads(this.accounts);
    }

    public List<String> emails() {
        return RaveAltsClient.extractEmails(this.accounts);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsPurchaseResult that = (RaveAltsPurchaseResult) o;
        return amount == that.amount
                && Double.compare(that.creditsRemoved, creditsRemoved) == 0
                && Double.compare(that.refunded, refunded) == 0
                && Objects.equals(status, that.status)
                && Objects.equals(orderId, that.orderId)
                && Objects.equals(accountType, that.accountType)
                && Objects.equals(accounts, that.accounts);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, orderId, accountType, amount, creditsRemoved, refunded, accounts);
    }

    @Override
    public String toString() {
        return "RaveAltsPurchaseResult[status=" + status + ", orderId=" + orderId
                + ", accountType=" + accountType + ", amount=" + amount
                + ", accounts=" + accounts.size() + ", refunded=" + RaveAltsClient.formatCredits(refunded) + "]";
    }
}
