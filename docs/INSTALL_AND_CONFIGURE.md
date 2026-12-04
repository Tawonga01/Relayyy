# Install and configure Bus Relay v0.7 — Redmi Note 9 + Windows

**Version:** `0.7.0` (`versionCode=7`), package `org.busrelay`.

Bus Relay forwards notification-visible messages from selected regular WhatsApp groups to **one explicitly entered HTTPS webhook per group**. The compact interface is retained from v0.6: the home screen has the forwarding switch, group cards, a Save button, a small connection summary and collapsed Advanced settings.

## Download and install

1. On your trusted Windows PC, open [GitHub Actions — Build Bus Relay APK](https://github.com/Tawonga01/notification_for_bus_updates/actions/workflows/build-apk.yml).
2. Choose [the successful v0.7 build #35](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/47356829670) for release commit `0d6ad87`; download artifact `BusRelay-debug-APK` and unzip to get `app-debug.apk`. The workflow currently retains artifacts for seven days. Do not accidentally install an older APK.
3. Install Google's [Android Platform-Tools](https://developer.android.com/tools/releases/platform-tools), enable USB debugging on the Redmi in Developer options, and connect the phone to the trusted PC.
4. From PowerShell in a folder containing `adb.exe` and `app-debug.apk`:

```powershell
.\adb.exe devices
.\adb.exe install -r .\app-debug.apk
.\adb.exe shell dumpsys package org.busrelay | findstr /i "versionCode versionName"
```

Verify `versionCode=7` and `versionName=0.7.0`. Turn USB debugging off when finished.

### If the update cannot install

GitHub-hosted debug builds can use **different signing keys**. The error `INSTALL_FAILED_UPDATE_INCOMPATIBLE` means Android rejects an update signed by a different key.

**Before considering uninstall:**
- Save the exact group-name list and all webhook URLs somewhere secure. Treat Slack Incoming Webhook URLs as credentials.
- Open Bus Relay and check the **pending sends** number. Uninstalling deletes the local SQLite queue; undelivered updates could be lost.
- Use a compatible signing key if available. Otherwise, if you explicitly accept losing app data and pending messages:

```powershell
.\adb.exe uninstall org.busrelay
.\adb.exe install .\app-debug.apk
```

Uninstalling Bus Relay does **not** delete WhatsApp chats, but it **does** erase Bus Relay settings, queued messages and notification-access permission. Do not disable Play Protect simply to overcome an installation warning.

## Configure v0.7 (compact interface)

1. Open **Bus Relay · v0.7**.
2. Tap **+ Add group**. Enter **one complete WhatsApp group name** and **its required HTTPS webhook URL**. Both fields must be filled. A name that *visually wraps* on a narrow screen is fine; an actual newline is not allowed inside one group's name.
3. Repeat for each group. Tap **Edit** on a group card to update its name or URL. **No fallback webhook is used.** Two groups may intentionally use the same URL, but the URL must be explicitly entered for each group.
4. Enable **Forward bus updates** and tap **Save changes**. The app refuses to save if a group has a missing/invalid HTTPS URL, a duplicate group name, or if forwarding is enabled with zero routes. Changing fields in a dialog creates draft changes; tap **Save changes** to apply them.
5. Expand **Advanced settings**. Keep **Keep Bus Relay running** ON for Xiaomi (persistent notification, extra battery usage); leave **Clear delivered notifications** OFF until real delivery is proven. Enable title fallback only as needed for the group notification format.
6. Choose **Open notification access settings**, grant Notification Access, and check the connection summary. A permission grant is not proof that WhatsApp is producing matching notifications.

### Upgrading from v0.5

Existing group names and the old shared webhook are **prefilled into individual route entries** on the new screen. Review every entry and replace its URL if you want separate destinations. **New groups never inherit the old URL automatically.**

Undelivered events already in the v0.5 queue are migrated to the old shared endpoint where that endpoint was valid. Newly captured v0.6 events store the **destination URL at capture time**; changing/deleting a route later will not redirect pending events to another webhook.

## Slack versus generic HTTPS webhooks

- For a recognized Slack Incoming Webhook (`https://hooks.slack.com/services/...`), Bus Relay converts the payload into a readable Slack post containing group, sender when available, message time (UTC), timestamp source, capture time, event ID, message body and a marked copy of the original JSON.
- For other HTTPS destinations, it posts the **original JSON** unchanged. See [WEBHOOK_JSON.md](WEBHOOK_JSON.md).
- Do not publish complete webhook URLs in chat, screenshots or GitHub. Slack Free is not a reliable permanent archive for future analysis.

## What v0.7 automatically repairs

While the visible foreground service is running, an in-process check requests a listener scan and queue recovery roughly every 75 seconds. Android's inexact 15-minute recovery job provides a second check when scheduled. If a webhook fails, its oldest captured message is kept on disk with a retry time; a different webhook continues independently. HTTP 429 Retry-After is respected when present. Bus Relay cannot recover messages that WhatsApp never exposed or that have vanished from Android's active notifications before capture. The actual Redmi must still be tested; the recovery interval is **not guaranteed**.

## Test each group-to-webhook route

1. After configuring destinations, tap **Send test** on a group card. This sends a **synthetic** payload directly to *that group's* webhook and tells you whether the HTTPS send path works. It bypasses WhatsApp notifications and group matching.
2. With WhatsApp in the background, have another person send three distinct messages to your **first selected group**. Confirm the actual Android notifications appear and only the assigned webhook receives the updates.
3. Repeat with a **second selected group assigned to a different URL**. Verify that the groups' messages do **not cross between destinations**, and confirm sender and timestamp fields when WhatsApp exposes them.
4. Confirm that a non-selected group and a personal chat are **not** forwarded.
5. Keep the phone locked and unattended during a full operating day; test forwarding beyond the previously reported 18:25 interruption, and after a restart if practical.
6. If the network was interrupted, confirm pending sends drain once it returns. Messages queued before a destination change continue using their original URL.

**Evidence:** v0.3 was user-reported working on the Redmi on November 15, 2026. On November 16, forwarding reportedly stopped around 18:25 even though WhatsApp notifications continued. v0.5 added basic recovery; v0.7 adds persistent retry scheduling and per-webhook failure isolation. **The merged v0.7 APK build and its automated tests passed on December 4, 2026; installation, real webhook recovery and continuous unattended operation on the Redmi still require verification.**

## Common problems

| Symptom | What to check |
|---|---|
| App won't save | Each configured group must have its own valid HTTPS URL and a unique, complete name; enabling forwarding requires at least one route. |
| Dummy arrives, real messages don't | A dummy tests only HTTPS sending, not Android notification capture, exact group matching or extraction. |
| Wrong group destination | Check the individual route's URL; pending messages remain pinned to the URL assigned when queued. |
| Group name wraps across screen | Visual wrapping is normal. An inserted Enter/newline is not. |
| Notification access granted but no deliveries | Confirm WhatsApp notifications arrive; the listener may be disconnected or the notification may lack identifiable selected-group metadata. |
| Persistent notification absent | Confirm forwarding and Keep Bus Relay running are ON; Android/MIUI can restrict foreground-service starts. |
| New APK cannot replace old one | Check signing mismatch; preserve settings and queued events before uninstalling. |

See [OPERATIONS_AND_LIMITATIONS.md](OPERATIONS_AND_LIMITATIONS.md) for the implementation and privacy limits, and [the v0.7 release verification and Redmi acceptance tests](V0_7_RELIABILITY_RELEASE.md) for the exact recovery test procedure.
