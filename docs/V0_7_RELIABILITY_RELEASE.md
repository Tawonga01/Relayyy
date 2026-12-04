# Bus Relay v0.7 — reliability release and recovery specification

**Release date:** December 4, 2026  
**Version:** `0.7.0` (`versionCode 7`; Android package `org.busrelay`)  
**Release commit:** [`0d6ad87528e9a1f27642b408c52200e8b2057896`](https://github.com/Tawonga01/notification_for_bus_updates/commit/0d6ad87528e9a1f27642b408c52200e8b2057896)  
**Merged change:** [Pull request #1](https://github.com/Tawonga01/notification_for_bus_updates/pull/1)  
**Verified CI run:** [Build Bus Relay APK #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670) — **success**, APK artifact published  
**On-device status:** Unattended reliability on the Xiaomi Redmi Note 9 has **not yet been verified**.

## Why this release exists

The user reported that WhatsApp group notifications continued appearing on the Redmi while Slack stopped receiving bus updates, including an interruption after about 18:25 following several hours of delivery. Battery restrictions had already been removed. The root cause of that incident was not established from phone logs.

The objective is **(1) reliable notification capture and forwarding, then (2) automatic recovery of failures**. Earlier versions could successfully send dummy messages but still leave real messages unforwarded or block the queue behind a failing destination. A synthetic webhook send is *not* an end-to-end WhatsApp relay test.

## End-to-end behavior in v0.7

```text
WhatsApp posts Android notification
  → BusNotificationListener callback submits capture to serial background executor
  → selected-group identity matched conservatively
  → parsed notification message + pinned group webhook saved in local SQLite
  → DeliveryJob wake-up is ENQUEUED (not used to replace a running job)
  → oldest eligible queued message for each endpoint becomes sendable
       → HTTP 2xx: record sent ID; delete from outbox
       → HTTP failure / network error: retain message + persist next retry time
       → other webhooks can progress even while one endpoint waits
  → separate retry job + recovery scans/watches for overdue queued messages
```

Only regular WhatsApp's `com.whatsapp` notifications are read by this app. It has **no access to WhatsApp's full chat database** and cannot retrieve messages WhatsApp never exposed in an accessible notification.

## What was implemented

| Component | v0.7 behavior | What this does **not** guarantee |
|---|---|---|
| `BusNotificationListener.java` | Callback hands off capture and active-notification scans to a serial executor; attempts a rebind after disconnection. | Does not make Android deliver every WhatsApp notification; the app can be interrupted before capture. |
| `OutboxDb.java` | Schema version **3** retains event JSON, message ID, original destination, retry count, next attempt time, and last HTTP status. Pending messages survive normal process death. | App uninstall/clear-data deletes the SQLite queue. |
| `DeliveryJob.java` | Uses Android's enqueued job work, keeps the database as the durable source of truth, and processes messages eligible to send. | Android decides when jobs run; it is not an always-open Slack connection. |
| Per-destination queue selection | Preserves order **within each webhook URL**, while deferred endpoint A no longer prevents endpoint B from progressing. | A dead endpoint may accumulate pending messages and require its URL to be repaired. |
| `DeliveryRetryPolicy.java` | Uses backoff from approximately **5 seconds up to 15 minutes** for transient failures; a selected non-retryable-looking 4xx response is retained and reconsidered after **1 hour**; HTTP 429 honors a bounded numeric `Retry-After` delay. | Retry timing is earliest *eligible* time, not an exact Android execution guarantee. |
| `DeliveryRetryJob.java` | Uses a **separate persisted Android job** to wake due deliveries. | May be postponed by Android and Xiaomi background policies. |
| `RelayKeepAliveService.java` | While its foreground service stays alive, requests a health/recovery check roughly **every 75 seconds**, rescanning accessible notifications and checking the queue. | No watchdog runs while its process is dead or service cannot start. |
| `ListenerRecoveryJob.java` | Performs an inexact periodic check nominally every **15 minutes** and attempts notification listener recovery and queued delivery. | Android may delay the periodic job; this is not a guaranteed polling interval. |
| Main activity | Shows *listener connected* versus *reconnecting* and the number of pending messages; Advanced shows last successful delivery and last health check. | A connected listener does not prove that WhatsApp generated an eligible message. |

Slack-hosted webhook sends are spaced by a local approximately **1.2-second per-endpoint cooldown** after HTTP success, reducing burst rate-limit failures. The payload formatter and group-to-URL settings from v0.6 remain in place.

## Failure and automatic recovery scenarios

**Scenario A — Slack/internet temporarily unavailable.** A captured notification remains in the SQLite outbox if sending fails. A retry time and failure status are stored. The retry job and recovery checks attempt later delivery. No manual app reset should be required, subject to Android scheduling.

**Scenario B — One group's webhook is broken.** Its earliest pending message waits for its next attempt; other configured webhooks continue independently. All queued messages retain the webhook destination assigned at capture time, so editing a URL does **not** move existing queued messages to a new URL.

**Scenario C — Android disconnects the notification listener.** The app requests rebind. When it reconnects, and during recovery checks while the listener is available, it scans Android's **currently active** eligible WhatsApp notifications and tries to queue any previously unseen message entries.

**Scenario D — App process interrupted or device restarted.** Locally queued messages remain on disk unless app data is cleared. Android's system-managed jobs and boot receiver attempt to restore delivery/recovery. The foreground watchdog itself cannot run while the process is stopped.

**Scenario E — Webhook accepts the POST but its acknowledgement never reaches the phone.** The event remains unconfirmed and may be sent again. This is **at-least-once attempt semantics for captured messages**, not exactly-once delivery. Receiver-side event-ID deduplication would be required to prevent all duplicates.

**Scenario F — Notification never captured and no longer active.** The app generally **cannot** reconstruct it from Notification History or WhatsApp messages. Android's active notification API is not a durable archive.

## What CI tested and verified

The merged release passed [GitHub Actions build #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670) on **December 4, 2026**:

- Java group-matching/privacy tests — passed.
- Slack message formatting tests — passed.
- Required per-group HTTPS routing tests — passed.
- New retry policy tests — passed.
- New SQLite query/ordering and webhook isolation tests — passed.
- Android `assembleDebug` compilation — passed.
- APK artifact upload — passed.

**Not verified by these CI tests:** actual Xiaomi notification delivery during a locked day, behavior when Android kills the process, listener rebind in the field, Slack 429 over a real network, reboot delivery, and complete catch-up of missed notifications. These are on-device tests, not claims about production reliability.

## Redmi Note 9 acceptance tests

Keep `Keep Bus Relay running` ON and notification clearing OFF for initial testing. Use only non-sensitive test messages where possible.

1. **Baseline:** With WhatsApp backgrounded, send three distinct messages to a configured group. Each should reach its assigned webhook, with one stored event ID per identifiable message.
2. **Different destinations:** Configure two groups with different HTTPS webhooks. Ensure each group reaches its own destination only.
3. **Webhook failure isolation:** Temporarily configure one test route to an intentionally failing endpoint. Confirm that another group's working webhook continues to receive its updates; failed-route messages remain queued.
4. **Internet loss and catch-up:** Disable network while sending identifiable group notifications. Restore network; confirm that captured events are delivered automatically and the pending count decreases.
5. **Lock-screen endurance:** Leave the Redmi locked and app unopened across a full working day, including after the previously observed **18:25** interruption time; verify real group messages, not just synthetic tests.
6. **Restart:** Restart the phone; verify notification access, visible foreground service if Android permits, recovery checks, and delivery of queued events.
7. **Inspect status when delivery stalls:** Check listener connected/reconnecting, pending sends, last successful delivery and last recovery check. This helps distinguish capture failure from queue/webhook failure.

A test passes only with actual observed delivery; a successful APK build or `Notification access granted` alone does not count.

## Installation and data-safety note

Download the `BusRelay-debug-APK` artifact from the [successful v0.7 run](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670) while it remains available. The workflow retains artifacts for seven days.

Verify `versionCode=7`, `versionName=0.7.0` after installation. GitHub-hosted debug APK signing keys may vary, causing `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. **Before any uninstall**, save the exact group names and webhook URLs and check pending sends: uninstalling Bus Relay clears the local queue and could lose undelivered updates. See [installation and configuration](INSTALL_AND_CONFIGURE.md).

## Outstanding engineering risks

- A phone/OEM can stop the app process, notification listener, and foreground service; no in-app watchdog can execute while the process is stopped.
- Active notification snapshots are not guaranteed to include all messages or original send times. Exact group matching may reject unfamiliar WhatsApp notification formats.
- Network acknowledgements may be ambiguous, causing duplicate retries; HTTP 2xx confirms acceptance, not independent downstream archival.
- Queue and retry components have unit/SQL coverage but have not yet passed long-duration fault-injection tests on the Redmi.
- The debug signing strategy remains unsuitable for seamless in-place upgrades; durable archival of important updates outside Slack Free remains a separate requirement.

**Release classification: Built and automated tests passed; not yet field-validated for unattended operation.**
