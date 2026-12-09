package com.feedback.cooldown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable arbitration input for one cast attempt. */
public final class CastRequest {
    private final String playerId;
    private final String primarySkillId;
    private final long nowNanos;
    private final List<CooldownClaim> claims;
    private final String requestId;
    private final long dedupeTtlNanos;

    private CastRequest(Builder builder) {
        this.playerId = builder.playerId;
        this.primarySkillId = builder.primarySkillId;
        this.nowNanos = builder.nowNanos;
        this.claims = Collections.unmodifiableList(new ArrayList<CooldownClaim>(builder.claims));
        this.requestId = builder.requestId;
        this.dedupeTtlNanos = builder.dedupeTtlNanos;
    }

    public static Builder builder(String playerId, long nowNanos) {
        return new Builder(playerId, nowNanos);
    }

    public static CastRequest single(String playerId, String skillId, long nowNanos,
                                     long cooldownNanos) {
        return builder(playerId, nowNanos)
                .primarySkillId(skillId)
                .claim(CooldownClaim.skill(skillId, cooldownNanos))
                .build();
    }

    public String getPlayerId() {
        return playerId;
    }

    public String getPrimarySkillId() {
        return primarySkillId;
    }

    public long getNowNanos() {
        return nowNanos;
    }

    public List<CooldownClaim> getClaims() {
        return claims;
    }

    public String getRequestId() {
        return requestId;
    }

    public long getDedupeTtlNanos() {
        return dedupeTtlNanos;
    }

    /** Fluent request builder. */
    public static final class Builder {
        private final String playerId;
        private final long nowNanos;
        private String primarySkillId;
        private final List<CooldownClaim> claims = new ArrayList<CooldownClaim>();
        private String requestId;
        private long dedupeTtlNanos = -1L;

        private Builder(String playerId, long nowNanos) {
            this.playerId = playerId;
            this.nowNanos = nowNanos;
        }

        public Builder primarySkillId(String primarySkillId) {
            this.primarySkillId = primarySkillId;
            return this;
        }

        public Builder claim(CooldownClaim claim) {
            claims.add(claim);
            return this;
        }

        public Builder skill(String skillId, long baseCooldownNanos) {
            if (primarySkillId == null) {
                primarySkillId = skillId;
            }
            return claim(CooldownClaim.skill(skillId, baseCooldownNanos));
        }

        public Builder skill(String skillId, long baseCooldownNanos,
                             CooldownReduction... reductions) {
            if (primarySkillId == null) {
                primarySkillId = skillId;
            }
            return claim(CooldownClaim.skill(skillId, baseCooldownNanos, reductions));
        }

        public Builder sharedGroup(String groupId, long baseCooldownNanos) {
            return claim(CooldownClaim.sharedGroup(groupId, baseCooldownNanos));
        }

        public Builder globalCooldown(long baseCooldownNanos) {
            return claim(CooldownClaim.global(baseCooldownNanos));
        }

        public Builder requestId(String requestId) {
            this.requestId = requestId;
            return this;
        }

        public Builder dedupeTtlNanos(long dedupeTtlNanos) {
            this.dedupeTtlNanos = dedupeTtlNanos;
            return this;
        }

        public CastRequest build() {
            return new CastRequest(this);
        }
    }
}
