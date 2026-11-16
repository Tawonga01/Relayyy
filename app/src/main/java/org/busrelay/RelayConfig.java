package org.busrelay;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URI;
import java.util.List;

final class RelayConfig {
    private static final String FILE = "bus_relay_settings";
    private RelayConfig() { }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }
    static boolean keepAlive(Context c) { return prefs(c).getBoolean("keep_alive", true); }
    static boolean clearAfterSend(Context c) { return prefs(c).getBoolean("clear", false); }
    static boolean allowTitleFallback(Context c) {
        return prefs(c).getBoolean("title_fallback", true);
    }

    /** Preserve the original single-group setting when upgrading from v0.1. */
    static String groupsText(Context c) {
        SharedPreferences p = prefs(c);
        return p.contains("groups") ? p.getString("groups", "") : p.getString("group", "");
    }
    static List<String> groups(Context c) { return GroupNames.parse(groupsText(c)); }
    static String endpoint(Context c) { return prefs(c).getString("endpoint", "").trim(); }

    static boolean validHttps(String input) {
        if (input == null) return false;
        try {
            URI u = new URI(input.trim());
            return "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null &&
                u.getUserInfo() == null && u.getFragment() == null && u.getPort() != 0;
        } catch (Exception e) { return false; }
    }

    static void save(Context c, String groups, String endpoint, boolean enabled,
                     boolean clear, boolean titleFallback, boolean keepAlive) {
        prefs(c).edit().putString("groups", groups.trim()).remove("group")
            .putString("endpoint", endpoint.trim()).putBoolean("enabled", enabled)
            .putBoolean("keep_alive", keepAlive)
            .putBoolean("clear", clear).putBoolean("title_fallback", titleFallback).apply();
    }

    static void status(Context c, String text) {
        prefs(c).edit().putString("status", text)
            .putLong("status_at", System.currentTimeMillis()).apply();
    }

    /** Counts events, never stores notification message content in preferences. */
    static void bump(Context c, String counter) {
        SharedPreferences p = prefs(c);
        p.edit().putLong(counter, p.getLong(counter, 0) + 1).apply();
    }
}
