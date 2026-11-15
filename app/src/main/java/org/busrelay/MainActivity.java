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
import java.util.Date;

public final class MainActivity extends Activity {
    private EditText groupField, urlField;
    private Switch enabledSwitch, clearSwitch, titleFallbackSwitch;
    private TextView statusView;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p=dp(18);
        root.setPadding(p,p,p,p);
        scroll.addView(root);
        root.addView(label("Bus Relay · Independent Test",22));
        root.addView(label("WhatsApp test group → HTTPS webhook. Standalone app.",14));
        root.addView(label("WhatsApp group name (exact match)",16));
        groupField=new EditText(this);
        groupField.setSingleLine(true);
        groupField.setHint("Bus Updates TEST 9462");
        groupField.setText(RelayConfig.group(this));
        root.addView(groupField);
        root.addView(label("Webhook URL (HTTPS only)",16));
        urlField=new EditText(this);
        urlField.setSingleLine(true);
        urlField.setHint("https://webhook.site/your-unique-id");
        urlField.setText(RelayConfig.endpoint(this));
        root.addView(urlField);

        enabledSwitch=new Switch(this);
        enabledSwitch.setText("Forward selected WhatsApp group notifications");
        enabledSwitch.setChecked(RelayConfig.enabled(this));
        root.addView(enabledSwitch);
        titleFallbackSwitch=new Switch(this);
        titleFallbackSwitch.setText("Allow notification-title fallback for group matching");
        titleFallbackSwitch.setChecked(RelayConfig.allowTitleFallback(this));
        root.addView(titleFallbackSwitch);
        root.addView(label("Title fallback helps some WhatsApp versions but could also match a contact with the same name. Use a unique test-group name.",12));
        clearSwitch=new Switch(this);
        clearSwitch.setText("Clear matching notifications after successful delivery");
        clearSwitch.setChecked(RelayConfig.clearAfterSend(this));
        root.addView(clearSwitch);
        root.addView(label("Leave clearing OFF until delivery is verified. Dismissing notifications does not mark messages as read.",12));

        Button save=button("Save settings",root);
        save.setOnClickListener(v -> saveSettings());
        Button access=button("Grant / check notification access",root);
        access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        Button test=button("Send DUMMY message to webhook",root);
        test.setOnClickListener(v -> sendSynthetic());
        Button refresh=button("Refresh status",root);
        refresh.setOnClickListener(v -> refreshStatus());
        statusView=label("",14);
        root.addView(statusView);
        root.addView(label("Use a dummy WhatsApp test group only. Notification text can be incomplete. Webhook.site is a third-party service: never send actual passenger or staff messages to a disposable test endpoint.",13));
        setContentView(scroll);
        refreshStatus();
    }
    private TextView label(String text,int sp) {
        TextView v=new TextView(this);
        v.setText(text);
        v.setTextSize(sp);
        v.setPadding(0,dp(6),0,dp(7));
        return v;
    }
    private Button button(String text,LinearLayout root) {
        Button b=new Button(this); b.setText(text); root.addView(b); return b;
    }
    private int dp(int n) { return (int)(getResources().getDisplayMetrics().density*n+0.5f); }
    private void saveSettings() {
        String group=groupField.getText().toString().trim();
        String url=urlField.getText().toString().trim();
        if (enabledSwitch.isChecked() && group.isEmpty()) {
            Toast.makeText(this,"Enter an exact group name",Toast.LENGTH_LONG).show(); return;
        }
        if ((!url.isEmpty() || enabledSwitch.isChecked()) && !RelayConfig.validHttps(url)) {
            Toast.makeText(this,"An HTTPS webhook URL is required",Toast.LENGTH_LONG).show(); return;
        }
        RelayConfig.save(this,group,url,enabledSwitch.isChecked(),clearSwitch.isChecked(),titleFallbackSwitch.isChecked());
        if (RelayConfig.enabled(this)) DeliveryJob.schedule(this);
        Toast.makeText(this,"Settings saved",Toast.LENGTH_SHORT).show();
        refreshStatus();
    }
    private void sendSynthetic() {
        String url=urlField.getText().toString().trim();
        if (!RelayConfig.validHttps(url)) {
            Toast.makeText(this,"Enter HTTPS webhook URL first",Toast.LENGTH_LONG).show(); return;
        }
        JSONObject json=new JSONObject();
        try {
            json.put("source","bus_relay_android");
            json.put("test",true);
            json.put("event_id","dummy-"+System.currentTimeMillis());
            json.put("group","TEST ONLY");
            json.put("text","BUS 12 delayed 10 minutes — dummy message, no real chat data");
            json.put("completeness","synthetic");
        } catch (org.json.JSONException ex) { return; }
        RelayConfig.status(this,"Sending dummy webhook...");
        refreshStatus();
        new Thread(() -> {
            DeliveryJob.PostResult result=DeliveryJob.post(url,json.toString());
            RelayConfig.status(this,result.ok ? "Dummy delivered (HTTP "+result.status+")" : "Dummy failed (code "+result.status+")");
            runOnUiThread(this::refreshStatus);
        },"dummy-webhook-test").start();
    }
    private void refreshStatus() {
        OutboxDb db=new OutboxDb(this);
        int pending=db.count();
        db.close();
        String access="Unknown";
        if (Build.VERSION.SDK_INT >= 27) {
            android.app.NotificationManager manager=getSystemService(android.app.NotificationManager.class);
            access=manager!=null && manager.isNotificationListenerAccessGranted(
                new ComponentName(this,BusNotificationListener.class)) ? "Granted" : "Not granted";
        }
        long time=RelayConfig.prefs(this).getLong("status_at",0);
        String last=RelayConfig.prefs(this).getString("status","No sends yet");
        statusView.setText("Notification access: "+access+"\nQueued messages: "+pending+
            "\nLast result: "+last+(time==0 ? "" : "\nAt: "+DateFormat.getDateTimeInstance().format(new Date(time))));
    }
}
