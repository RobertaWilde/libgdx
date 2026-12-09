package com.feedback.cooldown;

/** Distinct cooldown dimensions that must never overwrite each other. */
public enum CooldownScope {
    SKILL,
    SHARED_GROUP,
    GLOBAL
}
