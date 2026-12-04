# Bus Relay — project record (updated December 4, 2026)

## Purpose and environment

Bus Relay is a standalone Java Android app (`org.busrelay`) that forwards notification-visible bus updates from **specifically selected regular WhatsApp groups** to an HTTPS endpoint. It is independent of `cobanov/notification-relay-webhook`; it does not read WhatsApp's chat database.

- Test device: **Xiaomi Redmi Note 9 (MIUI)**; development/install computer: **Windows with ADB**.
- Source: private repository `Tawonga01/notification_for_bus_updates`.
- Destination progression: Webhook.site for early dummy testing, then a private Slack channel via a Slack Incoming Webhook. The same webhook interface can still send raw JSON to non-Slack HTTPS destinations.
- Goal: dependable unattended bus-update forwarding, retaining group, sender, text, timestamp provenance, and event ID for later processing.

## Version and field-test timeline

| Version / observation | Change or result |
|---|---|
| v0.1.0 | Initial exact single-group match, Android notification listener, HTTPS POST, dummy send, private SQLite pending outbox, and JobScheduler retries. Fixed SDK setup in the first GitHub Actions builds. |
| v0.1 installation | Android/Play Protect warned about sensitive notification access. Installation via ADB on a trusted Windows PC succeeded without disabling Play Protect. |
| v0.1 test | Dummy POST and one selected WhatsApp notification reached Webhook.site; subsequent notifications did not reliably forward. |
| v0.2.0 | Multiple selected groups (one **complete** name per line), message time and `time_source`, multi-entry extraction and basic diagnostic counters. |
| v0.2 installation | An older APK was mistakenly reinstalled once. A later replacement hit `INSTALL_FAILED_UPDATE_INCOMPATIBLE` because GitHub Actions debug APK signing keys differed. Uninstall/reinstall worked after saving configuration, but app data/queue cannot survive an uninstall. |
| v0.2 observation | Counters rose from 39 to 60 WhatsApp notification updates while matched updates stayed at 2 and captured messages at 1. Unread notifications were stacked; these figures did not prove that all 21 additional notifications came from selected groups. |
| v0.3.0 | Conservative conversation/title matching, active-child inspection when WhatsApp posts a group summary, and deduplicated capture of visible entries. |
| v0.3 field report (November 15) | User reported **“its working beautifully”** after installation. This was a positive field report, not a prolonged uptime guarantee. |
| v0.4.0 | Adapt outgoing payloads only for Slack Incoming Webhook hosts: visible group, sender, message time, timestamp source, capture time, event ID, message text, and a marked copy of the **original JSON**. Non-Slack receivers keep the original event JSON. Added a formatter test to CI. |
| Slack field use | User confirmed dummy/webhook delivery to Slack. A dummy webhook test calls the sender directly; it **does not** test the WhatsApp listener or exact group matching. The user also reported selected groups failing even though dummy sends worked. |
| Reliability issue (November 16) | User reported that forwarding had run roughly **10:00–18:25** and then stopped. WhatsApp notifications continued appearing on the Redmi, and battery restrictions had already been removed. The precise failure mode was not established from device logs. |
| v0.5.0 | Implemented listener rebind requests after Android disconnection, rescanning of currently active matched child notifications on reconnect/recovery, a periodic inexact recovery JobScheduler job, rescheduling after reboot/app replacement, best-effort persistent foreground service (default ON, user-visible notification), and exception isolation around processing a posted notification. |
| v0.5 validation status | **Changes are present in source but sustained unattended forwarding on the Redmi has not been demonstrated.** A successful compile, installation, foreground start, reconnect and full-day delivery still require verification. |
| v0.6.0 (November 20) | Compact single-screen UI with group list, Add/Edit dialog and collapsed Advanced settings. Each selected WhatsApp group must have one explicitly assigned valid HTTPS webhook URL before saving; no catch-all destination. Each card has a synthetic Send test. Outbox schema upgraded to retain the selected endpoint with each pending event, preventing queued messages from being rerouted by later configuration edits. Migrated groups display the former common URL for review; new routes require explicit entry. |
| v0.6 verification | GitHub Actions compilation and JVM routing tests passed. Actual multi-webhook routing on the Redmi and full-day uptime were not verified. |
| v0.7.0 (December 4) | Reliability-only update: move listener capture/scans to a background executor; use enqueued JobScheduler wakeups to avoid replacing active sending jobs; persist per-message retry time/status in SQLite; allow independent progress for different webhook endpoints; honor Slack 429 Retry-After with paced sends; add a persisted retry job and a 75-second in-process foreground watchdog alongside the 15-minute inexact periodic recovery job; show real listener connection and last confirmed delivery on the home screen. |
| v0.7 verification (December 4) | **GitHub Actions build #35 passed**, including Android APK compilation/artifact publication, existing group/Slack/routing tests, new retry-policy test and SQLite queue ordering/webhook isolation test. **No full-day Redmi test has been completed**, and end-to-end failure recovery remains unverified on device. |

