package com.nworldtv.nativeapp;

import android.content.Context;
import android.content.SharedPreferences;

final class SettingsStore {
    private final SharedPreferences prefs;
    SettingsStore(Context context) { prefs = context.getSharedPreferences("nworld-preferences", Context.MODE_PRIVATE); }
    String ssid() { return prefs.getString("ssid", "").trim(); }
    String password() { return prefs.getString("password", ""); }
    String deviceName() { String name = prefs.getString("device", "").trim(); return name.isEmpty() ? "领克OSN车机" : name; }
    String phone() { return prefs.getString("phone", "").trim(); }
    boolean background() { return prefs.getBoolean("background", true); }
    boolean floating() { return prefs.getBoolean("floating", true) && background(); }
    void save(String ssid, String password, String device, String phone, boolean background, boolean floating) {
        prefs.edit().putString("ssid", ssid).putString("password", password).putString("device", device)
            .putString("phone", phone).putBoolean("background", background).putBoolean("floating", floating && background).apply();
    }
}
