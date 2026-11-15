package org.busrelay;

import java.util.Arrays;
import java.util.List;

/** Runs without Android; no actual WhatsApp messages are used. */
public final class GroupMatchingTest {
    public static void main(String[] args) {
        List<String> groups = Arrays.asList("Test Group", "Morning Bus", "Afternoon Bus");
        eq("Test Group", GroupLabelMatcher.conversation("Test Group", groups));
        eq("Test Group", GroupLabelMatcher.conversation("Test Group (3 new messages)", groups));
        eq("Morning Bus", GroupLabelMatcher.title("Alex @ Morning Bus", groups));
        eq("Afternoon Bus", GroupLabelMatcher.title("Beth (Afternoon Bus)", groups));
        eq("Test Group", GroupLabelMatcher.title("Test Group (2)", groups));
        eq(null, GroupLabelMatcher.title("Unrelated Bus", groups));
        eq(null, GroupLabelMatcher.title("Alex @ Unrelated Group", groups));
        eq(null, GroupLabelMatcher.title("Random text mentioning Test Group", groups));
        eq("Alex", GroupLabelMatcher.senderFromGroupTitle("Alex @ Test Group", "Test Group"));
        eq("", GroupLabelMatcher.senderFromGroupTitle("Test Group", "Test Group"));

        GroupRouteCache cache = new GroupRouteCache();
        long t = 1_000_000L;
        eq(null, cache.known("keyA", "Alex", groups, t));
        cache.remember("keyA", "Test Group", "Alex @ Test Group", t);
        eq("Test Group", cache.known("keyA", "Alex", groups, t + 5000));
        eq(null, cache.known("keyA", "Someone else", groups, t + 5000));
        eq(null, cache.known("keyB", "Alex", groups, t + 5000));
        eq(null, cache.known("keyA", "Alex", Arrays.asList("Morning Bus"), t + 5000));
        cache.remember("keyA", "Test Group", "Alex @ Test Group", t);
        eq(null, cache.known("keyA", "Alex", groups, t + 7_200_001));
        cache.remember("keyA", "Test Group", "Alex @ Test Group", t);
        cache.forget("keyA");
        eq(null, cache.known("keyA", "Alex", groups, t + 1));
        cache.remember("keyA", "Test Group", "Test Group", t);
        eq(null, cache.known("keyA", "Alex", groups, t + 1));
        System.out.println("Group matching and per-notification privacy tests passed.");
    }
    private static void eq(String expected, String actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("Expected " + expected + " but got " + actual);
        }
    }
}
