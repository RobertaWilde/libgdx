package com.feedback.cooldown;

import java.util.concurrent.TimeUnit;

/** Internal saturating time arithmetic. */
final class CooldownTimes {
    static final long MAX_DURATION_NANOS = Long.MAX_VALUE - 1L;
    private static final long NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1L);

    private CooldownTimes() {
    }

    static long secondsToNanos(double seconds) {
        if (!Double.isFinite(seconds) || seconds <= 0.0d) {
            return 0L;
        }
        if (seconds > (double) (Long.MAX_VALUE / NANOS_PER_SECOND)) {
            return MAX_DURATION_NANOS;
        }
        double nanos = seconds * (double) NANOS_PER_SECOND;
        if (!Double.isFinite(nanos) || nanos >= (double) Long.MAX_VALUE) {
            return MAX_DURATION_NANOS;
        }
        return (long) nanos;
    }

    static long deadline(long nowNanos, long durationNanos) {
        if (durationNanos <= 0L) {
            return nowNanos;
        }
        try {
            return Math.addExact(nowNanos, durationNanos);
        } catch (ArithmeticException ignored) {
            return Long.MAX_VALUE;
        }
    }

    static long remaining(long deadlineNanos, long nowNanos) {
        long difference;
        try {
            difference = Math.subtractExact(deadlineNanos, nowNanos);
        } catch (ArithmeticException ignored) {
            return Long.MAX_VALUE;
        }
        return difference > 0L ? difference : 0L;
    }
}
