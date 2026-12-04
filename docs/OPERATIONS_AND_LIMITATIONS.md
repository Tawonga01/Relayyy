# Bus Relay v0.7 — operations, troubleshooting, privacy and limitations

## What the app actually forwards

```text
Incoming regular WhatsApp Android notification (com.whatsapp)
  -> Android NotificationListenerService
  -> Explicit allowlist: exact selected group names in saved group/webhook route entries
  -> Per-message extraction from notification extras
  -> Exact group name selects ONE explicitly assigned HTTPS endpoint
  -> SQLite pending outbox pins the destination URL + event-ID deduplication
  -> Android JobScheduler HTTPS POST
       -> Generic HTTPS endpoint: original JSON
       -> Slack Incoming Webhook: formatted text + original JSON
```

Bus Relay **does not read WhatsApp's chat database**. It observes only notification data exposed by Android. A notification may be omitted, truncated, merged, or removed before the app can inspect it. The listener is scoped to **regular WhatsApp** (`com.whatsapp`), not every messaging app or WhatsApp Business package.

## v0.7 recovery and self-diagnosis

- **Immediately on a notification:** Capture is queued to a single background executor; identifiable messages are written to SQLite before HTTPS delivery begins.
- **After an HTTP failure:** The record remains pending with a stored retry deadline and HTTP status. Retries use exponential backoff; 429 honors a bounded Retry-After value. A permanently rejected webhook is retried at a slower interval rather than deleting the message.
- **Across webhooks:** The oldest pending item for each webhook URL preserves ordering *within that destination*, but a failed webhook does not stop delivery to another URL.
- **Every approximately 75 seconds while the foreground service stays alive:** The in-process watchdog requests notification-listener recovery or an active notification scan and checks pending messages; this cadence is best effort, not a guaranteed timer.
- **At Android's inexact 15-minute recovery job:** The app requests listener recovery/rescan and wakes eligible queued sends. Android may defer this job, especially under MIUI battery management and Doze.
- **After reboot:** Boot receiver restores the recovery schedule and attempts to wake delivery. Debug APK signing mismatch can still require a reinstall, which would erase the local queue.
- **Status:** The home screen shows listener connected/reconnecting rather than treating Notification Access permission as proof of a live connection. Advanced shows the last recovery check and last successful HTTP acknowledgement.

**Limits:** A listener disconnected without a callback cannot be repaired until the service or scheduled recovery executes; if the process is killed, its in-process 75-second watchdog cannot run. Android notification history does not offer a normal third-party app API for replaying already-removed WhatsApp notifications. Timeout after the server accepted a message can lead to duplicates on retry; downstream deduplication using event ID is advisable.

## Required per-group routing and compact UI (v0.6)

Each route is configured in a group Add/Edit dialog with exactly **one complete WhatsApp group name** and **one required HTTPS webhook URL**. On the compact home screen, the group card shows the destination host and offers Edit and Send test; an Advanced section contains lesser-used switches and status details.

- **Save is blocked** if a route has an empty group name, embedded newline, missing or non-HTTPS URL, or if group names repeat case-insensitively. Forwarding ON requires at least one fully configured route. There is **no catch-all URL** that could silently receive notifications from a missing or unmatched group.
- A long name may visually wrap without changing the stored name. If Enter inserts a literal newline, it is rejected.
- Migrated v0.5 group entries display the old shared URL prefilled **for review**; new groups require a URL entered explicitly. You may deliberately configure two groups to use the same endpoint, but each one has its own saved route entry.
- Matching is still conservative: the app selects a group only when notification conversation/title metadata identifies a configured group. It then looks up **that group's** HTTPS URL. Unmatched notifications are **not forwarded anywhere**.
- The SQLite outbox schema is upgraded to store the destination URL **with each new message**. Pending v0.5 messages are migrated to the old saved webhook. Editing or removing a route does **not** redirect previously queued messages.
- **Send test** on a group card posts an explicitly marked synthetic event directly to that group's configured URL. It does **not** test WhatsApp notification access or matching.
- The global forwarding switch controls whether any selected group notifications are captured. The v0.5 recovery and keep-alive mechanisms remain in place.

