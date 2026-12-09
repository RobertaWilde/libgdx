package com.feedback.cooldown;

import java.util.Arrays;

/** One atomic cooldown dimension attached to a cast request. */
public final class CooldownClaim {
    private static final CooldownReduction[] NO_REDUCTIONS = new CooldownReduction[0];

    private final CooldownScope scope;
    private final String id;
    private final long baseCooldownNanos;
    private final CooldownReduction[] reductions;

    private CooldownClaim(CooldownScope scope, String id, long baseCooldownNanos,
                          CooldownReduction[] reductions) {
        this.scope = scope;
        this.id = id;
        this.baseCooldownNanos = baseCooldownNanos;
        this.reductions = reductions == null ? NO_REDUCTIONS : reductions.clone();
    }

    public static CooldownClaim skill(String skillId, long baseCooldownNanos) {
        return new CooldownClaim(CooldownScope.SKILL, skillId, baseCooldownNanos, NO_REDUCTIONS);
    }

    public static CooldownClaim skill(String skillId, long baseCooldownNanos,
                                      CooldownReduction... reductions) {
        return new CooldownClaim(CooldownScope.SKILL, skillId, baseCooldownNanos, reductions);
    }

    public static CooldownClaim sharedGroup(String groupId, long baseCooldownNanos) {
        return new CooldownClaim(CooldownScope.SHARED_GROUP, groupId, baseCooldownNanos,
                NO_REDUCTIONS);
    }

    public static CooldownClaim sharedGroup(String groupId, long baseCooldownNanos,
                                            CooldownReduction... reductions) {
        return new CooldownClaim(CooldownScope.SHARED_GROUP, groupId, baseCooldownNanos,
                reductions);
    }

    public static CooldownClaim global(long baseCooldownNanos) {
        return new CooldownClaim(CooldownScope.GLOBAL, CooldownScope.GLOBAL.name(),
                baseCooldownNanos, NO_REDUCTIONS);
    }

    public CooldownScope getScope() {
        return scope;
    }

    public String getId() {
        return id;
    }

    public long getBaseCooldownNanos() {
        return baseCooldownNanos;
    }

    public CooldownReduction[] getReductions() {
        return reductions.clone();
    }

    CooldownReduction[] reductionsArray() {
        return reductions;
    }

    @Override
    public String toString() {
        return scope + ":" + id + "=" + baseCooldownNanos + "ns"
                + (reductions.length == 0 ? "" : ", reductions=" + Arrays.toString(reductions));
    }
}
