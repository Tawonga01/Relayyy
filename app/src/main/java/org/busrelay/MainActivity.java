package org.busrelay;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.text.DateFormat;
import java.time.Instant;
import java.util.Date;

public final class MainActivity extends Activity {
    private EditText groupsField, urlField;
    private Switch enabledSwitch, clearSwitch, titleFallbackSwitch, keepAliveSwitch;
    private TextView statusView;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(18);
        root.setPadding(padding, padding, padding, padding);
        scroll.addView(root);
        root.addView(label("Bus Relay · v0.5", 22));
        root.addView(label("Selected WhatsApp groups → HTTPS webhook", 14));
        root.addView(label("WhatsApp group names — one exact name per line", 16));
        groupsField = new EditText(this);
        groupsField.setSingleLine(false);
        groupsField.setMinLines(3);
        groupsField.setMaxLines(10);
        groupsField.setHint("Morning Bus Updates\nAfternoon Bus Updates");
        groupsField.setText(RelayConfig.groupsText(this));
        root.addView(groupsField);

        root.addView(label("Webhook URL (HTTPS only)", 16));
        urlField = new EditText(this);
        urlField.setSingleLine(true);
        urlField.setHint("https://webhook.site/your-unique-id");
        urlField.setText(RelayConfig.endpoint(this));
        root.addView(urlField);

        enabledSwitch = new Switch(this);
        enabledSwitch.setText("Forward notifications from selected WhatsApp groups");
        enabledSwitch.setChecked(RelayConfig.enabled(this));
        root.addView(enabledSwitch);

        titleFallbackSwitch = new Switch(this);
        titleFallbackSwitch.setText("Allow notification-title fallback for group matching");
        titleFallbackSwitch.setChecked(RelayConfig.allowTitleFallback(this));
        root.addView(titleFallbackSwitch);
        root.addView(label("Fallback may match a contact with the same name as a selected group. Use distinctive group names.", 12));

        clearSwitch = new Switch(this);
        clearSwitch.setText("Clear matching notifications after successful delivery");
        clearSwitch.setChecked(RelayConfig.clearAfterSend(this));
        root.addView(clearSwitch);
        root.addView(label("Leave clearing OFF until several consecutive messages have worked.", 12));

        keepAliveSwitch = new Switch(this);
        keepAliveSwitch.setText("Keep Bus Relay running (persistent notification)");
        keepAliveSwitch.setChecked(RelayConfig.keepAlive(this));
        root.addView(keepAliveSwitch);
        root.addView(label("Recommended for Xiaomi: keeps a visible ongoing service while forwarding is enabled. Uses some extra battery; Android may still restrict background operation.", 12));

        Button save = button("Save settings", root);
        save.setOnClickListener(v -> saveSettings());
        Button access = button("Grant / check notification access", root);
        access.setOnClickListener(v ->
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        Button test = button("Send DUMMY message to webhook", root);
        test.setOnClickListener(v -> sendSynthetic());
        Button refresh = button("Refresh diagnostics", root);
        refresh.setOnClickListener(v -> refreshStatus());
        statusView = label("", 14);
        root.addView(statusView);
        root.addView(label("Slack webhook addresses automatically display group, sender, timestamps, and the original JSON. Other HTTPS webhooks receive the original JSON unchanged.", 12));
        root.addView(label("sent_at is UTC (Z). Check time_source: messaging_style is the message timestamp exposed by WhatsApp; notification_when and notification_post_time are notification timestamps, not verified send times.", 12));
        root.addView(label("Webhook.site is a third-party service. Test with dummy groups only before forwarding private messages.", 12));
        setContentView(scroll);
        refreshStatus();
        if (RelayConfig.enabled(this)) {
            ListenerRecoveryJob.schedule(this);
            RelayKeepAliveService.startIfEnabled(this);
            BusNotificationListener.recoverOrScan(this);
        }
    }

