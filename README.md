# Bus Relay — Android WhatsApp-to-HTTPS relay

**Current version:** 0.7.0 (versionCode 7)  
**Status:** Experimental prototype; user-reported working on a Xiaomi Redmi Note 9 (November 15, 2026).  
**Repository:** Private, standalone implementation. Not dependent on the original notification-relay-webhook project.

Bus Relay watches **Android notifications from WhatsApp**, selects notifications identifiable as belonging to specifically named WhatsApp groups, and sends exposed message details as JSON to an **HTTPS webhook**. It does **not** read WhatsApp's chat database or WhatsApp messages directly inside the app.

## Documentation

- [Install and configure on a Redmi Note 9 / Windows PC](docs/INSTALL_AND_CONFIGURE.md)
- [Webhook JSON contract and example](docs/WEBHOOK_JSON.md)
- [Operation, privacy, limitations, and troubleshooting](docs/OPERATIONS_AND_LIMITATIONS.md)
- [Development and field-test record](docs/PROJECT_RECORD.md)
- [v0.7 release verification and self-repair acceptance tests](docs/V0_7_RELIABILITY_RELEASE.md)
- [Claude Managed Agent + Slack Web API: reusable setup runbook](docs/CLAUDE_SLACK_AGENT_SETUP.md)

## Capabilities in v0.7

- Multiple selected WhatsApp groups, **each explicitly assigned its own required HTTPS webhook URL**. Group routing has no silent fallback to another group's endpoint.
- Tries to identify selected groups from conversation titles or supported notification-title formats.
- Parses every available Android MessagingStyle entry within a matched notification; falls back to notification text lines or text when necessary.
- On a new WhatsApp notification-stack summary, rechecks currently active individual WhatsApp notifications for matches.
- Sends an individual JSON POST with group, sender when available, text, timestamp provenance, and event ID. For Slack Incoming Webhooks, automatically formats those fields into the visible Slack message and appends the original JSON for later extraction. Other HTTPS receivers still get unchanged JSON.
- Stores undelivered events in a local SQLite queue with **the destination URL pinned at capture time**. v0.7 stores retry time and failure status on disk; one failed destination no longer blocks other destinations. Acknowledged messages leave the pending queue only after an HTTP 2xx response.
- Compact home screen listing group routes; Add/Edit dialogs require an HTTPS URL for each group; separate synthetic test per destination, compact connection status, and collapsed Advanced settings.
- Optional notification clearing after verified webhook delivery (best left OFF while testing).
- Automatic rebind attempt when the system disconnects notification access; scans currently visible selected WhatsApp notifications when listener reconnects.
- Periodic JobScheduler recovery check (minimum 15 minutes, inexact), 75-second in-process watchdog when the foreground service is running, and boot/update rescheduling.
- Optional ongoing foreground service (enabled by default) with a visible Bus Relay notification to improve background priority on Xiaomi. Requires user-enabled background operation; Android/MIUI may still restrict service starts.

**Important distinction:** This revision responds to posted notification updates and group-summary updates. The repository also contains a group-routing cache and automated matcher tests, but the current notification listener **does not invoke the route cache or an Android notification-ranking-update callback**. Those should not be described as active features.

## Quick start

1. Download **the APK artifact from the latest successful GitHub Actions build**, extract the ZIP and locate `app-debug.apk`. GitHub retains the artifact for **7 days** per the workflow.
2. On your trusted Windows computer, connect your Redmi Note 9 with USB debugging enabled. In the folder holding `adb.exe` and the APK, run:
   
   ```powershell
   .\adb.exe install -r .\app-debug.apk
   .\adb.exe shell dumpsys package org.busrelay | findstr /i "versionCode versionName"
   ```
   
   For v0.7, expect `versionCode=7` and `versionName=0.7.0`.
3. In Bus Relay, tap **+ Add group** for each selected WhatsApp group, enter that group's **complete exact name** and its own **HTTPS webhook URL**, then tap **Save changes**. Forwarding ON requires at least one complete route; no route can be saved without its URL.
4. Expand **Advanced settings** and grant **Notification Access**. The home screen should show **Listener connected** once Android binds the listener; granting access alone does not establish an active connection.
5. Use **Send test** on each group card (synthetic payload only), then send several real messages to each selected group with WhatsApp in the background. Check that each appears at **only its configured destination**.

If installation reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, consult the [installation guide](docs/INSTALL_AND_CONFIGURE.md) before uninstalling anything.

## Security and scope

Android's Notification Access is **system-wide** even though Bus Relay filters messages in app code. Keep the phone secure, protect the webhook URL, and avoid sending private or passenger data to temporary test endpoints. The app enforces HTTPS, disables Android backup, and exposes no LAN HTTP server, but it **does not implement webhook request authentication beyond the configured HTTPS URL**.

**Do not treat this notification-based integration as guaranteed message delivery.** WhatsApp and Android may omit, summarize, combine, or truncate notifications; especially when the chat is open or MIUI restricts background behavior. Unknown or unattributable group-summary notifications must not be forwarded as if they were from an allowed group.

## Build details

The GitHub Actions workflow uses JDK 17, Android SDK 35, Gradle 8.9 / Android Gradle Plugin 8.7.3, and `assembleDebug`. The app targets SDK 34 and supports Android 8.0+ (minSdk 26). CI runs group-title matching, Slack formatting, strict routing, retry-policy, and SQLite outbox isolation tests before producing the debug APK.

