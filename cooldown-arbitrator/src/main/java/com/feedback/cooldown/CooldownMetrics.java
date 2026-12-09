package com.feedback.cooldown;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe audit counters.
 *
 * <p>Hot counters are partitioned by arbitration stripe and mutated while that stripe's lock is
 * held. Getters aggregate the partitions. Rare invalid/observer paths and the capacity counter
 * use atomics.
 */
public final class CooldownMetrics {
    static final class StripeCounters {
        private volatile long calls;
        private volatile long allowed;
        private volatile long rejected;
        private volatile long invalid;
        private volatile long capacity;
        private volatile long duplicate;
        private volatile long sanitized;
        private volatile long repaired;
    }

    private final StripeCounters[] stripes;
    private final AtomicLong trackedEntryCount = new AtomicLong();
    private final AtomicLong observerErrorCount = new AtomicLong();
    private final AtomicLong coldInvalidCount = new AtomicLong();
    private final AtomicLong coldRejectedCount = new AtomicLong();

    public CooldownMetrics() {
        this(1);
    }

    CooldownMetrics(int stripeCount) {
        int size = Math.max(1, stripeCount);
        this.stripes = new StripeCounters[size];
        for (int i = 0; i < size; i++) {
            this.stripes[i] = new StripeCounters();
        }
    }

    void recordDecision(ArbitrationResult result, int stripe) {
        StripeCounters counters = stripes[stripe];
        counters.calls++;
        if (result.isAllowed()) {
            counters.allowed++;
            return;
        }
        counters.rejected++;
        switch (result.getCode()) {
            case INVALID_REQUEST:
                counters.invalid++;
                break;
            case CAPACITY_EXCEEDED:
                counters.capacity++;
                break;
            case DUPLICATE_REQUEST:
                counters.duplicate++;
                break;
            default:
                break;
        }
    }

    void recordAllowedDecision(int stripe) {
        StripeCounters counters = stripes[stripe];
        counters.calls++;
        counters.allowed++;
    }

    void recordSanitized(int stripe) {
        stripes[stripe].sanitized++;
    }

    void recordRepaired(int stripe) {
        stripes[stripe].repaired++;
    }

    void recordInvalidBeforeLock() {
        coldInvalidCount.incrementAndGet();
        coldRejectedCount.incrementAndGet();
    }

    void recordObserverError() {
        observerErrorCount.incrementAndGet();
    }

    AtomicLong trackedEntryCount() {
        return trackedEntryCount;
    }

    public long getArbitrationCalls() {
        long total = coldInvalidCount.get();
        for (StripeCounters counters : stripes) {
            total += counters.calls;
        }
        return total;
    }

    public long getAllowedCount() {
        long total = 0L;
        for (StripeCounters counters : stripes) {
            total += counters.allowed;
        }
        return total;
    }

    public long getRejectedCount() {
        long total = coldRejectedCount.get();
        for (StripeCounters counters : stripes) {
            total += counters.rejected;
        }
        return total;
    }

    public long getInvalidRequestCount() {
        long total = coldInvalidCount.get();
        for (StripeCounters counters : stripes) {
            total += counters.invalid;
        }
        return total;
    }

    public long getCapacityRejectionCount() {
        long total = 0L;
        for (StripeCounters counters : stripes) {
            total += counters.capacity;
        }
        return total;
    }

    public long getDuplicateRequestCount() {
        long total = 0L;
        for (StripeCounters counters : stripes) {
            total += counters.duplicate;
        }
        return total;
    }

    public long getSanitizedInputCount() {
        long total = 0L;
        for (StripeCounters counters : stripes) {
            total += counters.sanitized;
        }
        return total;
    }

    public long getCorruptedEntryRepairCount() {
        long total = 0L;
        for (StripeCounters counters : stripes) {
            total += counters.repaired;
        }
        return total;
    }

    public long getObserverErrorCount() {
        return observerErrorCount.get();
    }

    public long getTrackedEntryCount() {
        return trackedEntryCount.get();
    }
}
