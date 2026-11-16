package org.busrelay;

import android.app.Notification;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;
import org.json.JSONObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads only exposed Android notification extras, not WhatsApp's chat database. */
final class NotificationReader {
    private NotificationReader() { }

    static final class Captured {
        final String id, payload;
        Captured(String id, String payload) { this.id = id; this.payload = payload; }
    }
    static final class Batch {
        final List<Captured> messages;
        final String signature;
        Batch(List<Captured> messages, String signature) {
            this.messages = messages; this.signature = signature;
        }
    }
    private static final class Part {
        final String sender, body, extraction, timeSource;
        final long time;
        Part(String sender, String body, long time, String extraction, String timeSource) {
            this.sender = sender; this.body = body; this.time = time;
            this.extraction = extraction; this.timeSource = timeSource;
        }
        boolean hasMessageTimestamp() { return "messaging_style".equals(timeSource); }
    }

    static boolean isWhatsApp(StatusBarNotification sbn) {
        return sbn != null && ("com.whatsapp".equals(sbn.getPackageName()) ||
            "com.whatsapp.w4b".equals(sbn.getPackageName()));
    }

    private static String str(Bundle extras, String key) {
        if (extras == null) return "";
        try {
            CharSequence v = extras.getCharSequence(key);
            return v == null ? "" : v.toString().trim();
        } catch (RuntimeException ex) { return ""; }
    }

