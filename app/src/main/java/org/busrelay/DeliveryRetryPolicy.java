package org.busrelay;

/** Pure retry policy: never discard a captured message because an HTTP send failed. */
final class DeliveryRetryPolicy {
    private static final long SECOND = 1_000L;
    private static final long MAX_TRANSIENT = 15 * 60 * SECOND;
    private static final long PERMANENT = 60 * 60 * SECOND;

    private DeliveryRetryPolicy() { }

    static boolean permanentError(int status) {
        return status >= 400 && status < 500 && status != 408 &&
            status != 409 && status != 425 && status != 429;
    }

    static long delayMs(int status, int attemptNumber, long retryAfterMs) {
        if (permanentError(status)) return PERMANENT;
        // The server's Retry-After header takes priority, subject to a sane limit.
        if (status == 429 && retryAfterMs > 0) {
            return Math.max(SECOND, Math.min(60 * 60 * SECOND, retryAfterMs));
        }
        int shift = Math.min(8, Math.max(0, attemptNumber - 1));
        return Math.min(MAX_TRANSIENT, 5 * SECOND * (1L << shift));
    }
}
