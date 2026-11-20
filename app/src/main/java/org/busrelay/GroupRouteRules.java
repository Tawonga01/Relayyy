package org.busrelay;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

/** Pure-Java rules for one exact group -> one explicitly configured HTTPS URL. */
final class GroupRouteRules {
    private GroupRouteRules() { }

    static boolean validHttps(String value) {
        if (value == null) return false;
        try {
            URI uri = new URI(value.trim());
            return "https".equalsIgnoreCase(uri.getScheme()) &&
                uri.getHost() != null && uri.getUserInfo() == null &&
                uri.getFragment() == null && uri.getPort() != 0;
        } catch (Exception ex) { return false; }
    }

    static String check(List<String> groups, List<String> endpoints, boolean enabled) {
        if (groups.size() != endpoints.size())
            return "Each group must have exactly one webhook URL.";
        if (enabled && groups.isEmpty())
            return "Add at least one group and webhook URL.";
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < groups.size(); i++) {
            String group = groups.get(i) == null ? "" : groups.get(i).trim();
            String url = endpoints.get(i);
            if (group.isEmpty() || group.contains("\n") || group.contains("\r"))
                return "Enter one complete group name per route (no line breaks).";
            if (!seen.add(group.toLowerCase(Locale.ROOT)))
                return "Each WhatsApp group may appear only once: " + group;
            if (!validHttps(url))
                return "A valid HTTPS webhook URL is required for: " + group;
        }
        return null;
    }

    static String endpointFor(String group, List<String> groups, List<String> endpoints) {
        if (group == null || groups.size() != endpoints.size()) return "";
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).equalsIgnoreCase(group) && validHttps(endpoints.get(i)))
                return endpoints.get(i);
        }
        return "";
    }
}
