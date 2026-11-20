package org.busrelay;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Settings and per-group HTTPS routing. A destination is required for every group. */
final class RelayConfig {
    private static final String FILE = "bus_relay_settings";
    private static final String ROUTES = "routes_json";
    private RelayConfig() { }

    static final class Route {
        final String group;
        final String endpoint;
        Route(String group, String endpoint) {
            this.group = group == null ? "" : group.trim();
            this.endpoint = endpoint == null ? "" : endpoint.trim();
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
    static boolean enabled(Context c) { return prefs(c).getBoolean("enabled", false); }
    static boolean keepAlive(Context c) { return prefs(c).getBoolean("keep_alive", true); }
    static boolean clearAfterSend(Context c) { return prefs(c).getBoolean("clear", false); }
    static boolean allowTitleFallback(Context c) {
        return prefs(c).getBoolean("title_fallback", true);
    }

    /**
     * Existing v0.5 installations had one endpoint for all configured groups.
     * Show those entries prefilled, so a new APK does not silently lose routes.
     */
    static List<Route> routes(Context c) {
        SharedPreferences p = prefs(c);
        List<Route> result = new ArrayList<>();
        if (p.contains(ROUTES)) {
            try {
                JSONArray array = new JSONArray(p.getString(ROUTES, "[]"));
                for (int i = 0; i < array.length(); i++) {
                    JSONObject entry = array.optJSONObject(i);
                    if (entry == null) continue;
                    String group = entry.optString("group", "").trim();
                    String endpoint = entry.optString("endpoint", "").trim();
                    if (!group.isEmpty()) result.add(new Route(group, endpoint));
                }
            } catch (org.json.JSONException ignored) { /* Fail closed. */ }
            return result;
        }

        String legacyGroups = p.contains("groups") ?
            p.getString("groups", "") : p.getString("group", "");
        String legacyEndpoint = p.getString("endpoint", "").trim();
        for (String group : GroupNames.parse(legacyGroups))
            result.add(new Route(group, legacyEndpoint));
        return result;
    }

    static List<String> groups(Context c) {
        List<String> names = new ArrayList<>();
        for (Route route : routes(c)) {
            if (validHttps(route.endpoint)) names.add(route.group);
        }
        return names;
    }

    static String endpointForGroup(Context c, String group) {
        if (group == null) return "";
        for (Route route : routes(c)) {
            if (route.group.equalsIgnoreCase(group) && validHttps(route.endpoint))
                return route.endpoint;
        }
        return "";
    }

    /** Used only for schema migration of pre-v0.6 queued messages. */
    static String legacyEndpoint(Context c) {
        return prefs(c).getString("endpoint", "").trim();
    }

    static boolean validHttps(String input) {
        return GroupRouteRules.validHttps(input);
    }

    static String validateRoutes(List<Route> routes, boolean forwardingEnabled) {
        List<String> names = new ArrayList<>();
        List<String> endpoints = new ArrayList<>();
        for (Route route : routes) {
            names.add(route.group);
            endpoints.add(route.endpoint);
        }
        return GroupRouteRules.check(names, endpoints, forwardingEnabled);
    }

    static void save(Context c, List<Route> routes, boolean enabled,
                     boolean clear, boolean titleFallback, boolean keepAlive) {
        if (validateRoutes(routes, enabled) != null)
            throw new IllegalArgumentException("All group destinations must be configured");
        JSONArray array = new JSONArray();
        StringBuilder legacyGroups = new StringBuilder();
        for (Route route : routes) {
            JSONObject entry = new JSONObject();
            try {
                entry.put("group", route.group);
                entry.put("endpoint", route.endpoint);
            } catch (org.json.JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
            array.put(entry);
            if (legacyGroups.length() > 0) legacyGroups.append('\n');
            legacyGroups.append(route.group);
        }
        // Keep old keys only for safe v0.5 outbox migration and downgrade context.
        prefs(c).edit().putString(ROUTES, array.toString())
            .putString("groups", legacyGroups.toString())
            .putBoolean("enabled", enabled)
            .putBoolean("keep_alive", keepAlive)
            .putBoolean("clear", clear)
            .putBoolean("title_fallback", titleFallback)
            .apply();
    }

    static void status(Context c, String text) {
        prefs(c).edit().putString("status", text)
            .putLong("status_at", System.currentTimeMillis()).apply();
    }

    static void bump(Context c, String counter) {
        SharedPreferences p = prefs(c);
        p.edit().putLong(counter, p.getLong(counter, 0) + 1).apply();
    }
}
