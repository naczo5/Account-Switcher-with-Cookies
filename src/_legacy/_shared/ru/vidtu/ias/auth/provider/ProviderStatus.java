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

/**
 * UI-independent status banner message produced by provider controllers.
 * Rendered as a {@code Component} in modern builds and as a formatted {@code String} + RGB color in 1.8.9.
 */
public final class ProviderStatus {
    public enum Tone {
        INFO(0xFFFF55),
        SUCCESS(0x55FF55),
        WARNING(0xFFAA00),
        ERROR(0xFF5555);

        private final int rgb;

        Tone(int rgb) {
            this.rgb = rgb;
        }

        public int rgb() {
            return this.rgb;
        }
    }

    public static final ProviderStatus EMPTY = new ProviderStatus(Tone.INFO, null, "", new Object[0]);

    private final Tone tone;
    private final String translationKey;
    private final String literal;
    private final Object[] args;

    private ProviderStatus(Tone tone, String translationKey, String literal, Object[] args) {
        this.tone = tone != null ? tone : Tone.INFO;
        this.translationKey = translationKey;
        this.literal = literal != null ? literal : "";
        this.args = args != null ? args : new Object[0];
    }

    public static ProviderStatus translatable(Tone tone, String key, Object... args) {
        return new ProviderStatus(tone, key, "", args);
    }

    public static ProviderStatus literal(Tone tone, String text) {
        return new ProviderStatus(tone, null, text, new Object[0]);
    }

    public static ProviderStatus fromThrowable(Throwable t, String translationKey, Object[] args) {
        if (translationKey != null && !translationKey.isEmpty()) {
            return translatable(Tone.ERROR, translationKey, args);
        }
        if (t == null) {
            return literal(Tone.ERROR, "Unknown error");
        }
        String msg = t.getMessage();
        return literal(Tone.ERROR, (msg != null && !msg.isEmpty()) ? msg : t.toString());
    }

    public Tone tone() {
        return this.tone;
    }

    public String translationKey() {
        return this.translationKey;
    }

    public String literal() {
        return this.literal;
    }

    public Object[] args() {
        return this.args;
    }

    public boolean isTranslatable() {
        return this.translationKey != null && !this.translationKey.isEmpty();
    }

    public boolean isEmpty() {
        return !isTranslatable() && this.literal.isEmpty();
    }
}
