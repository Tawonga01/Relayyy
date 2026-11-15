# Operations, troubleshooting and limitations

## How data flows

```text
WhatsApp Android notification
   -> NotificationListenerService (WhatsApp package only)
   -> Exact allowlisted-group check / optional title fallback
   -> Extract available MessagingStyle entries or text fallback
   -> Local SQLite pending queue + deduplication
   -> Android JobScheduler -> HTTPS POST -> webhook receiver
```

The app has no LAN HTTP server and does not read WhatsApp's private message database.

## Why the first version appeared to send only one message

Observed on Redmi Note 9 during November 15, 2026 tests: dummy delivery succeeded, and one real group notification was delivered, but later unread messages were not forwarded. The user saw a stack of unread WhatsApp messages and opened the WhatsApp group to read them. Diagnostics showed **39 → 60 WhatsApp notification updates**, while **matched group updates remained 2** and **captured messages remained 1**. This indicated that messages were arriving as WhatsApp notification activity but the app's matching/extraction path did not recognize additional relevant group content. Other chats might also have contributed to the 21 updates.

In v0.3, code changes add conservative title variants and group-summary rescanning. The user subsequently reported the app **“working beautifully”**. This is field validation on that phone; detailed multi-device coverage and guarantees were not established.

## Current matching behavior

- Only notifications from `com.whatsapp` are inspected for possible forwarding.
- A notification flagged as a **group summary** or an ongoing notification is never forwarded as if it were an individual group message.
- A match requires the configured group name to appear in Android conversation-title metadata, or (when title fallback is enabled) in a supported title format.
- Matching is case-insensitive but is *not* based on whether the message body mentions a group.
- On a posted WhatsApp summary, the listener scans currently active child notifications and tries to match each individually.
- Multiple entries in Android's `EXTRA_MESSAGES` are individually extracted when available; `EXTRA_TEXT_LINES`, `EXTRA_BIG_TEXT`, or `EXTRA_TEXT` are fallbacks.
- A cached route helper exists in source but **is not wired into the current v0.3 notification listener**; likewise the listener does not yet use a notification-ranking-update callback.

Do not interpret a stack with no identifiable per-group child notification as proof that every unread message can be safely extracted. It cannot.

## Sending and retries

- Payloads are placed in a private SQLite queue on the Redmi.
- A JobScheduler job with network requirements sends JSON POSTs over HTTPS; failed deliveries remain queued for retry.
- Success is a 2xx HTTP response. The app stores successfully sent identifiers for deduplication for up to seven days.
- The app has a *best-effort* delivery model: it does not guarantee exactly-once processing, full capture, or continuous background execution on all versions of MIUI.
- Optional notification clearing takes place only if the same notification signature remains active after delivery. Leave OFF during testing.

## Common symptoms

| Symptom | Check / suggested action |
|---|---|
| Dummy POST works, real messages don't | Confirm **Notification access: Granted**, the exact selected group names, forwarding ON, WhatsApp notifications enabled, WhatsApp in background, and title fallback setting. |
| One group works, others don't | Check each group name is on its own line, matches WhatsApp exactly, and no contact has a confusingly similar name. |
| New messages aren't recognized | Look at notification update/match counters, test with the notification shade untouched, and confirm the messages actually create Android notifications; Android may suppress or summarize some. |
| Queue count rises; webhook receives nothing | Check HTTPS URL, internet connection, receiver's HTTP response and retry behavior. Re-test dummy endpoint. |
| Messages arrive late or stop when locked | Review MIUI battery/background restrictions for Bus Relay and WhatsApp, and confirm notification access remains granted. Make only necessary per-app changes. |
| App says Success but UI is old | Use `adb shell dumpsys package org.busrelay | findstr /i "versionCode versionName"` and ensure the extracted APK came from the intended commit/build. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Different debug signing keys; preserve settings, check pending queue, then use a compatible key or reinstall only with informed consent. |
| Play Protect blocks APK installation | Keep Play Protect enabled. The development installation route used a trusted Windows PC with official Android Debug Bridge. Security scanning may still block an app; don't bypass warnings without understanding the implications. |

## Security boundary

- Android Notification Listener permission can expose **notifications from other apps** even if Bus Relay code filters to WhatsApp afterward.
- HTTPS is enforced for the endpoint; cleartext HTTP is disallowed in the manifest.
- Android backup is disabled for the app.
- No LAN listener/server is exposed.
- Webhook URL is stored in local app preferences, not specially encrypted. The server authenticates neither the app nor the sender other than knowing the URL.
- Webhook.site is a third party; use test-only messages there. Never assume your chat data is private after forwarding it.
- Dismissing a notification is **not the same as marking WhatsApp messages read**.
- To protect private chats, the implementation deliberately skips ambiguous group summaries. Title fallback can still be fooled by a personal contact with a matching title, so validate filtering with an unrelated-chat test.

## Operational test checklist

- [ ] Correct v0.3 version installed.
- [ ] Notification access granted; HTTPS endpoint configured.
- [ ] Forwarding ON and exact group names saved.
- [ ] Dummy webhook POST succeeds.
- [ ] Three distinct messages sent to selected test group appear individually.
- [ ] Second selected test group works.
- [ ] Unselected group or private chat is **not** forwarded.
- [ ] The app continues working while screen is locked.
- [ ] Timestamp fields and `time_source` make sense.
- [ ] Any pending queue count returns to zero.

For production, consider stable APK signing, authenticated receiver, secure storage for endpoint credentials, logging policy, retention limits, and longer reliability testing.
