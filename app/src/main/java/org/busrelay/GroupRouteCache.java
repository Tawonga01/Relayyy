package org.busrelay;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Remembers a verified group only for the same active notification key AND
 * matching sender-title evidence. Never trusts Android's cross-chat group key.
 */
final class GroupRouteCache {
    private static final long TTL_MS = 2L * 60 * 60 * 1000;
    private final Map<String, Route> routes = new HashMap<>();

    private static final class Route {
        final String group, senderTitle;
        long seenAt;
        Route(String group, String senderTitle, long now) {
            this.group = group; this.senderTitle = senderTitle; seenAt = now;
        }
    }

    void remember(String notificationKey, String group, String title, long now) {
        if (notificationKey == null || group == null) return;
        String senderTitle = GroupLabelMatcher.senderFromGroupTitle(title, group);
        routes.put(notificationKey, new Route(group, senderTitle, now));
        prune(now);
    }

    String known(String notificationKey, String currentTitle, List<String> allowed, long now) {
        Route route = routes.get(notificationKey);
        if (route == null) return null;
        String currentGroup = GroupNames.find(route.group, allowed);
        if (currentGroup == null || now - route.seenAt > TTL_MS || now < route.seenAt) {
            routes.remove(notificationKey);
            return null;
        }
        // Plain sender-title updates are accepted only if the same sender was
        // observed alongside this explicitly validated group on this key.
        if (route.senderTitle.isEmpty() || currentTitle == null ||
            !route.senderTitle.equalsIgnoreCase(currentTitle.trim())) {
            return null;
        }
        route.seenAt = now;
        return currentGroup;
    }

    void forget(String notificationKey) { routes.remove(notificationKey); }
    void clear() { routes.clear(); }

    void prune(long now) {
        Iterator<Map.Entry<String, Route>> iterator = routes.entrySet().iterator();
        while (iterator.hasNext()) {
            Route route = iterator.next().getValue();
            if (now < route.seenAt || now - route.seenAt > TTL_MS) iterator.remove();
        }
    }
}
