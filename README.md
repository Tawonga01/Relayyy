# Bus Relay (Android) — v0.3

Standalone independent WhatsApp notification → HTTPS webhook relay.

## Changes from v0.2
- Recheck active individual WhatsApp notifications when stacked summaries update.
- Recheck active child notifications on Android notification ranking/grouping updates.
- Match exact group conversation names, sender @ group, sender (group), and unread-count titles.
- Keep a short-lived association only for the same notification key AND verified sender title.
- Forget the association when a notification is removed; do not retain a notification identity log.
- Test group-title matching and prevent routing unrelated WhatsApp chats.

Multiple groups and JSON sent_at, time_source, and message_time_ms remain available.

## Limitations and privacy
Android Notification Access does not permit reading WhatsApp chat history. If WhatsApp exposes only a generic cross-chat summary, without a readable per-group notification, Bus Relay intentionally declines to forward it because group identity cannot be established safely.
Notification-based capture cannot guarantee every new message. Use a test group and keep clearing OFF.
System notification access is sensitive. Webhook.site is a third-party server; do not forward real private chats while testing.

## Upgrade
Download the latest successful APK artifact from GitHub Actions; extract app-debug.apk.
Install on Windows using ADB: .\adb.exe install -r .\app-debug.apk.
GitHub-hosted builds may use different debug signing keys. INSTALL_FAILED_UPDATE_INCOMPATIBLE requires a matching signing key or reinstall, which wipes Bus Relay settings and pending queue. Save settings before uninstalling.
