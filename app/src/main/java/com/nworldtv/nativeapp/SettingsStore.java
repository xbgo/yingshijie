package com.nworldtv.nativeapp;

import android.content.Context;
import android.content.SharedPreferences;

import com.nworldtv.nativeapp.ui.AppThemeMode;

public final class SettingsStore {
    private static final String PREFS_NAME = "nworld-preferences";
    private static final String KEY_SSID = "ssid";
    private static final String KEY_PASSWORD = "password";
    private static final String KEY_DEVICE = "device";
    private static final String KEY_PHONE = "phone";
    private static final String KEY_BACKGROUND = "background";
    private static final String KEY_FLOATING = "floating";
    private static final String KEY_THEME = "theme";
    private static final String DEFAULT_DEVICE_NAME = "领克OSN车机";

    private final SharedPreferences prefs;

    public SettingsStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public String ssid() {
        return prefs.getString(KEY_SSID, "").trim();
    }

    public String password() {
        return prefs.getString(KEY_PASSWORD, "");
    }

    public String deviceName() {
        String name = prefs.getString(KEY_DEVICE, "").trim();
        return name.isEmpty() ? DEFAULT_DEVICE_NAME : name;
    }

    public String phone() {
        return prefs.getString(KEY_PHONE, "").trim();
    }

    public boolean background() {
        return prefs.getBoolean(KEY_BACKGROUND, true);
    }

    public boolean floating() {
        return prefs.getBoolean(KEY_FLOATING, true) && background();
    }

    public AppThemeMode themeMode() {
        return AppThemeMode.fromKey(prefs.getString(KEY_THEME, AppThemeMode.DEFAULT.key()));
    }

    public void save(String ssid, String password, String device, String phone,
                     boolean background, boolean floating) {
        save(ssid, password, device, phone, background, floating, themeMode());
    }

    public void save(String ssid, String password, String device, String phone,
                     boolean background, boolean floating, AppThemeMode themeMode) {
        AppThemeMode resolvedTheme = themeMode == null ? AppThemeMode.DEFAULT : themeMode;
        prefs.edit()
                .putString(KEY_SSID, ssid == null ? "" : ssid)
                .putString(KEY_PASSWORD, password == null ? "" : password)
                .putString(KEY_DEVICE, device == null ? "" : device)
                .putString(KEY_PHONE, phone == null ? "" : phone)
                .putBoolean(KEY_BACKGROUND, background)
                .putBoolean(KEY_FLOATING, floating && background)
                .putString(KEY_THEME, resolvedTheme.key())
                .apply();
    }
}
