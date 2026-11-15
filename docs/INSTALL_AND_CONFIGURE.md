# Installation and configuration — Windows + Xiaomi Redmi Note 9

## Prerequisites
- Trusted Windows PC and a USB data cable.
- Redmi Note 9 with USB debugging enabled.
- A successful GitHub Actions APK build from this private repository.
- A test WhatsApp group, a known sender, and an HTTPS receiving endpoint (for example a temporary Webhook.site URL for **synthetic/test messages only**).

## Build artifact

Open [GitHub Actions — Build Bus Relay APK](../actions/workflows/build-apk.yml) (or use the Actions tab), choose the intended successful commit/build, then download the **BusRelay-debug-APK** artifact. Extract the ZIP to obtain **app-debug.apk**. Verify it really comes from the desired build, not an older ZIP. The workflow retains artifacts for **7 days**.

## Prepare ADB on Windows

1. Download Google's [Android Platform-Tools for Windows](https://developer.android.com/tools/releases/platform-tools).
2. Extract the package to a folder containing `adb.exe`.
3. On the Redmi, go to **Settings → About phone → MIUI version**, tap seven times to enable Developer options.
4. In **Settings → Additional settings → Developer options**, enable **USB debugging**.
5. Connect to your own trusted Windows computer and authorize its USB debugging prompt.
6. Open PowerShell inside the folder containing `adb.exe` and run:

```powershell
.\adb.exe devices
```

The device should show **device** rather than **unauthorized**. Turn USB debugging OFF again when testing is complete.

## Install

Put the *new* `app-debug.apk` beside `adb.exe` and run:

```powershell
.\adb.exe install -r .\app-debug.apk
.\adb.exe shell dumpsys package org.busrelay | findstr /i "versionCode versionName"
```

For v0.3.0 expect `versionCode=3` and `versionName=0.3.0`. An ADB `Success` result by itself does **not** prove you installed the new version—check the version on the phone.

### Signature mismatch

A previous upgrade produced:

```text
INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package org.busrelay signatures do not match previously installed version
```

GitHub-hosted debug builds may be signed with different ephemeral debug keys. Android correctly rejects an update signed with a different key. **Before uninstalling**, copy your HTTPS URL and exact group list, and check that the queue has no messages you need to preserve. Then, if you accept losing the app's local settings and pending outbox:

```powershell
.\adb.exe uninstall org.busrelay
.\adb.exe install .\app-debug.apk
```

Uninstalling Bus Relay does **not** uninstall WhatsApp or delete its chats. It **does** erase Bus Relay preferences, notification permission grants and its SQLite delivery queue. A stable signing key should be adopted for subsequent production upgrades. Never disable Play Protect just to overcome an installation warning.

## Configure v0.3

1. Open **Bus Relay · v0.3**.
2. Enter WhatsApp group names **exactly**, one per line; don't enter commas between them.
3. Enter an HTTPS webhook URL. Treat unique endpoint URLs as secrets.
4. Turn **Forward notifications from selected WhatsApp groups** ON.
5. Enable **Allow notification-title fallback** only if needed. It can misidentify a contact with a group-like name; use distinctive names and test privacy.
6. Leave **Clear matching notifications after successful delivery** OFF initially.
7. Tap **Save settings**.
8. Tap **Grant / check notification access**. Confirm **Notification access: Granted**.

## Test

1. Tap **Send DUMMY message to webhook** and check for a POST at the endpoint.
2. Ask another account to send three distinct messages, several seconds apart, to a selected *test group*, while WhatsApp remains in the background.
3. Check that each visible, identifiable message reaches the endpoint and has the correct group name and timestamp provenance.
4. Send a test message to an unselected group and verify that it **does not** appear.
5. Repeat with the Redmi screen locked and watch for MIUI background or power-management effects.

The user reported v0.3 **“working beautifully”** on the Redmi on November 15, 2026. That is a positive field report, not a certification that every type of WhatsApp notification or device state has been tested.