    private TextView label(String text, int sp) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(sp);
        view.setPadding(0, dp(6), 0, dp(7));
        return view;
    }
    private Button button(String text, LinearLayout root) {
        Button button = new Button(this);
        button.setText(text);
        root.addView(button);
        return button;
    }
    private int dp(int value) {
        return (int)(getResources().getDisplayMetrics().density * value + 0.5f);
    }

    private void saveSettings() {
        String groups = groupsField.getText().toString().trim();
        String url = urlField.getText().toString().trim();
        if (enabledSwitch.isChecked() && GroupNames.parse(groups).isEmpty()) {
            Toast.makeText(this, "Enter at least one exact group name", Toast.LENGTH_LONG).show();
            return;
        }
        if ((!url.isEmpty() || enabledSwitch.isChecked()) && !RelayConfig.validHttps(url)) {
            Toast.makeText(this, "An HTTPS webhook URL is required", Toast.LENGTH_LONG).show();
            return;
        }
        RelayConfig.save(this, groups, url, enabledSwitch.isChecked(),
            clearSwitch.isChecked(), titleFallbackSwitch.isChecked(), keepAliveSwitch.isChecked());
        ListenerRecoveryJob.schedule(this);
        RelayKeepAliveService.startIfEnabled(this);
        if (RelayConfig.enabled(this)) {
            DeliveryJob.schedule(this);
            BusNotificationListener.recoverOrScan(this);
        }
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
        refreshStatus();
    }

    private void sendSynthetic() {
        String url = urlField.getText().toString().trim();
        if (!RelayConfig.validHttps(url)) {
            Toast.makeText(this, "Enter HTTPS webhook URL first", Toast.LENGTH_LONG).show();
            return;
        }
        JSONObject json = new JSONObject();
        long now = System.currentTimeMillis();
        try {
            json.put("source", "bus_relay_android");
            json.put("test", true);
            json.put("event_id", "dummy-" + now);
            json.put("group", "TEST ONLY");
            json.put("sender", "");
            json.put("text", "BUS 12 delayed 10 minutes — dummy message, no real chat data");
            json.put("sent_at", Instant.ofEpochMilli(now).toString());
            json.put("message_time_ms", now);
            json.put("time_source", "synthetic");
            json.put("captured_at", Instant.ofEpochMilli(now).toString());
            json.put("completeness", "synthetic");
        } catch (org.json.JSONException ignored) { return; }
        RelayConfig.status(this, "Sending dummy webhook...");
        refreshStatus();
        new Thread(() -> {
            DeliveryJob.PostResult result = DeliveryJob.post(url, json.toString());
            RelayConfig.status(this, result.ok ?
                "Dummy delivered (HTTP " + result.status + ")" :
                "Dummy failed (code " + result.status + ")");
            runOnUiThread(this::refreshStatus);
        }, "dummy-webhook-test").start();
    }

    private void refreshStatus() {
        OutboxDb db = new OutboxDb(this);
        int pending = db.count();
        db.close();
        String access = "Unknown";
        if (Build.VERSION.SDK_INT >= 27) {
            android.app.NotificationManager manager =
                getSystemService(android.app.NotificationManager.class);
            access = manager != null && manager.isNotificationListenerAccessGranted(
                new ComponentName(this, BusNotificationListener.class)) ?
                "Granted" : "Not granted";
        }
        long time = RelayConfig.prefs(this).getLong("status_at", 0);
        String last = RelayConfig.prefs(this).getString("status", "No sends yet");
        statusView.setText("Notification access: " + access +
            "\nSelected groups: " + RelayConfig.groups(this).size() +
            "\nWhatsApp notification updates: " + RelayConfig.prefs(this).getLong("whatsapp_events", 0) +
            "\nMatched notification updates: " + RelayConfig.prefs(this).getLong("matched_events", 0) +
            "\nMessages queued since upgrade: " + RelayConfig.prefs(this).getLong("captured_messages", 0) +
            "\nMatched updates without new text: " + RelayConfig.prefs(this).getLong("matched_no_new", 0) +
            "\nPending webhook sends: " + pending +
            "\nLast result: " + last +
            (time == 0 ? "" : "\nAt: " +
                DateFormat.getDateTimeInstance().format(new Date(time))));
    }
}
