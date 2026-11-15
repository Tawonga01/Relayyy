package org.busrelay;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Stable event identity across repeated notifications and notification updates. */
final class MessageKeys {
    private MessageKeys() { }

    static String id(String group, String sender, String body, long timestamp,
                     boolean hasMessageTimestamp, String notificationKey, int occurrence) {
        String raw;
        if (hasMessageTimestamp) {
            // Keep the v0.1 ID scheme so upgrading does not resend old messages.
            raw = group + "\u0000" + sender + "\u0000" + timestamp + "\u0000" + body;
        } else {
            // Post times can change on notification updates; do not use them as the ID.
            raw = "notification\u0000" + group + "\u0000" + notificationKey +
                "\u0000" + sender + "\u0000" + body;
        }
        if (occurrence > 0) raw += "\u0000repeat:" + occurrence;
        return hash(raw);
    }

    static String hash(String raw) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256")
                .digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : bytes) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return hex.toString();
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
}
