package com.feedback.cooldown;

/** Mutable deadline record owned by the arbitrator. */
final class CooldownEntry {
    private long startedAtNanos;
    private long durationNanos;
    private long expiresAtNanos;
    private long integrityChecksum;

    CooldownEntry(long nowNanos, long durationNanos) {
        restart(nowNanos, durationNanos);
    }

    void restart(long nowNanos, long durationNanos) {
        this.startedAtNanos = nowNanos;
        this.durationNanos = durationNanos;
        this.expiresAtNanos = CooldownTimes.deadline(nowNanos, durationNanos);
        this.integrityChecksum = startedAtNanos ^ durationNanos ^ expiresAtNanos;
    }

    long remainingAt(long nowNanos) {
        return CooldownTimes.remaining(expiresAtNanos, nowNanos);
    }

    boolean activeAt(long nowNanos) {
        return remainingAt(nowNanos) > 0L;
    }

    boolean consistent() {
        return expiresAtNanos == CooldownTimes.deadline(startedAtNanos, durationNanos);
    }

    boolean intact() {
        return integrityChecksum == (startedAtNanos ^ durationNanos ^ expiresAtNanos);
    }

    long getExpiresAtNanos() {
        return expiresAtNanos;
    }
}
