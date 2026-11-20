# Install and configure Bus Relay v0.5 — Windows + Xiaomi Redmi Note 9

**Current source version:** `0.5.0` (`versionCode=5`), Android package `org.busrelay`. The source includes recovery and persistent-service changes, but a successful build and full-day operation on the Redmi are **not established by this document**.

## Requirements and APK download

- A trusted Windows PC, USB data cable, and Google's [Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools).
- Redmi Note 9 with regular WhatsApp installed, notifications enabled, and a selected test group.
- An HTTPS destination, such as the private Slack **Incoming Webhook** already set up for Bus Relay. Treat its URL as a secret.
- A **successful** build in [GitHub Actions — Build Bus Relay APK](https://github.com/Tawonga01/notification_for_bus_updates/actions/workflows/build-apk.yml).

In GitHub Actions, open the **successful build for the intended v0.5 source commit**, download artifact `BusRelay-debug-APK` and unzip it to obtain `app-debug.apk`. Do not use a previously downloaded APK accidentally. GitHub Actions retains this artifact for seven days in the current workflow.

## Prepare ADB and verify the version

On the Redmi, enable Developer options by tapping **Settings → About phone → MIUI version** seven times; then enable **USB debugging** in **Settings → Additional settings → Developer options**. Connect to your trusted Windows PC and accept the debugging authorization prompt.

In PowerShell, from a directory containing `adb.exe` and your new `app-debug.apk`:

```powershell
.\adb.exe devices
.\adb.exe install -r .\app-debug.apk
.\adb.exe shell dumpsys package org.busrelay | findstr /i "versionCode versionName"
```

The installed version should report `versionCode=5` and `versionName=0.5.0`. The installer printing `Success` does not by itself prove that the intended APK was installed. Disable USB debugging again when finished.

### Before uninstalling an older version

The GitHub Actions workflow currently uses debug signing; **different runner signing keys can prevent in-place updates**. If `adb install -r` reports:

```text
INSTALL_FAILED_UPDATE_INCOMPATIBLE
```

**Do not uninstall immediately.** First:

1. Save the exact WhatsApp group-name list and the full Slack/other HTTPS webhook URL in a secure location.
2. Open Bus Relay and check **Pending webhook sends**. An uninstall deletes the SQLite outbox, potentially losing unsent data.
3. If you cannot afford to lose queued data, wait to drain it or arrange a compatible signed upgrade. A stable signing key is a future improvement.
4. Only if you accept local data loss, uninstall and install the new APK:

```powershell
.\adb.exe uninstall org.busrelay
.\adb.exe install .\app-debug.apk
```

Uninstalling Bus Relay does **not** remove WhatsApp or chats, but it **does** erase Bus Relay settings, pending messages and its notification-access grant. Reconfigure the app afterward. Keep Play Protect enabled.

## Configure the v0.5 app

1. Open **Bus Relay · v0.5**.
2. Under **WhatsApp group names**, enter **one full, exact group name per line**. A name that visually wraps on a narrow screen is still one entry; pressing Enter halfway through creates two entries. Matching ignores letter case but not spelling, punctuation or internal whitespace.
3. Paste the HTTPS endpoint in **Webhook URL**. Slack Incoming Webhooks generally start with `https://hooks.slack.com/services/`. Never publish the complete URL in GitHub, screenshots or chat.
4. Turn **Forward notifications from selected WhatsApp groups** ON.
5. Leave **Allow notification-title fallback** ON if your WhatsApp notification layout requires it; it may confuse a personal contact whose title coincides with a selected group. Verify filtering with an unrelated-chat test.
6. Leave **Clear matching notifications after successful delivery** OFF while validating.
7. Keep **Keep Bus Relay running (persistent notification)** ON. This defaults to ON in v0.5 and requests a visible ongoing foreground service, intended to improve background priority on Xiaomi. It is not an uptime guarantee.
8. Tap **Save settings**, then **Grant / check notification access**. In Android's settings, grant Bus Relay access and verify **Notification access: Granted** in the app.
9. Allow Bus Relay's app notifications if your Android version/settings require it to show the ongoing service notification. Verify the **Bus Relay is active** notification appears when the service can start.
10. On MIUI, consider setting Bus Relay and WhatsApp to **Battery saver → No restrictions** and allowing Autostart where available. The user previously reported that battery restrictions had already been removed, so this alone is **not** an explanation for the stopping problem.

If the foreground service cannot start because of Android or MIUI restrictions, the listener and recovery job remain separate mechanisms; their execution is still best effort.

## Slack and generic HTTPS destinations

- **Slack (added v0.4):** For recognized Slack Incoming Webhook hosts, the app displays group, sender (when available), message timestamp in UTC, timestamp source, capture time, extraction mode, event ID, text, and a **marked copy of the original JSON** in the Slack message. Never assume Slack Free is a permanent data archive.
- **Other HTTPS webhooks:** Receive the original structured JSON unchanged.
- **Dummy send:** Sends a synthetic payload directly to the configured HTTPS URL. **It does not validate WhatsApp notification capture or group-name matching.** No WhatsApp sender is available in the dummy payload.

The original JSON is described in [WEBHOOK_JSON.md](WEBHOOK_JSON.md). `sent_at` is UTC; check `time_source` before treating it as the true message-send timestamp.

## Test actual WhatsApp delivery

1. Save settings and verify Notification Access is granted.
2. Tap **Send DUMMY message to webhook** and confirm it arrives. This checks HTTPS sending/Slack formatting **only**.
3. Have another person send three different messages to a **selected test group**, spaced apart, while WhatsApp is in the background. Confirm that a notification appears and each identifiable update reaches Slack.
4. Test a **second selected group**, including a long name if used; check sender, group, timestamp, `time_source`, event ID and original JSON.
5. Send a test message to a non-selected group and a personal chat; neither should be forwarded.
6. Lock the phone and leave it unattended for a substantial period (ideally across a working day). Observe both message arrivals and delivery; test whether forwarding continues after the earlier observed 18:25 stopping time.
7. If you reboot the Redmi, check whether the service and forwarding recover. Android may postpone recovery jobs or restrict a boot-time foreground-service start.
8. Check that any **Pending webhook sends** eventually return to zero after network access is restored.

**Known field report:** v0.3 was reported as “working beautifully” on November 15, 2026, but on November 16 the user reported forwarding stopping around 18:25 despite WhatsApp notifications continuing to arrive. v0.5 implements recovery features in response. **It has not yet been shown to fix prolonged unattended interruptions.**

## Troubleshooting and limits

- **Dummy messages succeed; real group messages do not:** the webhook is reachable, but that says nothing about notification access, group identity or extraction. Check that real WhatsApp notifications appear, that the chosen group name is exact, and that forwarding/title fallback are configured.
- **Listener is disconnected:** v0.5 requests rebind and periodically tries recovery. An access grant is not proof that Android is continuously delivering callbacks.
- **Notification still shown during reconnection:** v0.5 can scan eligible visible child notifications and queue unprocessed entries. **Already dismissed notifications or chat history cannot be recovered.**
- **Pending queue rises:** HTTPS delivery may be failing; use the last-result status and check the endpoint/internet. Failed items remain in the local queue for retries.
- **Ongoing notification absent:** ensure forwarding and Keep Bus Relay running are enabled and the service was allowed to start; a visible notification is not proof of end-to-end forwarding.
- **App version is wrong:** inspect `dumpsys package` output and use an APK from the intended build.

Consult [OPERATIONS_AND_LIMITATIONS.md](OPERATIONS_AND_LIMITATIONS.md) for technical boundaries, operation and reliability testing.
