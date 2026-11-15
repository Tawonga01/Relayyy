package org.busrelay;

public final class SlackMessageFormatterTest {
    public static void main(String[] args) {
        String original = "{\"group\":\"Morning Bus\",\"sender\":\"Alex\",\"text\":\"Delayed\",\"sent_at\":\"2026-11-15T18:20:00Z\",\"time_source\":\"messaging_style\",\"event_id\":\"abc123\"}";
        String formatted = SlackMessageFormatter.format(
            "Morning Bus", "Alex", "Delayed", "2026-11-15T18:20:00Z",
            "messaging_style", "2026-11-15T18:20:05Z",
            "abc123", "messaging_style", original, false);
        assertContains(formatted, "Group: Morning Bus");
        assertContains(formatted, "Sender: Alex");
        assertContains(formatted, "Message time (UTC): 2026-11-15T18:20:00Z");
        assertContains(formatted, "Time source: messaging_style");
        assertContains(formatted, "Event ID: abc123");
        assertContains(formatted, "BEGIN_BUS_RELAY_JSON\n" + original + "\nEND_BUS_RELAY_JSON");
        String dummy = SlackMessageFormatter.format("TEST ONLY", "",
            "Dummy", "2026-11-15T18:20:00Z", "synthetic", "",
            "dummy-1", "", "{\"test\":true}", true);
        assertContains(dummy, "Bus Relay TEST update");
        assertContains(dummy, "Sender: (not available)");
        System.out.println("Slack message formatting tests passed.");
    }
    private static void assertContains(String value, String expected) {
        if (!value.contains(expected)) throw new AssertionError("Missing: " + expected);
    }
}
