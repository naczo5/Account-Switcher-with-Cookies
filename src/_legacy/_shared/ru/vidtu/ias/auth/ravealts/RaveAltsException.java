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

/**
 * Exception thrown when a RaveAlts API call fails or returns an error payload.
 */
public class RaveAltsException extends RuntimeException {
    private final String errorType;
    private final int httpStatus;
    private final String translationKey;
    private final Object[] args;

    public RaveAltsException(String message, String translationKey, Object... args) {
        super(message);
        this.errorType = null;
        this.httpStatus = 0;
        this.translationKey = translationKey;
        this.args = args != null ? args : new Object[0];
    }

    public RaveAltsException(String message, Throwable cause, String translationKey, Object... args) {
        super(message, cause);
        this.errorType = null;
        this.httpStatus = 0;
        this.translationKey = translationKey;
        this.args = args != null ? args : new Object[0];
    }

    private RaveAltsException(String message, Throwable cause, String errorType, int httpStatus, String translationKey, Object[] args) {
        super(message, cause);
        this.errorType = errorType;
        this.httpStatus = httpStatus;
        this.translationKey = translationKey;
        this.args = args != null ? args : new Object[0];
    }

    public static RaveAltsException apiError(String message, String errorType, int httpStatus, String translationKey, Object... args) {
        return new RaveAltsException(message, null, errorType, httpStatus, translationKey, args);
    }

    public String errorType() {
        return this.errorType;
    }

    public int httpStatus() {
        return this.httpStatus;
    }

    public String translationKey() {
        return this.translationKey;
    }

    public Object[] args() {
        return this.args;
    }
}
