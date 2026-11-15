package org.busrelay;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URI;

final class RelayConfig {
    private static final String FILE = "bus_relay_settings";
    private RelayConfig() { }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(FILE, Context.MODE_PRIVATE); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }
    static boolean clearAfterSend(Context c) { return prefs(c).getBoolean("clear", false); }
    static boolean allowTitleFallback(Context c) { return prefs(c).getBoolean("title_fallback", true); }
    static String group(Context c) { return prefs(c).getString("group", "").trim(); }
    static String endpoint(Context c) { return prefs(c).getString("endpoint", "").trim(); }
    static boolean validHttps(String input) {
        if (input == null) return false;
        try {
            URI u = new URI(input.trim());
            return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null &&
                u.getUserInfo() == null && u.getFragment() == null && u.getPort() != 0;
        } catch (Exception e) { return false; }
    }
    static void save(Context c, String group, String endpoint, boolean enabled,
                     boolean clear, boolean titleFallback) {
        prefs(c).edit().putString("group", group.trim()).putString("endpoint", endpoint.trim())
            .putBoolean("enabled", enabled).putBoolean("clear", clear)
            .putBoolean("title_fallback", titleFallback).apply();
    }
    static void status(Context c, String text) {
        prefs(c).edit().putString("status", text).putLong("status_at", System.currentTimeMillis()).apply();
    }
}
