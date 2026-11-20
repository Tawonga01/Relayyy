package org.busrelay;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class GroupRouteRulesTest {
    public static void main(String[] args) {
        List<String> groups = Arrays.asList(
            "Morning Buses",
            "Pavillion Bulawayo to Harare,Chitungwiza with Smart Travel coaches");
        List<String> urls = Arrays.asList(
            "https://hooks.slack.com/services/a",
            "https://example.org/second");

        eq(null, GroupRouteRules.check(groups, urls, true));
        eq("https://hooks.slack.com/services/a",
            GroupRouteRules.endpointFor("MORNING BUSES", groups, urls));
        eq("https://example.org/second",
            GroupRouteRules.endpointFor(groups.get(1), groups, urls));
        eq("", GroupRouteRules.endpointFor("Unselected group", groups, urls));

        assertError(GroupRouteRules.check(groups,
            Arrays.asList(urls.get(0), ""), true));
        assertError(GroupRouteRules.check(groups,
            Arrays.asList(urls.get(0), "http://example.org/not-secure"), true));
        assertError(GroupRouteRules.check(groups,
            Arrays.asList(urls.get(0), "https://example.org/#fragment"), true));
        assertError(GroupRouteRules.check(
            Arrays.asList("Morning Buses", "morning buses"), urls, true));
        assertError(GroupRouteRules.check(
            Arrays.asList("Morning\nBuses", "Second"), urls, true));
        assertError(GroupRouteRules.check(
            Collections.emptyList(), Collections.emptyList(), true));

        eq(null, GroupRouteRules.check(
            Collections.emptyList(), Collections.emptyList(), false));
        System.out.println("Per-group routing and required-webhook tests passed.");
    }

    private static void assertError(String error) {
        if (error == null) throw new AssertionError("Expected validation failure");
    }
    private static void eq(String expected, String actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError("Expected " + expected + " but got " + actual);
    }
}
