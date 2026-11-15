package org.busrelay;

import java.util.List;
import java.util.regex.Pattern;

/** Conservative matching against WhatsApp's conversation/title metadata only. */
final class GroupLabelMatcher {
    private GroupLabelMatcher() { }

    static String conversation(String label, List<String> allowed) {
        String direct = GroupNames.find(label, allowed);
        if (direct != null) return direct;
        if (label == null) return null;
        for (String group : allowed) {
            String prefix = Pattern.quote(group);
            if (Pattern.compile("^" + prefix +
                " \\((?:\\d+|\\d+ (?:new )?messages?)\\)$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(label.trim()).matches()) {
                return group;
            }
        }
        return null;
    }

    static String title(String label, List<String> allowed) {
        String match = conversation(label, allowed);
        if (match != null) return match;
        if (label == null) return null;

        int at = label.lastIndexOf(" @ ");
        if (at > 0) {
            match = conversation(label.substring(at + 3).trim(), allowed);
            if (match != null) return match;
        }

        int open = label.lastIndexOf(" (");
        if (open > 0 && label.endsWith(")")) {
            match = conversation(label.substring(open + 2, label.length() - 1), allowed);
            if (match != null) return match;
        }
        return null;
    }

    /** Only a previously observed sender suffix can establish a cached route. */
    static String senderFromGroupTitle(String title, String group) {
        if (title == null || group == null) return "";
        String trimmed = title.trim();
        String atSuffix = " @ " + group;
        if (trimmed.length() > atSuffix.length() &&
            trimmed.regionMatches(true, trimmed.length() - atSuffix.length(),
                atSuffix, 0, atSuffix.length())) {
            return trimmed.substring(0, trimmed.length() - atSuffix.length()).trim();
        }
        String parenthetical = " (" + group + ")";
        if (trimmed.length() > parenthetical.length() &&
            trimmed.regionMatches(true, trimmed.length() - parenthetical.length(),
                parenthetical, 0, parenthetical.length())) {
            return trimmed.substring(0, trimmed.length() - parenthetical.length()).trim();
        }
        return "";
    }

    static boolean hasExplicitDifferentTitle(String label) {
        if (label == null) return false;
        return label.contains(" @ ") || (label.indexOf(" (") > 0 && label.endsWith(")"));
    }
}
