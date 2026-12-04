package org.busrelay;

public final class DeliveryRetryPolicyTest {
    public static void main(String[] args) {
        eq(5_000, DeliveryRetryPolicy.delayMs(-1, 1, 0));
        eq(10_000, DeliveryRetryPolicy.delayMs(503, 2, 0));
        eq(900_000, DeliveryRetryPolicy.delayMs(503, 20, 0));
        eq(12_000, DeliveryRetryPolicy.delayMs(429, 1, 12_000));
        eq(3_600_000, DeliveryRetryPolicy.delayMs(429, 1, 9_000_000));
        eq(3_600_000, DeliveryRetryPolicy.delayMs(404, 1, 0));
        if (!DeliveryRetryPolicy.permanentError(410) ||
            DeliveryRetryPolicy.permanentError(429) ||
            DeliveryRetryPolicy.permanentError(500))
            throw new AssertionError("HTTP status classifications incorrect");
        System.out.println("Durable delivery retry policy tests passed.");
    }
    private static void eq(long expected, long actual) {
        if (expected != actual)
            throw new AssertionError("Expected "+expected+" but got "+actual);
    }
}