    private static String sender(Bundle b) {
        String v = str(b, "sender");
        if (!v.isEmpty()) return v;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                android.app.Person p = b.getParcelable("sender_person");
                if (p != null && p.getName() != null) return p.getName().toString();
            } catch (RuntimeException ignored) { }
        }
        return "";
    }

    /** Read group identities only from notification metadata, never message text. */
    static String matchingGroup(StatusBarNotification sbn, List<String> configured,
                                boolean titleFallback) {
        if (!eligibleChild(sbn) || configured.isEmpty()) return null;
        Bundle extras = sbn.getNotification().extras;
        String conversation = str(extras, Notification.EXTRA_CONVERSATION_TITLE);
        if (!conversation.isEmpty()) {
            // An explicit but unrecognised conversation name must override any
            // previously remembered group for the same notification key.
            return GroupLabelMatcher.conversation(conversation, configured);
        }
        if (!titleFallback) return null;
        return GroupLabelMatcher.title(str(extras, Notification.EXTRA_TITLE), configured);
    }

    static boolean eligibleChild(StatusBarNotification sbn) {
        if (!isWhatsApp(sbn)) return false;
        Notification n = sbn.getNotification();
        return n != null && (n.flags & Notification.FLAG_GROUP_SUMMARY) == 0 &&
            !sbn.isOngoing();
    }

    static boolean conflictsWithRememberedGroup(StatusBarNotification sbn,
                                               List<String> configured) {
        if (!eligibleChild(sbn)) return true;
        Bundle extras = sbn.getNotification().extras;
        String conversation = str(extras, Notification.EXTRA_CONVERSATION_TITLE);
        if (!conversation.isEmpty()) {
            return GroupLabelMatcher.conversation(conversation, configured) == null;
        }
        String title = str(extras, Notification.EXTRA_TITLE);
        return GroupLabelMatcher.hasExplicitDifferentTitle(title) &&
            GroupLabelMatcher.title(title, configured) == null;
    }

    static String signature(StatusBarNotification sbn) {
        Notification n = sbn.getNotification();
        Bundle e = n.extras;
        StringBuilder fingerprint = new StringBuilder(sbn.getKey());
        for (String key : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT,
            Notification.EXTRA_BIG_TEXT, Notification.EXTRA_CONVERSATION_TITLE}) {
            fingerprint.append('\u0000').append(str(e, key));
        }
        fingerprint.append('\u0000').append(n.when);
        Parcelable[] messages = e == null ? null : e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (messages != null) for (Parcelable p : messages) {
            if (p instanceof Bundle) {
                Bundle b = (Bundle) p;
                fingerprint.append('\u0000').append(str(b, "text"))
                    .append('\u0000').append(sender(b))
                    .append('\u0000').append(b.getLong("time", 0));
            }
        }
        try {
            CharSequence[] lines = e == null ? null : e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if (lines != null) for (CharSequence line : lines) {
                fingerprint.append('\u0000').append(line == null ? "" : line.toString());
            }
        } catch (RuntimeException ignored) { }
        return MessageKeys.hash(fingerprint.toString());
    }

    private static long fallbackTime(StatusBarNotification sbn) {
        long when = sbn.getNotification().when;
        return when > 0 ? when : sbn.getPostTime();
    }
    private static String fallbackTimeSource(StatusBarNotification sbn) {
        return sbn.getNotification().when > 0 ? "notification_when" : "notification_post_time";
    }
    private static boolean isSummaryText(String body) {
        return body.matches("(?i)\\d+ (new )?messages?") ||
            body.matches("(?i)\\d+ messages? from \\d+ chats?");
    }

    static Batch extract(StatusBarNotification sbn, String group) {
        Bundle extras = sbn.getNotification().extras;
        List<Part> pieces = new ArrayList<>();
        Parcelable[] messages = extras == null ? null :
            extras.getParcelableArray(Notification.EXTRA_MESSAGES);

        // WhatsApp may update the same notification with an array of messages.
        // Walk EVERY entry, then let stable IDs filter already-delivered entries.
        if (messages != null) for (Parcelable p : messages) {
            if (!(p instanceof Bundle)) continue;
            Bundle b = (Bundle) p;
            String body = str(b, "text");
            if (body.isEmpty()) continue;
            long rawTime = b.getLong("time", 0);
            boolean hasTime = rawTime > 0;
            pieces.add(new Part(sender(b), body,
                hasTime ? rawTime : fallbackTime(sbn),
                "messaging_style", hasTime ? "messaging_style" : fallbackTimeSource(sbn)));
        }

        if (pieces.isEmpty()) {
            // Older WhatsApp/MIUI notifications can expose multiple text lines.
            CharSequence[] lines = null;
            try {
                lines = extras == null ? null : extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            } catch (RuntimeException ignored) { }
            if (lines != null) for (CharSequence item : lines) {
                String line = item == null ? "" : item.toString().trim();
                if (!line.isEmpty() && !isSummaryText(line)) {
                    pieces.add(new Part("", line, fallbackTime(sbn), "text_lines",
                        fallbackTimeSource(sbn)));
                }
            }
        }

        if (pieces.isEmpty()) {
            String body = str(extras, Notification.EXTRA_BIG_TEXT);
            String extraction = "expanded_text";
            if (body.isEmpty()) {
                body = str(extras, Notification.EXTRA_TEXT);
                extraction = "notification_text";
            }
            if (!body.isEmpty() && !isSummaryText(body)) {
                pieces.add(new Part("", body, fallbackTime(sbn), extraction,
                    fallbackTimeSource(sbn)));
            }
        }

        Map<String, Integer> seenInBatch = new HashMap<>();
        List<Captured> captured = new ArrayList<>();
        for (Part part : pieces) {
            String duplicateKey = part.sender + "\u0000" + part.body + "\u0000" +
                (part.hasMessageTimestamp() ? String.valueOf(part.time) : "no-message-time");
            int occurrence = seenInBatch.containsKey(duplicateKey) ?
                seenInBatch.get(duplicateKey) : 0;
            seenInBatch.put(duplicateKey, occurrence + 1);
            String id = MessageKeys.id(group, part.sender, part.body, part.time,
                part.hasMessageTimestamp(), sbn.getKey(), occurrence);
            captured.add(make(id, group, part, sbn.getPostTime()));
        }
        return new Batch(captured, signature(sbn));
    }

    private static Captured make(String id, String group, Part part, long notificationPostTime) {
        JSONObject json = new JSONObject();
        try {
            json.put("source", "bus_relay_android");
            json.put("event_id", id);
            json.put("group", group);
            json.put("sender", part.sender);
            json.put("text", part.body);
            json.put("sent_at", Instant.ofEpochMilli(part.time).toString());
            json.put("message_time_ms", part.time);
            json.put("time_source", part.timeSource);
            json.put("notification_posted_at", Instant.ofEpochMilli(notificationPostTime).toString());
            json.put("captured_at", Instant.now().toString());
            json.put("extraction", part.extraction);
            json.put("completeness", "unverified_notification_content");
        } catch (org.json.JSONException ex) { throw new IllegalStateException(ex); }
        return new Captured(id, json.toString());
    }
}