Debug builds from different GitHub-hosted runners can have **different signing keys**, preventing in-place upgrades. A stable signing strategy is a future task; reinstalling removes local Bus Relay settings and the queue.

See the [project record](docs/PROJECT_RECORD.md) for the issues encountered and what was verified on the Redmi.

## Slack v0.4

Paste an incoming webhook URL starting with `https://hooks.slack.com/services/` into Bus Relay and save. Slack messages will show group, sender, message time (UTC), time source, capture time, event ID, message text, and a marked original JSON copy. Slack Free is primarily a collaboration inbox with limited searchable history and message retention; **do not rely on it as your sole permanent archive for analysis**. Protect the webhook URL as a credential; anyone who has it can post to the channel. If the time source is a notification fallback, it is not a verified WhatsApp sent time.

## Reliability update in v0.5

Bus Relay now asks Android to reconnect a disconnected notification listener, attempts to recover matching notifications still present in the shade, and requests recovery periodically. The optional `Keep Bus Relay running` switch starts a visible ongoing foreground service. A fresh WhatsApp notification is still required for notifications that have disappeared: neither recovery nor foreground execution can retrieve missing WhatsApp chat history. A scheduled recovery job can be delayed by Android power management; this is an improvement, not an uptime guarantee.

**Update caution:** Save your group list and Slack webhook URL; check that there are no pending queued messages before uninstalling v0.4. GitHub-hosted debug APKs may not share a stable signing key, so `adb install -r` may fail. An uninstall loses app settings and the pending queue. After installation, recheck Notification Access and the ongoing service switch.

## v0.6 — compact UI and required per-group webhooks

The home screen has a forwarding switch, a list of configured group destinations, a Save button, a compact connection summary, and a collapsed Advanced section. **+ Add group** and **Edit** open a dialog with two required fields: one WhatsApp group name and one HTTPS webhook URL. A Save rejects missing/invalid URLs, duplicate group names, or a forwarding configuration with no routes. Each group card offers **Send test** to send a synthetic payload to that group's webhook.

For existing v0.5 installations, the prior shared webhook is **prefilled beside each existing group for review**; the app does not invent new destinations. New groups require their own entered URL. Pending v0.5 messages are migrated to the old saved endpoint; newly queued v0.6 messages retain the destination configured **when captured**, even after a group is edited or removed. The selected group matching and v0.5 recovery mechanisms are unchanged.

This is an implemented source update; Android build/install and real WhatsApp-to-separate-webhook operation still require verification. See [installation instructions](docs/INSTALL_AND_CONFIGURE.md) and [operations/limitations](docs/OPERATIONS_AND_LIMITATIONS.md).


## v0.7 — durable, self-repairing delivery (December 4, 2026)

This release prioritizes **maintaining notification capture first, then repairing delivery failures automatically**:

- Notifications and active-notification recovery scans are processed on a dedicated single-thread executor rather than doing database work inside Android's notification callback.
- New messages are saved to SQLite before any HTTPS send. The queue retains original payload, destination and last failure state; only a successful HTTP 2xx response marks a message delivered.
- Delivery wakeups use Android's enqueued job work instead of repeatedly replacing the same running job. A separate persisted retry job wakes deferred messages after connectivity or webhook failures. The previous v0.6 job ID is cancelled when the new worker is scheduled.
- Outbox delivery is **ordered independently by destination**. A failed webhook's first message waits for its retry, while other destinations may still progress. Retry delays increase with consecutive failures; HTTP 429 honors a bounded Retry-After header when supplied. Client errors are retained and retried less frequently, not silently deleted.
- Slack webhooks are paced to avoid immediate sends more often than approximately once per 1.2 seconds to the same webhook URL.
- The foreground service performs an in-process check approximately every 75 seconds **while the OS permits it to remain running**. The pre-existing 15-minute inexact Android recovery job remains a fallback. The check requests listener recovery/rescan, examines the outbox, and wakes overdue deliveries.
- The home screen reports whether the listener is connected, not merely whether permission was granted. Advanced status includes the last recovery check and last successful webhook delivery; group test sends require saving settings first.

**Important limits:** A silent listener failure or Android/MIUI process restriction may delay recovery; scheduled work is not guaranteed to run at an exact time. An Android notification no longer active and never captured by Bus Relay generally cannot be reconstructed. If a webhook accepted a request but its HTTP 2xx acknowledgement was lost, replay may produce a duplicate; exactly-once delivery would require receiver-side deduplication.

**Test status (December 4, 2026):** [v0.7 GitHub Actions build #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670) passed all included tests (group matching, Slack formatting, per-group routing, retry policy and SQLite queue ordering/isolation), compiled the Android APK, and published the artifact. A green build is **not** evidence of successful full-day forwarding on the Redmi. Validate one webhook failure while another group continues, temporary loss of internet, recovery of queued events, and locked-screen forwarding. Do not uninstall v0.6 before saving the group destinations and checking the pending queue; uninstalling clears this local outbox and may lose unconfirmed messages.

**On-device acceptance criteria and failure-recovery behavior:** See the [v0.7 reliability release record](docs/V0_7_RELIABILITY_RELEASE.md). The release is **built and CI-verified, not yet validated for uninterrupted unattended operation**.