The v0.7 APK build and automated group-routing/queue-isolation tests passed in [GitHub Actions build #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670). Real multi-webhook routing, installation, and long-running unattended tests on the Redmi remain unverified.

## Background reliability and recovery (v0.5)

The main design goal of v0.5 is more resilient unattended operation on a Xiaomi Redmi Note 9:

| Mechanism | Implemented behavior | Limit |
|---|---|---|
| Listener reconnection | When Android invokes `onListenerDisconnected`, Bus Relay calls `requestRebind` for its notification-listener component. | Android controls whether/when the listener actually rebinds; access can also be revoked. |
| Recovery scan | On listener connection or recovery check, it scans **currently active individual WhatsApp notifications** and queues identifiable selected-group messages that are not already in the outbox/sent-ID set. | Cannot see dismissed notices or reconstruct WhatsApp chat history. Ambiguous summaries are skipped. |
| Scheduled recovery | A separate, persisted `JobScheduler` job asks to check/reconnect the listener and to resume pending deliveries. Its nominal period is **15 minutes**. | Periodic jobs are **inexact** and may be postponed, especially by Doze or MIUI. Not a 15-minute guarantee. |
| Foreground keep-alive | The user-controlled **Keep Bus Relay running (persistent notification)** option (default ON) requests `RelayKeepAliveService` with a visible **Bus Relay is active** notification. | A foreground service raises process importance but cannot guarantee receipt of WhatsApp notifications; Android may block some background starts. |
| Restart / upgrade handling | A receiver requests recovery scheduling after device boot or app replacement. | Post-boot service starts may be restricted; an update with a different signing key cannot replace the APK in place. |
| Fault isolation | `onNotificationPosted` catches a runtime failure while processing an individual WhatsApp notification. | Does not resolve all possible crashes, OEM force-stops, malformed data, or loss of notification access. |

**What is verified versus implemented:** The recovery features exist in the v0.5 source. Full-day, unattended operation and recovery on the actual Redmi have **not** yet been confirmed. No Android notification-based relay can guarantee every WhatsApp message will produce a readable notification.

## Field evidence and outstanding problem

- **November 15, 2026:** After v0.3 installation, the user reported **“its working beautifully”**. Earlier v0.2 diagnostic counters increased from 39 to 60 WhatsApp updates while matching stayed at 2 and capture at 1. This suggested a matching/extraction limitation in stacked notifications; other chats could have contributed to the update count.
- **Slack integration (v0.4):** The user confirmed that dummy messages could reach Slack and another webhook. A **dummy message bypasses notification listener, group matching and extraction**, so it only proves that the HTTPS send path works at that moment.
- **November 16, 2026:** The user reported forwarding from approximately **10:00 until 18:25**, followed by a stop, although WhatsApp notifications continued appearing on the phone. They stated that battery restrictions had already been removed. The root cause was not proven, and v0.5 was written to improve listener/process recovery.
- **Long group names:** A visually wrapped group name is allowed. An actual newline splits it into two allowlist entries; exact spelling, punctuation and internal spaces matter.

The strongest indicator of success is that **real, correctly attributed group updates keep arriving at the endpoint throughout an unattended day**, not simply that the app has notification access or can send a dummy webhook.

## Selected-group matching and extraction

- Allowed group names are saved as **one full name per individual group/webhook route**, then compared case-insensitively against WhatsApp notification **conversation-title** metadata, including a supported count suffix; optional fallback tries supported notification-title variants.
- The app does **not** use substring matching against message bodies, because that could forward unrelated private conversations.
- If a notification explicitly names a different conversation, it is not silently routed to a selected group.
- WhatsApp cross-chat **group summaries are not forwarded as if they were a selected group**. Instead, the listener scans individual active children and accepts only those with sufficiently identifiable group metadata.
- For a matched child, the app tries all Android MessagingStyle `EXTRA_MESSAGES` entries, then text-lines/big-text/text fallbacks. Some fallbacks cannot recover a sender.
- `sent_at` is an ISO UTC timestamp, and `time_source` indicates whether a MessagingStyle message time was exposed or whether Android notification timestamps were used instead.
- The repository contains `GroupRouteCache` helper code, but **the current listener does not invoke it**. There is also no notification-ranking-update callback.

## Local queue, sending and destinations

- Captured messages are saved as original JSON and a **pinned per-group webhook destination** in the app-private SQLite outbox on the Redmi. This is a delivery queue, **not a permanent analytics database**.
- `DeliveryJob` attempts HTTPS POSTs when Android runs the enqueued job. Only a 2xx response removes the event from the outbox. v0.7 stores retry time, attempt count and HTTP status in SQLite and uses `DeliveryRetryJob` plus recovery checks to wake eligible messages. Each destination can progress independently. Event IDs in the sent set help suppress repeats for approximately seven days; an unacknowledged request accepted by a webhook may still be retried and duplicated. This is **best effort**, not exactly-once delivery.
- For `hooks.slack.com` and `hooks.slack-gov.com`, Bus Relay formats a human-readable Slack message containing group, sender when available, message time, `time_source`, capture time, extraction mode, event ID, message text, and the **complete original JSON** between recognizable markers.
- For other HTTPS destinations, the app sends the **unmodified original JSON**, as detailed in [WEBHOOK_JSON.md](WEBHOOK_JSON.md).
- The per-group **Send test** action calls that group's HTTPS destination directly and does not enqueue a real WhatsApp notification. Do not use it as a test of notification capture.
- **Slack Free is not a durable long-term archive for analysis.** Retention/search limitations apply. If historical analysis is important, export or store the original JSON outside Slack.

## Common issues and practical next actions

| Symptom | Implication and action |
|---|---|
| Dummy reaches Slack, but actual group messages do not | HTTPS POST works; verify that Android creates real WhatsApp notifications, correct exact group name, forwarding enabled, listener access, title fallback and incoming child-notification layout. No reason to change the webhook just because a dummy succeeds. |
| App delivered for hours and then silently stopped | v0.7 attempts listener rebind and active-notification scans, an approximately 75-second in-process service check when running, and an inexact periodic recovery job. Check listener connected/reconnecting, pending sends, last confirmed delivery and last recovery check. Sustained operation on Redmi remains unverified. |
| Notification permission says Granted, but no real updates arrive | **Granted is permission status, not proof of an active listener**. The listener may be disconnected, or WhatsApp may present unmatched/summarized notifications. |
| Save refuses an incomplete group | Enter one unique complete WhatsApp group name and an HTTPS webhook URL in that group's dialog. An actual embedded newline is invalid. |
| Messages go to the wrong webhook | Check the destination assigned to each group. Already-queued events keep their original endpoint even if group settings change. |
| Only a long-named group fails | Confirm the exact text, including commas and spaces, is a single configured line. Visual wrapping is not a newline. |
| WhatsApp notification counts rise but selected-group counts do not | The listener sees WhatsApp activity but may not identify that group under its conservative matching rules. |
| Matched counts rise but no messages are queued | Extraction may find no useful new text, or all exposed entries may already be deduplicated. |
| Pending sends increase | Network, webhook or background delivery may be failing. Check the destination, last result and available connection. The queue should retry when the scheduler permits. |
| Persistent notification does not appear | Confirm forwarding and **Keep Bus Relay running** are on, notifications are allowed for the app, and Android permitted the foreground-service start. |
| After reboot no messages arrive | Confirm service/notification access and whether MIUI allowed app autostart. Boot-time starts are best effort, not guaranteed. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | New debug APK signature differs. Save group names and secret webhook URL and check pending queue **before** considering uninstall. |
| Version/UI doesn't match the intended release | Check `adb shell dumpsys package org.busrelay` for `versionCode=5` and `versionName=0.5.0`. |
| Play Protect flags an APK | Keep Play Protect enabled. Use trusted source/artifact, inspect permissions and understand the risk before any installation decision. |

## Security and data-handling boundaries

- Android's **Notification Access is system-wide** even though Bus Relay filters `com.whatsapp` in app code. Only grant it to a build you trust.
- Group filtering is conservative by design; disabling matching protections or forwarding ambiguous cross-chat summaries could expose private messages.
- User-defined Slack/webhook HTTPS URLs are **credentials** for write access to those endpoints. They are stored as app preferences, not in an encrypted secret vault. Never publish the URL, and rotate it if exposed.
- The app does **not** run a LAN listener/server, disables Android backup, and disallows cleartext traffic.
- Slack is a third-party recipient of forwarded messages; access to a private channel does not eliminate retention, data-protection or account-security considerations.
- A visible foreground notification exposes that the relay is running, but not the message content. Its foreground-service request can be restricted by Android.
- The app's optional clearing of a delivered notification does **not** mark the WhatsApp message read. Leave clearing OFF until reliability and filtering are verified.
- A Slack/MCP/Claude reader needs separate channel read authorization; the **Slack Incoming Webhook cannot read Slack history**.

## v0.7 operational acceptance checklist

- [ ] Correct successful GitHub Actions artifact installed (`versionCode=7` / `0.7.0`).
- [ ] Every selected WhatsApp group has its own required valid HTTPS URL; forwarding ON; unrelated conversations excluded.
- [ ] Notification Access granted and actual WhatsApp notifications appearing on the phone.
- [ ] **Keep Bus Relay running** ON; ongoing notification visible when Android permits foreground start.
- [ ] Per-group synthetic Send test succeeds at each assigned URL (**send path only**).
- [ ] At least three **real** test messages from one selected group forwarded separately with expected group/sender/timestamp provenance.
- [ ] A second selected group—including a long name if applicable—delivers only to **its separate assigned webhook**.
- [ ] Non-selected group and individual chat notifications are **not** forwarded.
- [ ] Forwarding remains functional with screen locked and app untouched during a full operating day, including beyond the previously reported interruption time.
- [ ] Delivery recovers when connectivity returns; pending queue eventually drains.
- [ ] Reboot/restart recovery is checked without assuming exact JobScheduler timing.
- [ ] A durable archive strategy exists if messages are needed for long-term analytics.

**Verification:** [CI build #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670) passed the automated group/Slack/routing/retry/SQLite tests and Android APK compilation. None of the **on-device** acceptance items is automatically passed by CI. See [the v0.7 reliability release record](V0_7_RELIABILITY_RELEASE.md) for failure scenarios, [PROJECT_RECORD.md](PROJECT_RECORD.md) for the timeline, and [INSTALL_AND_CONFIGURE.md](INSTALL_AND_CONFIGURE.md) for safe upgrade instructions.
