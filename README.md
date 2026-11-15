# Bus Relay (Android) — v0.2

Standalone WhatsApp notification → HTTPS webhook relay.

## Changes

- Multiple exact WhatsApp group names, one per line; migrates previous group name on upgrade.
- Parses accessible updates/bundled MessagingStyle messages and text-lines fallbacks.
- Adds UTC `sent_at`, `time_source`, `message_time_ms`, `notification_posted_at`, and `captured_at` fields.
- Stable message identifiers for notification updates and in-app diagnostics.

`time_source=messaging_style` indicates WhatsApp's exposed per-message timestamp. Other time sources are notification timestamp fallbacks, not verified original send times.

**Limits:** Notification-based capture cannot guarantee every WhatsApp message. WhatsApp or Android may combine, truncate, suppress, or omit notifications. Keep clear-after-send OFF for testing. Notification Access is sensitive and broad; app filtering does not constrain Android permissions. Use dummy messages on third-party Webhook.site.

**Upgrade:** Download latest successful Actions artifact, extract `app-debug.apk`, and try `adb install -r app-debug.apk` (PowerShell: `.\adb.exe install -r .\app-debug.apk`). GitHub Actions debug signing keys can differ per run; `INSTALL_FAILED_UPDATE_INCOMPATIBLE` means uninstall/reinstall is required unless the app is rebuilt with the prior signing key. Uninstall erases settings and queued messages.
