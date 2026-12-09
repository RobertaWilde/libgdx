package com.feedback.cooldown;

/** Immutable observable event emitted after an arbitration decision. */
public final class CooldownEvent {
    public enum Type {
        REJECTED,
        INVALID_REQUEST,
        CAPACITY_EXCEEDED,
        DUPLICATE_REQUEST,
        INPUT_SANITIZED,
        STATE_REPAIRED
    }

    private final Type type;
    private final long nowNanos;
    private final String playerId;
    private final String skillId;
    private final String cooldownKey;
    private final RejectionCode code;
    private final long remainingNanos;
    private final String message;

    public CooldownEvent(Type type, long nowNanos, String playerId, String skillId,
                         String cooldownKey, RejectionCode code, long remainingNanos,
                         String message) {
        this.type = type;
        this.nowNanos = nowNanos;
        this.playerId = playerId;
        this.skillId = skillId;
        this.cooldownKey = cooldownKey;
        this.code = code;
        this.remainingNanos = remainingNanos;
        this.message = message;
    }

    public Type getType() {
        return type;
    }

    public long getNowNanos() {
        return nowNanos;
    }

    public String getPlayerId() {
        return playerId;
    }

    public String getSkillId() {
        return skillId;
    }

    public String getCooldownKey() {
        return cooldownKey;
    }

    public RejectionCode getCode() {
        return code;
    }

    public long getRemainingNanos() {
        return remainingNanos;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "CooldownEvent{type=" + type + ", player=" + playerId + ", skill=" + skillId
                + ", key=" + cooldownKey + ", code=" + code + ", remaining=" + remainingNanos
                + ", message='" + message + "'}";
    }
}
