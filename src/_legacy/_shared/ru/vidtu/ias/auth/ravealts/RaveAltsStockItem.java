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
 * A single account type entry from {@code GET /alts/stock}.
 */
public final class RaveAltsStockItem {
    private final String type;
    private final String displayName;
    private final int count;

    public RaveAltsStockItem(String type, String displayName, int count) {
        this.type = type != null ? type : "";
        this.displayName = displayName != null && !displayName.isEmpty() ? displayName : this.type;
        this.count = Math.max(0, count);
    }

    public String type() {
        return this.type;
    }

    public String displayName() {
        return this.displayName;
    }

    public int count() {
        return this.count;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsStockItem that = (RaveAltsStockItem) o;
        return count == that.count && Objects.equals(type, that.type) && Objects.equals(displayName, that.displayName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, displayName, count);
    }

    @Override
    public String toString() {
        return "RaveAltsStockItem[type=" + type + ", count=" + count + "]";
    }
}
