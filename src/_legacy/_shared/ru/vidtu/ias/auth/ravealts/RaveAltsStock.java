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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Current stock counts per account type returned by {@code GET /alts/stock}.
 */
public final class RaveAltsStock {
    private final String status;
    private final Map<String, Integer> stock;
    private final List<RaveAltsStockItem> items;

    public RaveAltsStock(String status, Map<String, Integer> stock) {
        this.status = status != null ? status : "success";
        Map<String, Integer> copy = new LinkedHashMap<String, Integer>();
        List<RaveAltsStockItem> itemList = new ArrayList<RaveAltsStockItem>();
        if (stock != null) {
            for (Map.Entry<String, Integer> entry : stock.entrySet()) {
                if (entry.getKey() == null || entry.getKey().trim().isEmpty()) continue;
                int count = entry.getValue() != null ? Math.max(0, entry.getValue()) : 0;
                copy.put(entry.getKey(), count);
                itemList.add(new RaveAltsStockItem(entry.getKey(), RaveAltsClient.formatAccountType(entry.getKey()), count));
            }
        }
        this.stock = Collections.unmodifiableMap(copy);
        this.items = Collections.unmodifiableList(itemList);
    }

    public String status() {
        return this.status;
    }

    public Map<String, Integer> stock() {
        return this.stock;
    }

    public List<RaveAltsStockItem> items() {
        return this.items;
    }

    public int countFor(String accountType) {
        Integer count = this.stock.get(accountType);
        return count != null ? count : 0;
    }

    public int totalCount() {
        int total = 0;
        for (Integer count : this.stock.values()) {
            if (count != null && count > 0) {
                total += count;
            }
        }
        return total;
    }

    public int inStockTypeCount() {
        int types = 0;
        for (Integer count : this.stock.values()) {
            if (count != null && count > 0) {
                types++;
            }
        }
        return types;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RaveAltsStock that = (RaveAltsStock) o;
        return Objects.equals(status, that.status) && Objects.equals(stock, that.stock);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, stock);
    }

    @Override
    public String toString() {
        return "RaveAltsStock[status=" + status + ", types=" + stock.size() + ", total=" + totalCount() + "]";
    }
}
