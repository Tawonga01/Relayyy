# Webhook JSON format — Bus Relay v0.3

## Transport

Each captured message produces a separate **HTTP POST** with `Content-Type: application/json; charset=utf-8` to the configured **HTTPS** endpoint. The sender expects a 2xx response; non-2xx responses are queued for retry through Android JobScheduler.

The app does **not** authenticate with an API key or HMAC. A secret URL may serve as a bearer-like credential; keep it private and add proper authentication on the future notice-board backend.

## Representative captured event

This example is **illustrative**, not a copy of a real user's message:

```json
{
  "source": "bus_relay_android",
  "event_id": "<sha256-message-identifier>",
  "group": "Morning Bus",
  "sender": "Example Sender",
  "text": "TEST: Bus 12 is delayed",
  "sent_at": "2026-11-15T18:20:00Z",
  "message_time_ms": 1794766800000,
  "time_source": "messaging_style",
  "notification_posted_at": "2026-11-15T18:20:03Z",
  "captured_at": "2026-11-15T18:20:04Z",
  "extraction": "messaging_style",
  "completeness": "unverified_notification_content"
}
```

The above times and text are examples, not real captured payloads. Timestamps ending in `Z` use UTC. Convert to the viewer's local time zone only when displaying the notice.

| Field | Meaning |
|---|---|
| `source` | Identifies this Android app; value `bus_relay_android`. |
| `event_id` | Hashed deduplication identifier derived from available group, sender, text, time and/or notification identity. Not a WhatsApp server-side message ID. |
| `group` | Configured allowlisted group name selected by the listener. |
| `sender` | Sender name when Android's notification contains one; otherwise empty. |
| `text` | Text exposed by the Android notification. It may be incomplete or differ from chat content. |
| `sent_at` | ISO-8601 UTC timestamp inferred from the available notification data. **Not always the real sent time.** |
| `message_time_ms` | Millisecond timestamp used for `sent_at`. |
| `time_source` | `messaging_style` (per-message timestamp supplied by Android's MessagingStyle data), `notification_when`, or `notification_post_time` (fallback). |
| `notification_posted_at` | Android notification post time, in UTC. |
| `captured_at` | Time Bus Relay assembled the payload, in UTC. |
| `extraction` | One of `messaging_style`, `text_lines`, `expanded_text`, `notification_text`. |
| `completeness` | Currently `unverified_notification_content` for real notifications. |

For a **dummy** webhook message, the payload has `"test": true`, `"group": "TEST ONLY"`, `"time_source": "synthetic"`, `"completeness": "synthetic"`, and a unique `dummy-` event ID. It isn't a WhatsApp message.

## Suggested receiver behavior

- Validate HTTPS at the receiver and authenticate future production endpoints.
- Use `event_id` for **best-effort** idempotency and expect possible duplicates; IDs aren't guaranteed globally unique across all notification presentations.
- Do not assume a missing message can be recovered later from the Android device.
- Render message text as *untrusted text*; escape HTML before displaying on the notice board.
- Display the provenance or a warning when `time_source` is not `messaging_style`.
- Apply sensible data retention, access control, and consent rules before using real bus updates.
