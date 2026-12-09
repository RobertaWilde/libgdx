package com.feedback.cooldown;

/** Stable, observable arbitration outcome codes. */
public enum RejectionCode {
    ALLOWED,
    SKILL_COOLDOWN,
    SHARED_GROUP_COOLDOWN,
    GLOBAL_COOLDOWN,
    DUPLICATE_REQUEST,
    CAPACITY_EXCEEDED,
    INVALID_REQUEST;

    public boolean isAllowed() {
        return this == ALLOWED;
    }
}