## v0.5 reliability and v0.6 routing implementation

The system-bound `BusNotificationListener` requests `NotificationListenerService.requestRebind()` after a disconnection. On connection or a recovery scan it checks active per-conversation WhatsApp notifications; it skips unattributable group summaries and uses the existing outbox identifiers to avoid ordinary duplicates. A recovery job is scheduled at a **15-minute minimum periodic interval**, but Android/MIUI may postpone it substantially. It also tries to resume pending deliveries.

The **Keep Bus Relay running (persistent notification)** switch is enabled by default in saved settings and starts `RelayKeepAliveService` while forwarding is enabled. The service requests foreground execution; Android can refuse background foreground-service starts. The boot/package-replacement receiver attempts to restore scheduling and request listener reconnection.

v0.6 keeps the v0.5 recovery machinery but restructures routing. New messages are queued with the **specific group-assigned URL**, which delivery uses even if the group configuration later changes. If an old v0.5 queue is migrated, existing items are tied to the previously saved generic URL; they do not silently move to a new route. New routes must supply group name and HTTPS URL together.

**These are best-effort recovery mechanisms, not a promise of continuous delivery.** Notifications that WhatsApp never posted, that Android no longer holds, or that lack an unambiguous selected-group identity cannot be reconstructed from the WhatsApp database.

## Repository references

- [v0.7 release and reliability acceptance tests](V0_7_RELIABILITY_RELEASE.md)
- [v0.7 merged release commit](https://github.com/Tawonga01/notification_for_bus_updates/commit/0d6ad87528e9a1f27642b408c52200e8b2057896)
- [v0.7 successful GitHub Actions build #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670)

- [GitHub Actions — Build Bus Relay APK](https://github.com/Tawonga01/notification_for_bus_updates/actions/workflows/build-apk.yml)
- [v0.2 milestone](https://github.com/Tawonga01/notification_for_bus_updates/commit/3cae87616bad9255b883ccc1842f78fa0f5932a9)
- [v0.3 milestone](https://github.com/Tawonga01/notification_for_bus_updates/commit/c96b77b0fd41f020c3cc7cabf6b5b2c6becf5cc3)
- [v0.4 Slack formatting milestone](https://github.com/Tawonga01/notification_for_bus_updates/commit/5de2911206b2cb946b42ad2bb1c0d5fee7e55f75)
- [v0.5 keep-alive service addition](https://github.com/Tawonga01/notification_for_bus_updates/commit/d28af7a54a90808eea239f4a7bfeceff65f869ab)

## Evidence, limitations and priorities

- This record distinguishes **user-reported results** from features **implemented in source**; no automated test or app screen alone establishes real-world uptime.
- `GroupRouteCache` exists as a helper but is **not used** by the runtime listener; there is no notification-ranking-update callback.
- The app inspects regular `com.whatsapp` notifications and forwards only identifiable selected groups. Automatic wrapping of a long name on-screen is fine; a real newline creates a separate configured entry.
- Exact group matching and some WhatsApp/MIUI notification layouts may still prevent forwarding even when WhatsApp visibly notifies. The Slack dummy result is not evidence that these cases are fixed.
- There is no server-side long-term archive in this repository. Slack Free must **not** be treated as the sole permanent storage system for future analysis.
- Near-term priorities: verify v0.6 APK build/install, per-group destination isolation, safe signing/upgrades, full-day unattended forwarding with selected and unselected groups, timestamp provenance, queue drain after outages, and separate archival storage.

## v0.7 reliability acceptance

A green build is not sufficient. Verify on-device behavior with: (a) a failing endpoint while another destination works, (b) airplane mode then reconnect, (c) a burst of messages to the same Slack webhook, (d) reboot and locked-screen execution, (e) listener disconnection and active-notification reconciliation, and (f) pending queue drain. The app must preserve captured messages on disk until successful HTTP acknowledgement; duplicates remain possible on ambiguous network outcomes. Process/service death and vanished WhatsApp notifications remain Android limitations.
