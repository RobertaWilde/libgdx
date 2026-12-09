package com.feedback.cooldown;

/** Immutable result of one arbitration call. */
public final class ArbitrationResult {
    private static final ArbitrationResult ALLOWED_SINGLE = new ArbitrationResult(
            true, RejectionCode.ALLOWED, null, null, null, null, null, 0L, 0L, 0, 0,
            "allowed");

    private final boolean allowed;
    private final RejectionCode code;
    private final String playerId;
    private final String skillId;
    private final String blockingKey;
    private final CooldownScope blockingScope;
    private final String blockingId;
    private final long remainingNanos;
    private final long appliedCooldownNanos;
    private final int sanitizedInputs;
    private final int repairedEntries;
    private final String message;

    private ArbitrationResult(boolean allowed, RejectionCode code, String playerId, String skillId,
                              String blockingKey, CooldownScope blockingScope, String blockingId,
                              long remainingNanos, long appliedCooldownNanos, int sanitizedInputs,
                              int repairedEntries, String message) {
        this.allowed = allowed;
        this.code = code;
        this.playerId = playerId;
        this.skillId = skillId;
        this.blockingKey = blockingKey;
        this.blockingScope = blockingScope;
        this.blockingId = blockingId;
        this.remainingNanos = remainingNanos;
        this.appliedCooldownNanos = appliedCooldownNanos;
        this.sanitizedInputs = sanitizedInputs;
        this.repairedEntries = repairedEntries;
        this.message = message;
    }

    static ArbitrationResult allowed(String playerId, String skillId, long appliedCooldownNanos,
                                     int sanitizedInputs, int repairedEntries) {
        if (sanitizedInputs == 0 && repairedEntries == 0 && playerId == null && skillId == null
                && appliedCooldownNanos == 0L) {
            return ALLOWED_SINGLE;
        }
        return new ArbitrationResult(true, RejectionCode.ALLOWED, playerId, skillId, null, null,
                null, appliedCooldownNanos, appliedCooldownNanos, sanitizedInputs, repairedEntries,
                "allowed");
    }

    static ArbitrationResult rejected(RejectionCode code, String playerId, String skillId,
                                     String blockingKey, CooldownScope blockingScope,
                                     String blockingId, long remainingNanos, int sanitizedInputs,
                                     int repairedEntries, String message) {
        return new ArbitrationResult(false, code, playerId, skillId,
                blockingKey, blockingScope, blockingId,
                remainingNanos, 0L, sanitizedInputs, repairedEntries, message);
    }

    static ArbitrationResult invalid(String playerId, String skillId, String message) {
        return new ArbitrationResult(false, RejectionCode.INVALID_REQUEST, playerId, skillId,
                null, null, null, 0L, 0L, 0, 0, message);
    }

    public boolean isAllowed() {
        return allowed;
    }

    public RejectionCode getCode() {
        return code;
    }

    public String getPlayerId() {
        return playerId;
    }

    public String getSkillId() {
        return skillId;
    }

    public String getBlockingKey() {
        return blockingKey;
    }

    public CooldownScope getBlockingScope() {
        return blockingScope;
    }

    public String getBlockingId() {
        return blockingId;
    }

    /** For rejection: blocking remaining time. For allow: largest applied cooldown duration. */
    public long getRemainingNanos() {
        return remainingNanos;
    }

    public long getAppliedCooldownNanos() {
        return appliedCooldownNanos;
    }

    public int getSanitizedInputs() {
        return sanitizedInputs;
    }

    public int getRepairedEntries() {
        return repairedEntries;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "ArbitrationResult{allowed=" + allowed + ", code=" + code + ", blockingKey="
                + blockingKey + ", remainingNanos=" + remainingNanos + ", message='" + message
                + "'}";
    }
}
