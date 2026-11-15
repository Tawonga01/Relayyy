package org.busrelay;

import android.app.Notification;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.StatusBarNotification;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads only Android notification extras, never WhatsApp's chat database. */
final class NotificationReader {
    private NotificationReader() {}
    static final class Captured {
        final String id, payload;
        Captured(String id, String payload) { this.id=id; this.payload=payload; }
    }
    static final class Batch {
        final List<Captured> messages;
        final String signature;
        Batch(List<Captured> messages, String signature) {
            this.messages=messages; this.signature=signature;
        }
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
    static String hash(String raw) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            return sb.toString();
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    static boolean belongsToGroup(StatusBarNotification sbn, String group, boolean titleFallback) {
        if (sbn == null || !"com.whatsapp".equals(sbn.getPackageName())) return false;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || sbn.isOngoing()) return false;
        String expected = group.trim();
        String conversation = str(n.extras, Notification.EXTRA_CONVERSATION_TITLE);
        if (!conversation.isEmpty()) return conversation.equalsIgnoreCase(expected);
        if (!titleFallback) return false;
        String title = str(n.extras, Notification.EXTRA_TITLE);
        return title.equalsIgnoreCase(expected) ||
            title.toLowerCase(Locale.ROOT).endsWith(" @ " + expected.toLowerCase(Locale.ROOT));
    }
    static String signature(StatusBarNotification sbn) {
        Bundle e = sbn.getNotification().extras;
        StringBuilder sb = new StringBuilder(sbn.getKey());
        for (String key : new String[]{Notification.EXTRA_TITLE, Notification.EXTRA_TEXT,
            Notification.EXTRA_BIG_TEXT, Notification.EXTRA_CONVERSATION_TITLE})
            sb.append('\u0000').append(str(e,key));
        Parcelable[] arr = e == null ? null : e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (arr != null) for (Parcelable p : arr) {
            if (p instanceof Bundle) {
                Bundle b = (Bundle)p;
                sb.append('\u0000').append(str(b,"text")).append('\u0000')
                  .append(sender(b)).append('\u0000').append(b.getLong("time",0));
            }
        }
        return hash(sb.toString());
    }
    static Batch extract(StatusBarNotification sbn, String group) {
        Bundle extras = sbn.getNotification().extras;
        String signature = signature(sbn);
        List<Captured> messages = new ArrayList<>();
        Parcelable[] arr = extras == null ? null : extras.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (arr != null) {
            for (Parcelable p : arr) {
                if (!(p instanceof Bundle)) continue;
                Bundle b = (Bundle)p;
                String body = str(b,"text");
                if (body.isEmpty()) continue;
                long time = b.getLong("time",0);
                if (time <= 0) time = sbn.getPostTime();
                messages.add(make(group,sender(b),body,time,"messaging_style"));
            }
        }
        if (messages.isEmpty()) {
            String body = str(extras,Notification.EXTRA_BIG_TEXT);
            String method = "expanded_text";
            if (body.isEmpty()) { body = str(extras,Notification.EXTRA_TEXT); method="notification_text"; }
            if (!body.isEmpty() && !body.matches("(?i)\\d+ (new )?messages?"))
                messages.add(make(group,"",body,sbn.getPostTime(),method));
        }
        return new Batch(messages,signature);
    }
    private static Captured make(String group, String sender, String text, long time, String extraction) {
        String id = hash(group+"\u0000"+sender+"\u0000"+time+"\u0000"+text);
        JSONObject json = new JSONObject();
        try {
            json.put("source","bus_relay_android");
            json.put("event_id",id);
            json.put("group",group);
            json.put("sender",sender);
            json.put("text",text);
            json.put("message_time_ms",time);
            json.put("extraction",extraction);
            json.put("completeness","unverified_notification_content");
        } catch (org.json.JSONException ex) { throw new IllegalStateException(ex); }
        return new Captured(id,json.toString());
    }
}
