package org.busrelay;

/** Plain-text Slack rendering; original event JSON remains available for later extraction. */
final class SlackMessageFormatter {
    private SlackMessageFormatter() { }

    static String format(String group, String sender, String message,
                         String sentAt, String timeSource, String capturedAt,
                         String eventId, String extraction, String originalJson,
                         boolean isTest) {
        StringBuilder out = new StringBuilder();
        out.append(isTest ? "Bus Relay TEST update\n" : "Bus Relay bus update\n");
        out.append("Group: ").append(orUnknown(group)).append('\n');
        out.append("Sender: ").append(orUnknown(sender)).append('\n');
        out.append("Message time (UTC): ").append(orUnknown(sentAt)).append('\n');
        out.append("Time source: ").append(orUnknown(timeSource)).append('\n');
        out.append("Captured at (UTC): ").append(orUnknown(capturedAt)).append('\n');
        out.append("Extraction: ").append(orUnknown(extraction)).append('\n');
        out.append("Event ID: ").append(orUnknown(eventId)).append("\n\n");
        out.append("Message:\n").append(message).append("\n\n");
        out.append("Original JSON for processing:\n");
        out.append("BEGIN_BUS_RELAY_JSON\n").append(originalJson);
        out.append("\nEND_BUS_RELAY_JSON");
        return out.toString();
    }

    private static String orUnknown(String value) {
        return value == null || value.trim().isEmpty() ? "(not available)" : value;
    }
}
