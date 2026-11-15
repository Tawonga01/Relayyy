package org.busrelay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/** Exact, case-insensitive allowlist; one WhatsApp group name per line. */
final class GroupNames {
    private GroupNames() { }

    static List<String> parse(String raw) {
        LinkedHashMap<String, String> unique = new LinkedHashMap<>();
        if (raw != null) {
            for (String entry : raw.split("\\r?\\n")) {
                String name = entry.trim();
                if (!name.isEmpty()) unique.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
            }
        }
        return new ArrayList<>(unique.values());
    }

    static String find(String candidate, List<String> allowlist) {
        if (candidate == null) return null;
        String name = candidate.trim();
        for (String allowed : allowlist) {
            if (allowed.equalsIgnoreCase(name)) return allowed;
        }
        return null;
    }
}
