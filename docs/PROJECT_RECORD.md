# Project record — November 15, 2026

## Purpose

Create a self-owned Android application that forwards updates from **selected WhatsApp bus-update groups** to an HTTPS endpoint, initially Webhook.site and eventually an online bus notice board. The working device was a **Xiaomi Redmi Note 9**, and the user's computer was Windows. The user chose a **standalone Java Android app** independent of the upstream `cobanov/notification-relay-webhook` project.

## Milestones

| Version | Change / observation |
|---|---|
| v0.1.0 | Initial app: one exact selected group, notification listener, HTTPS webhook, dummy send, SQLite outbox and JobScheduler retries. The initial GitHub build-workflow setup needed Android SDK fixes before the first APK compiled. |
| v0.1 install | Android/Play Protect warned about sensitive notification access. An installation via Google's ADB on a trusted Windows PC succeeded without disabling Play Protect. |
| v0.1 verification | Dummy Webhook.site POST succeeded; a real selected WhatsApp group notification also reached Webhook.site. Subsequent messages were not reliably forwarded. |
| v0.2.0 | Multi-group configuration (one name per line), timestamp fields with provenance, multi-entry notification extraction, and diagnostic counters. |
| v0.2 installation | An old APK was inadvertently reinstalled first (`versionCode=1`); a later update failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE` because debug signatures differed. Saving settings, uninstalling v0.1 and installing the correct APK resolved installation. |
| v0.2 diagnostics | The phone reported 39 then 60 WhatsApp updates while matched updates remained at 2 and captured messages at 1. The user observed unread WhatsApp notifications stacking without further deliveries. |
| v0.3.0 | Added conservative group title matching and rescanning active child notifications upon posted WhatsApp stack summaries, while retaining multi-group selection and JSON timestamps. |
| v0.3 field report | After a successful GitHub build and installation, the user stated: **“its working beautifully”**. This is the latest first-hand test outcome in this record. |

## Repository references

- [Initial working build](https://github.com/Tawonga01/notification_for_bus_updates/actions/runs/43731452810)
- [v0.2 change commit](https://github.com/Tawonga01/notification_for_bus_updates/commit/3cae87616bad9255b883ccc1842f78fa0f5932a9)
- [v0.3 change commit](https://github.com/Tawonga01/notification_for_bus_updates/commit/c96b77b0fd41f020c3cc7cabf6b5b2c6becf5cc3)
- [Build workflow](https://github.com/Tawonga01/notification_for_bus_updates/actions/workflows/build-apk.yml)

## Notes on evidence and scope

- The successful v0.3 performance was **reported by the user**, not measured with an automated end-to-end test suite or independently inspected phone logs.
- Automated CI group matching/privacy helper tests are included, but they do not prove end-to-end delivery on all WhatsApp versions.
- A helper for cached group-routing decisions exists in source; as of this documentation, it is **not connected to the current notification listener**. Documentation focuses on the runtime implementation.
- Further reliability testing should include locked-screen delivery, multiple selected groups and non-selected conversations, and comparing webhook timestamps with the notification text.
- The online notice-board receiver is a future project stage; this repository currently supplies the Android sender only.
