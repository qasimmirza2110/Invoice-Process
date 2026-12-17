package com.actify.invoice.queue;

/**
 * Lets integration tests check the retry delay while keeping the worker's calculation
 * package-private.
 */
public final class BackoffAccess {

    private BackoffAccess() {
    }

    public static long seconds(int attemptNumber, double random) {
        return ExtractionWorker.backoffSeconds(attemptNumber, random);
    }
}
