package org.busrelay;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.net.URI;
import java.text.DateFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.json.JSONObject;

/** Compact home screen; explicit editor for each group -> one HTTPS webhook. */
public final class MainActivity extends Activity {
    private static final int INK = Color.rgb(27, 40, 54);
    private static final int MUTED = Color.rgb(93, 104, 118);
    private static final int BG = Color.rgb(246, 248, 250);
    private static final int ACCENT = Color.rgb(29, 105, 95);
    private static final int LINE = Color.rgb(225, 231, 236);

    private final List<RelayConfig.Route> routes = new ArrayList<>();
    private LinearLayout routeList, advancedPanel;
    private Switch enabledSwitch, titleFallbackSwitch, clearSwitch, keepAliveSwitch;
    private TextView routeCount, statusView, detailView;
    private Button advancedButton, saveButton;
    private boolean dirty;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        routes.addAll(RelayConfig.routes(this));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = column();
        root.setPadding(dp(18), dp(20), dp(18), dp(28));
        scroll.addView(root);

        root.addView(label("Bus Relay  ·  v0.7", 26, INK, true));
        root.addView(label("Selected WhatsApp groups → their own webhooks", 13, MUTED, false));
        addSpace(root, 14);

        LinearLayout control = panel();
        enabledSwitch = new Switch(this);
        enabledSwitch.setText("Forward bus updates");
        enabledSwitch.setTextSize(16);
        enabledSwitch.setTextColor(INK);
        enabledSwitch.setChecked(RelayConfig.enabled(this));
        control.addView(enabledSwitch);
        control.addView(label("Only notifications from the groups listed below.", 12, MUTED, false));
        root.addView(control);
        addSpace(root, 18);

        LinearLayout header = row();
        TextView routesTitle = label("Group destinations", 18, INK, true);
        header.addView(routesTitle, new LinearLayout.LayoutParams(0, -2, 1));
        Button add = smallButton("+ Add group");
        header.addView(add);
        root.addView(header);
        routeCount = label("", 12, MUTED, false);
        root.addView(routeCount);
        addSpace(root, 8);

        routeList = column();
        root.addView(routeList);

        addSpace(root, 14);
        saveButton = button("Save changes");
        saveButton.setTextColor(Color.WHITE);
        saveButton.setBackground(round(ACCENT, ACCENT, 11));
        saveButton.setOnClickListener(v -> save());
        root.addView(saveButton, new LinearLayout.LayoutParams(-1, dp(49)));

        addSpace(root, 16);
        LinearLayout connection = panel();
        connection.addView(label("Connection", 15, INK, true));
        statusView = label("", 13, MUTED, false);
        connection.addView(statusView);
        root.addView(connection);

        addSpace(root, 12);
        advancedButton = button("Advanced settings  ▾");
        advancedButton.setTextColor(INK);
        advancedButton.setBackground(round(Color.WHITE, LINE, 10));
        root.addView(advancedButton, new LinearLayout.LayoutParams(-1, dp(45)));

        advancedPanel = column();
        advancedPanel.setVisibility(View.GONE);
        LinearLayout advancedInner = panel();
        titleFallbackSwitch = new Switch(this);
        titleFallbackSwitch.setText("Allow title fallback");
        titleFallbackSwitch.setChecked(RelayConfig.allowTitleFallback(this));
        advancedInner.addView(titleFallbackSwitch);
        advancedInner.addView(label("Use if WhatsApp shows group names in notification titles.", 12, MUTED, false));

        clearSwitch = new Switch(this);
        clearSwitch.setText("Clear delivered notifications");
        clearSwitch.setChecked(RelayConfig.clearAfterSend(this));
        advancedInner.addView(clearSwitch);
        advancedInner.addView(label("Recommended OFF while testing.", 12, MUTED, false));

        keepAliveSwitch = new Switch(this);
        keepAliveSwitch.setText("Keep Bus Relay running");
        keepAliveSwitch.setChecked(RelayConfig.keepAlive(this));
        advancedInner.addView(keepAliveSwitch);
        advancedInner.addView(label("Recommended ON for Xiaomi. Shows a persistent notification.", 12, MUTED, false));

