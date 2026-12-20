package com.nworldtv.nativeapp.ui;

import java.util.Locale;

/** User-selectable UI themes: vibrant colorful default or dark sapphire crystal glass. */
public enum AppThemeMode {
    DEFAULT("default", "默认彩色"),
    GLASS("glass", "暗晶玻璃");

    private final String key;
    private final String label;

    AppThemeMode(String key, String label) {
        this.key = key;
        this.label = label;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    public boolean isGlass() {
        return this == GLASS;
    }

    public static AppThemeMode fromKey(String key) {
        if (key == null) {
            return DEFAULT;
        }
        String normalized = key.trim().toLowerCase(Locale.US);
        return GLASS.key.equals(normalized) ? GLASS : DEFAULT;
    }
}
