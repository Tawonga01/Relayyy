package org.busrelay;

import org.json.JSONException;
import org.json.JSONObject;
import java.net.URI;

/** Render only Slack webhook requests; leave every other HTTPS receiver unchanged. */
final class SlackWebhookAdapter {
    private SlackWebhookAdapter() { }

    static boolean isSlackEndpoint(String endpoint) {
        try {
            String host = new URI(endpoint).getHost();
            return host != null &&
                (host.equalsIgnoreCase("hooks.slack.com") ||
                 host.equalsIgnoreCase("hooks.slack-gov.com"));
        } catch (Exception ignored) { return false; }
    }

    static String prepare(String endpoint, String originalPayload) throws JSONException {
        String host;
        try {
            host = new URI(endpoint).getHost();
        } catch (Exception ignored) { return originalPayload; }

        if (host == null ||
            (!host.equalsIgnoreCase("hooks.slack.com") &&
             !host.equalsIgnoreCase("hooks.slack-gov.com"))) {
            return originalPayload;
        }

        JSONObject event = new JSONObject(originalPayload);
        String visible = SlackMessageFormatter.format(
            event.optString("group", ""),
            event.optString("sender", ""),
            event.optString("text", ""),
            event.optString("sent_at", ""),
            event.optString("time_source", ""),
            event.optString("captured_at", ""),
            event.optString("event_id", ""),
            event.optString("extraction", ""),
            originalPayload,
            event.optBoolean("test", false));

        JSONObject slack = new JSONObject();
        slack.put("text", visible);
        slack.put("mrkdwn", false);
        slack.put("unfurl_links", false);
        slack.put("unfurl_media", false);
        return slack.toString();
    }
}