        Button access = button("Open notification access settings");
        access.setOnClickListener(v -> startActivity(
            new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        advancedInner.addView(access);
        Button refresh = button("Refresh status");
        refresh.setOnClickListener(v -> refreshStatus());
        advancedInner.addView(refresh);
        detailView = label("", 12, MUTED, false);
        advancedInner.addView(detailView);

        advancedPanel.addView(advancedInner);
        root.addView(advancedPanel);
        advancedButton.setOnClickListener(v -> {
            boolean expand = advancedPanel.getVisibility() != View.VISIBLE;
            advancedPanel.setVisibility(expand ? View.VISIBLE : View.GONE);
            advancedButton.setText(expand ? "Advanced settings  ▴" : "Advanced settings  ▾");
        });

        add.setOnClickListener(v -> editRoute(-1));
        enabledSwitch.setOnCheckedChangeListener((b, checked) -> markDirty());
        titleFallbackSwitch.setOnCheckedChangeListener((b, checked) -> markDirty());
        clearSwitch.setOnCheckedChangeListener((b, checked) -> markDirty());
        keepAliveSwitch.setOnCheckedChangeListener((b, checked) -> markDirty());

        setContentView(scroll);
        renderRoutes();
        refreshStatus();
        if (RelayConfig.enabled(this)) {
            ListenerRecoveryJob.schedule(this);
            RelayKeepAliveService.startIfEnabled(this);
            BusNotificationListener.recoverOrScan(this);
        }
    }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }
    private LinearLayout row() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private LinearLayout panel() {
        LinearLayout v = column();
        v.setPadding(dp(15), dp(12), dp(15), dp(12));
        v.setBackground(round(Color.WHITE, LINE, 12));
        return v;
    }
    private GradientDrawable round(int fill, int stroke, int radius) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(radius));
        bg.setStroke(dp(1), stroke);
        return bg;
    }
    private TextView label(String text, int size, int color, boolean strong) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (strong) v.setTypeface(null, Typeface.BOLD);
        v.setPadding(0, dp(4), 0, dp(4));
        return v;
    }
    private Button button(String text) {
        Button v = new Button(this);
        v.setText(text);
        v.setAllCaps(false);
        return v;
    }
    private Button smallButton(String text) {
        Button v = button(text);
        v.setTextSize(13);
        return v;
    }
    private int dp(int amount) {
        return (int) (amount * getResources().getDisplayMetrics().density + 0.5f);
    }
    private void addSpace(LinearLayout root, int pixels) {
        View v = new View(this);
        root.addView(v, new LinearLayout.LayoutParams(1, dp(pixels)));
    }

    private void renderRoutes() {
        routeList.removeAllViews();
        routeCount.setText(routes.size() + (routes.size() == 1 ? " group" : " groups") +
            " configured. Every group requires its own HTTPS destination.");
        if (routes.isEmpty()) {
            LinearLayout empty = panel();
            empty.addView(label("No groups configured", 15, MUTED, true));
            empty.addView(label("Tap + Add group to choose a WhatsApp group and its webhook.", 13, MUTED, false));
            routeList.addView(empty);
            return;
        }
        for (int i = 0; i < routes.size(); i++) {
            final int index = i;
            RelayConfig.Route route = routes.get(i);
            LinearLayout card = panel();
            TextView name = label(route.group, 15, INK, true);
            card.addView(name);
            String host = "";
            try { host = new URI(route.endpoint).getHost(); }
            catch (Exception ignored) { }
            card.addView(label(host == null || host.isEmpty() ?
                "Webhook URL required" : "Destination: " + host, 12, MUTED, false));

            LinearLayout actions = row();
            Button edit = smallButton("Edit");
            edit.setOnClickListener(v -> editRoute(index));
            actions.addView(edit, new LinearLayout.LayoutParams(0, -2, 1));
            Button test = smallButton("Send test");
            test.setOnClickListener(v -> sendSynthetic(route));
            actions.addView(test, new LinearLayout.LayoutParams(0, -2, 1));
            card.addView(actions);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(9);
            routeList.addView(card, params);
        }
    }

    private EditText input(String hint, String initial, boolean singleLine) {
        EditText field = new EditText(this);
        field.setTextSize(15);
        field.setHint(hint);
        field.setText(initial);
        if (singleLine) {
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            field.setSingleLine(true);
        } else {
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            field.setSingleLine(false);
            field.setMinLines(2);
            field.setMaxLines(3);
        }
        return field;
    }

    private void editRoute(int index) {
        boolean creating = index < 0;
        RelayConfig.Route current = creating ? new RelayConfig.Route("", "") : routes.get(index);
        LinearLayout editor = column();
        editor.setPadding(dp(16), dp(8), dp(16), 0);
        editor.addView(label("WhatsApp group name", 14, INK, true));
        EditText group = input("Exact group name", current.group, false);
        editor.addView(group);
        editor.addView(label("Webhook URL (required)", 14, INK, true));
        EditText webhook = input("https://hooks.slack.com/services/...", current.endpoint, true);
        editor.addView(webhook);
        editor.addView(label("Each group sends ONLY to the webhook entered here.", 12, MUTED, false));

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
            .setTitle(creating ? "Add group destination" : "Edit group destination")
            .setView(editor)
            .setPositiveButton(creating ? "Add group" : "Update", null)
            .setNegativeButton("Cancel", null);
        if (!creating) builder.setNeutralButton("Remove", null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String name = group.getText().toString().trim();
                String url = webhook.getText().toString().trim();
                if (name.isEmpty() || name.contains("\n") || name.contains("\r")) {
                    group.setError("Use one complete group name; no line breaks");
                    return;
                }
                if (!RelayConfig.validHttps(url)) {
                    webhook.setError("Enter a valid HTTPS webhook URL");
                    return;
                }
                List<RelayConfig.Route> next = new ArrayList<>(routes);
                if (creating) next.add(new RelayConfig.Route(name, url));
                else next.set(index, new RelayConfig.Route(name, url));
                String error = RelayConfig.validateRoutes(next, false);
                if (error != null) {
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                    return;
                }
                routes.clear();
                routes.addAll(next);
                renderRoutes();
                markDirty();
                dialog.dismiss();
            });
            if (!creating) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                    .setTitle("Remove this group?")
                    .setMessage("Messages from this group will stop being captured after you save.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove", (confirm, which) -> {
                        routes.remove(index);
                        renderRoutes();
                        markDirty();
                        dialog.dismiss();
                    }).show());
        });
        dialog.show();
    }

    private void markDirty() {
        dirty = true;
        saveButton.setText("Save changes  •");
    }

    private void save() {
        String error = RelayConfig.validateRoutes(routes, enabledSwitch.isChecked());
        if (error != null) {
            new AlertDialog.Builder(this).setTitle("Webhook required")
                .setMessage(error)
                .setPositiveButton("OK", null).show();
            return;
        }
        RelayConfig.save(this, routes, enabledSwitch.isChecked(),
            clearSwitch.isChecked(), titleFallbackSwitch.isChecked(),
            keepAliveSwitch.isChecked());
        ListenerRecoveryJob.schedule(this);
        RelayKeepAliveService.startIfEnabled(this);
        if (RelayConfig.enabled(this)) {
            DeliveryJob.schedule(this);
            BusNotificationListener.recoverOrScan(this);
        }
        dirty = false;
        saveButton.setText("Save changes");
        Toast.makeText(this, "Group routes saved", Toast.LENGTH_SHORT).show();
        refreshStatus();
    }

    private void sendSynthetic(RelayConfig.Route route) {
        if (dirty) {
            Toast.makeText(this, "Save changes before testing a webhook",
                Toast.LENGTH_LONG).show();
            return;
        }
        if (!RelayConfig.validHttps(route.endpoint)) {
            Toast.makeText(this, "This group needs a valid HTTPS webhook", Toast.LENGTH_LONG).show();
            return;
        }
        JSONObject payload = new JSONObject();
        long now = System.currentTimeMillis();
        try {
            payload.put("source", "bus_relay_android");
            payload.put("test", true);
            payload.put("event_id", "dummy-" + now);
            payload.put("group", route.group);
            payload.put("sender", "");
            payload.put("text", "TEST ONLY for " + route.group +
                " — synthetic message, no WhatsApp chat data");
            payload.put("sent_at", Instant.ofEpochMilli(now).toString());
            payload.put("message_time_ms", now);
            payload.put("time_source", "synthetic");
            payload.put("captured_at", Instant.ofEpochMilli(now).toString());
            payload.put("completeness", "synthetic");
        } catch (org.json.JSONException e) { return; }
        Toast.makeText(this, "Sending synthetic test to this group's webhook", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            DeliveryJob.PostResult result = DeliveryJob.post(route.endpoint, payload.toString());
            RelayConfig.status(this, result.ok ?
                "Group test delivered (HTTP " + result.status + ")" :
                "Group test failed (" + result.status + ")");
            runOnUiThread(() -> {
                refreshStatus();
                Toast.makeText(this,
                    result.ok ? "Test delivered" : "Test failed — check endpoint",
                    Toast.LENGTH_LONG).show();
            });
        }, "busrelay-route-test").start();
    }

    private void refreshStatus() {
        int pending;
        try (OutboxDb db = new OutboxDb(this)) { pending = db.count(); }
        boolean allowed = false;
        if (Build.VERSION.SDK_INT >= 27) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            allowed = manager != null && manager.isNotificationListenerAccessGranted(
                new ComponentName(this, BusNotificationListener.class));
        }
        String listening = !allowed ? "Notification access needed" :
            BusNotificationListener.isConnected() ?
            "Listener connected" : "Listener reconnecting";
        statusView.setText(listening + "   •   " + pending + " pending sends");
        long at = RelayConfig.prefs(this).getLong("status_at", 0);
        String last = RelayConfig.prefs(this).getString("status", "No sends yet");
        long delivered = RelayConfig.prefs(this).getLong("last_delivered_at", 0);
        long health = RelayConfig.prefs(this).getLong("last_health_check_at", 0);
        detailView.setText("Last result: " + last +
            (delivered == 0 ? "\nNo confirmed webhook delivery yet" :
                "\nLast confirmed delivery: " +
                DateFormat.getDateTimeInstance().format(new Date(delivered))) +
            (health == 0 ? "" : "\nLast recovery check: " +
                DateFormat.getDateTimeInstance().format(new Date(health))) +
            (at == 0 ? "" : "\nAt: " +
                DateFormat.getDateTimeInstance().format(new Date(at))) +
            "\nWhatsApp updates: " + RelayConfig.prefs(this).getLong("whatsapp_events", 0) +
            "\nMatched updates: " + RelayConfig.prefs(this).getLong("matched_events", 0) +
            "\nCaptured messages: " + RelayConfig.prefs(this).getLong("captured_messages", 0));
    }
}
