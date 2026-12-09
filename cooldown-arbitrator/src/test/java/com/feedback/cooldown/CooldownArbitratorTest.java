package com.feedback.cooldown;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

public final class CooldownArbitratorTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        testSingleSkillBoundaryAndReset();
        testSharedGroupAndGlobalIndependentSlots();
        testRapidSecondPressIsObservable();
        testAdditiveReductionStacking();
        testMultiplicativeReductionStacking();
        testExtremeAndNegativeReductionsAreSanitized();
        testInvalidAndNullRequestsAreRejected();
        testTamperedDeadlineIsRepaired();
        testHardEntryCap();
        testDuplicateRequestId();
        testObserverReceivesRejections();

        if (failures > 0) {
            System.out.println("FAILED: " + failures + " assertion(s)");
            System.exit(1);
        }
        System.out.println("All cooldown arbitrator functional tests passed.");
    }

    private static void testSingleSkillBoundaryAndReset() {
        CooldownArbitrator arbitrator = new CooldownArbitrator();
        ArbitrationResult first = arbitrator.arbitrate(CastRequest.single("p1", "fire", 0L, 1000L));
        check(first.isAllowed(), "single skill first cast should be allowed: " + first);
        check(first.getAppliedCooldownNanos() == 1000L, "applied duration should be 1000");

        ArbitrationResult tooEarly = arbitrator.arbitrate(CastRequest.single("p1", "fire", 500L, 1000L));
        check(!tooEarly.isAllowed(), "cast at 500 should be rejected");
        check(tooEarly.getCode() == RejectionCode.SKILL_COOLDOWN, "code should be SKILL_COOLDOWN: " + tooEarly);
        check(tooEarly.getRemainingNanos() == 500L, "remaining should be 500: " + tooEarly.getRemainingNanos());

        ArbitrationResult boundary = arbitrator.arbitrate(CastRequest.single("p1", "fire", 1000L, 1000L));
        check(boundary.isAllowed(), "cast exactly at deadline should be allowed");

        check(arbitrator.resetSkill("p1", "fire"), "reset existing skill should return true");
        check(arbitrator.getRemainingNanos("p1", CooldownScope.SKILL, "fire", 1500L) == 0L,
                "reset skill should clear remaining");
        ArbitrationResult afterReset = arbitrator.arbitrate(CastRequest.single("p1", "fire", 1500L, 1000L));
        check(afterReset.isAllowed(), "cast after reset should be allowed");
    }

    private static void testSharedGroupAndGlobalIndependentSlots() {
        CooldownArbitrator arbitrator = new CooldownArbitrator();

        CastRequest fireball = coreRequest("p", 0L, "fireball", 1000L, "fire", 5000L, 1000L);
        ArbitrationResult first = arbitrator.arbitrate(fireball);
        check(first.isAllowed(), "fireball should pass all slots: " + first);
        check(first.getAppliedCooldownNanos() == 5000L, "largest applied slot should be group 5000");

        CastRequest fireboltEarly = coreRequest("p", 100L, "firebolt", 2000L, "fire", 5000L, 1000L);
        ArbitrationResult second = arbitrator.arbitrate(fireboltEarly);
        check(!second.isAllowed(), "shared-group skill should be blocked");
        check(second.getCode() == RejectionCode.SHARED_GROUP_COOLDOWN,
                "longest blocker should be shared group: " + second);
        check("p#SHARED_GROUP:fire".equals(second.getBlockingKey()),
                "blocking key should be independent group slot: " + second.getBlockingKey());
        check(second.getRemainingNanos() == 4900L, "group remaining should be 4900: " + second.getRemainingNanos());

        ArbitrationResult atGlobalExpiry = arbitrator.arbitrate(
                coreRequest("p", 1000L, "firebolt", 2000L, "fire", 5000L, 1000L));
        check(!atGlobalExpiry.isAllowed()
                && atGlobalExpiry.getCode() == RejectionCode.SHARED_GROUP_COOLDOWN
                && atGlobalExpiry.getRemainingNanos() == 4000L,
                "group should still dominate after global expires: " + atGlobalExpiry);

        ArbitrationResult fireboltAtGroupExpiry = arbitrator.arbitrate(
                coreRequest("p", 5000L, "firebolt", 2000L, "fire", 5000L, 1000L));
        check(fireboltAtGroupExpiry.isAllowed(), "firebolt should cast when group expires: "
                + fireboltAtGroupExpiry);

        ArbitrationResult fireballLater = arbitrator.arbitrate(
                coreRequest("p", 5100L, "fireball", 1000L, "fire", 5000L, 1000L));
        check(!fireballLater.isAllowed()
                && fireballLater.getCode() == RejectionCode.SHARED_GROUP_COOLDOWN
                && fireballLater.getRemainingNanos() == 4900L,
                "new group deadline must suppress old skill request without overwrite: "
                        + fireballLater);
    }

    private static void testRapidSecondPressIsObservable() {
        CooldownArbitrator arbitrator = new CooldownArbitrator();
        long secondPressNanos = 16_000_000L;
        ArbitrationResult first = arbitrator.arbitrate(
                coreRequest("player", 0L, "slash", 1_000_000_000L, null, 0L, 1_000_000_000L));
        check(first.isAllowed(), "first rapid press should pass");

        ArbitrationResult second = arbitrator.arbitrate(
                coreRequest("player", secondPressNanos, "dash", 800_000_000L, null, 0L,
                        1_000_000_000L));
        check(!second.isAllowed(), "second rapid press must not be silently swallowed as allowed");
        check(second.getCode() == RejectionCode.GLOBAL_COOLDOWN,
                "equal remaining tie should deterministically choose global slot: " + second);
        check(second.getRemainingNanos() == 984_000_000L,
                "second result should expose exact GCD remaining: " + second.getRemainingNanos());
        check(second.getBlockingKey() != null && second.getBlockingKey().contains("GLOBAL"),
                "blocking key should identify common cooldown: " + second.getBlockingKey());
    }

    private static void testAdditiveReductionStacking() {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .reductionStacking(ReductionStacking.ADDITIVE_PERCENT)
                .build();
        CastRequest request = CastRequest.builder("p", 0L)
                .primarySkillId("reduced")
                .skill("reduced", 1000L, CooldownReduction.percent(10.0d),
                        CooldownReduction.percent(20.0d))
                .build();

        ArbitrationResult allowed = arbitrator.arbitrate(request);
        check(allowed.isAllowed(), "stacked additive reductions should allow first cast");
        check(allowed.getAppliedCooldownNanos() == 700L,
                "10% + 20% additive should leave 700ns: " + allowed.getAppliedCooldownNanos());

        ArbitrationResult nearExpiry = arbitrator.arbitrate(
                CastRequest.builder("p", 699L)
                        .skill("reduced", 1000L, CooldownReduction.percent(10.0d),
                                CooldownReduction.percent(20.0d))
                        .build());
        check(!nearExpiry.isAllowed() && nearExpiry.getRemainingNanos() == 1L,
                "reduced cooldown should expire at 700: " + nearExpiry);

        ArbitrationResult expired = arbitrator.arbitrate(
                CastRequest.builder("p", 700L)
                        .skill("reduced", 1000L, CooldownReduction.percent(10.0d),
                                CooldownReduction.percent(20.0d))
                        .build());
        check(expired.isAllowed(), "reduced cooldown boundary should allow recast");
    }

    private static void testMultiplicativeReductionStacking() {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .reductionStacking(ReductionStacking.MULTIPLICATIVE_PERCENT)
                .build();
        ArbitrationResult allowed = arbitrator.arbitrate(
                CastRequest.builder("p", 0L)
                        .skill("reduced", 1000L, CooldownReduction.percent(10.0d),
                                CooldownReduction.percent(20.0d))
                        .build());
        check(allowed.isAllowed() && allowed.getAppliedCooldownNanos() == 720L,
                "multiplicative stacking should yield 720ns: " + allowed);

        ArbitrationResult at719 = arbitrator.arbitrate(
                CastRequest.builder("p", 719L)
                        .skill("reduced", 1000L, CooldownReduction.percent(10.0d),
                                CooldownReduction.percent(20.0d))
                        .build());
        check(!at719.isAllowed() && at719.getRemainingNanos() == 1L,
                "multiplicative cooldown should expire at 720");
    }

    private static void testExtremeAndNegativeReductionsAreSanitized() {
        List<CooldownEvent> events = Collections.synchronizedList(new ArrayList<CooldownEvent>());
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .observer(new CooldownObserver() {
                    @Override
                    public void onCooldownEvent(CooldownEvent event) {
                        events.add(event);
                    }
                })
                .build();

        CooldownReduction[] extreme = new CooldownReduction[] {
                CooldownReduction.percent(1_000_000.0d),
                CooldownReduction.percent(-50.0d),
                CooldownReduction.percent(Double.NaN),
                CooldownReduction.percent(Double.POSITIVE_INFINITY),
                null
        };
        ArbitrationResult extremeResult = arbitrator.arbitrate(
                CastRequest.builder("p", 0L)
                        .claim(CooldownClaim.skill("extreme", 10_000L, extreme))
                        .build());
        check(extremeResult.isAllowed(), "extreme reductions must not crash or block");
        check(extremeResult.getAppliedCooldownNanos() == 0L,
                "over-100% reduction must clamp effective cooldown to zero");
        check(extremeResult.getSanitizedInputs() >= 5,
                "every invalid/extreme modifier should be counted: "
                        + extremeResult.getSanitizedInputs());
        check(arbitrator.getMetrics().getSanitizedInputCount() >= 5,
                "sanitized inputs should be visible in metrics");

        ArbitrationResult negativeBase = arbitrator.arbitrate(
                CastRequest.builder("p", 0L).claim(CooldownClaim.skill("negative", -500L)).build());
        check(negativeBase.isAllowed() && negativeBase.getAppliedCooldownNanos() == 0L,
                "negative base cooldown must normalize to zero");

        ArbitrationResult repeatedZeroCd = arbitrator.arbitrate(
                CastRequest.builder("p", 0L)
                        .claim(CooldownClaim.skill("extreme", 10_000L, extreme))
                        .build());
        check(repeatedZeroCd.isAllowed(), "zero effective cooldown may be repeatedly arbitrated");
        check(!events.isEmpty(), "sanitization should be observable through observer");
    }

    private static void testInvalidAndNullRequestsAreRejected() {
        CooldownArbitrator arbitrator = new CooldownArbitrator();
        ArbitrationResult nullRequest = arbitrator.arbitrate(null);
        check(!nullRequest.isAllowed() && nullRequest.getCode() == RejectionCode.INVALID_REQUEST,
                "null request must return observable invalid result");

        ArbitrationResult blankPlayer = arbitrator.arbitrate(
                CastRequest.builder("", 0L).claim(CooldownClaim.skill("x", 1L)).build());
        check(blankPlayer.getCode() == RejectionCode.INVALID_REQUEST, "blank player must reject");

        ArbitrationResult nullClaim = arbitrator.arbitrate(
                CastRequest.builder("p", 0L).claim(null).build());
        check(nullClaim.getCode() == RejectionCode.INVALID_REQUEST, "null claim must reject");

        ArbitrationResult blankSkill = arbitrator.arbitrate(
                CastRequest.builder("p", 0L).claim(CooldownClaim.skill(" ", 1L)).build());
        check(blankSkill.getCode() == RejectionCode.INVALID_REQUEST, "blank skill id must reject");
        check(arbitrator.getMetrics().getInvalidRequestCount() >= 4,
                "invalid requests should be counted");
    }

    private static void testTamperedDeadlineIsRepaired() throws Exception {
        CooldownArbitrator arbitrator = new CooldownArbitrator();
        ArbitrationResult cast = arbitrator.arbitrate(CastRequest.single("p", "tampered", 0L, 1000L));
        check(cast.isAllowed(), "setup cast should pass");

        corruptDeadline(arbitrator, "p", CooldownScope.SKILL, "tampered", Long.MIN_VALUE);
        ArbitrationResult repaired = arbitrator.arbitrate(
                CastRequest.single("p", "tampered", 500L, 1000L));
        check(repaired.isAllowed(), "tampered inconsistent deadline should be repaired and allow");
        check(repaired.getRepairedEntries() == 1, "repair should be reported in result");
        check(arbitrator.getMetrics().getCorruptedEntryRepairCount() == 1L,
                "corrupt repair metric should increment");

        corruptDeadline(arbitrator, "p", CooldownScope.SKILL, "tampered", Long.MAX_VALUE);
        ArbitrationResult repairedAgain = arbitrator.arbitrate(
                CastRequest.single("p", "tampered", 600L, 1000L));
        check(repairedAgain.isAllowed() && repairedAgain.getRepairedEntries() == 1,
                "absurd tampered deadline must be detected and repaired");
    }

    private static void testHardEntryCap() {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder().maxEntries(4).build();
        for (int i = 0; i < 4; i++) {
            ArbitrationResult result = arbitrator.arbitrateSingleSkill("p", "skill-" + i, 0L, 1000L);
            check(result.isAllowed(), "cap slot " + i + " should be allowed: " + result);
        }
        check(arbitrator.getMetrics().getTrackedEntryCount() == 4L, "tracked entries should hit cap");

        ArbitrationResult overflow = arbitrator.arbitrateSingleSkill("p", "skill-4", 0L, 1000L);
        check(!overflow.isAllowed() && overflow.getCode() == RejectionCode.CAPACITY_EXCEEDED,
                "new key beyond hard cap must be rejected observably");
        check(arbitrator.getMetrics().getTrackedEntryCount() == 4L, "cap rejection must not grow map");
        check(arbitrator.getMetrics().getCapacityRejectionCount() == 1L, "capacity rejection metric");

        int purged = arbitrator.purgeExpired(1000L);
        check(purged == 4, "expired entries should be reclaimable: " + purged);
        check(arbitrator.getMetrics().getTrackedEntryCount() == 0L, "purge should release count");

        ArbitrationResult afterPurge = arbitrator.arbitrateSingleSkill("p", "skill-4", 1000L, 1000L);
        check(afterPurge.isAllowed(), "reclaimed capacity should allow new entry");

        CooldownArbitrator multiCap = CooldownArbitrator.builder().maxEntries(2).build();
        ArbitrationResult atomicOverflow = multiCap.arbitrate(
                coreRequest("p", 0L, "skill", 1000L, "group", 5000L, 1000L));
        check(atomicOverflow.getCode() == RejectionCode.CAPACITY_EXCEEDED,
                "multi-slot request over cap must reject atomically");
        check(multiCap.getMetrics().getTrackedEntryCount() == 0L,
                "failed multi-slot commit must not leave partial entries");
    }

    private static void testDuplicateRequestId() {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .requestTtlNanos(10_000L)
                .build();
        CastRequest request = CastRequest.builder("p", 0L)
                .skill("fire", 1000L)
                .requestId("request-1")
                .dedupeTtlNanos(10_000L)
                .build();

        check(arbitrator.arbitrate(request).isAllowed(), "first request id should pass");
        ArbitrationResult duplicate = arbitrator.arbitrate(request);
        check(!duplicate.isAllowed() && duplicate.getCode() == RejectionCode.DUPLICATE_REQUEST,
                "same requestId must be rejected as duplicate: " + duplicate);
        check(arbitrator.getMetrics().getDuplicateRequestCount() == 1L, "duplicate metric");

        ArbitrationResult retryInsideWindow = arbitrator.arbitrate(
                CastRequest.builder("p", 5000L).skill("fire", 1000L)
                        .requestId("request-1").dedupeTtlNanos(10_000L).build());
        check(retryInsideWindow.getCode() == RejectionCode.DUPLICATE_REQUEST,
                "retry inside dedupe window must remain duplicate");

        ArbitrationResult afterTtl = arbitrator.arbitrate(
                CastRequest.builder("p", 10_000L).skill("fire", 1000L)
                        .requestId("request-1").dedupeTtlNanos(10_000L).build());
        check(afterTtl.isAllowed(), "request id after TTL and cooldown boundary should pass");
    }

    private static void testObserverReceivesRejections() {
        List<CooldownEvent> events = Collections.synchronizedList(new ArrayList<CooldownEvent>());
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .observer(new CooldownObserver() {
                    @Override
                    public void onCooldownEvent(CooldownEvent event) {
                        events.add(event);
                    }
                })
                .build();
        arbitrator.arbitrate(CastRequest.single("p", "fire", 0L, 1000L));
        arbitrator.arbitrate(CastRequest.single("p", "fire", 10L, 1000L));
        arbitrator.arbitrate(null);

        check(events.size() >= 2, "observer should receive rejection and invalid events: "
                + events.size());
        boolean sawCooldown = false;
        boolean sawInvalid = false;
        for (CooldownEvent event : events) {
            sawCooldown |= event.getType() == CooldownEvent.Type.REJECTED;
            sawInvalid |= event.getType() == CooldownEvent.Type.INVALID_REQUEST;
        }
        check(sawCooldown && sawInvalid, "event types should include rejected and invalid");
    }

    private static CastRequest coreRequest(String player, long now, String skill, long skillCd,
                                           String group, long groupCd, long globalCd) {
        CastRequest.Builder builder = CastRequest.builder(player, now).primarySkillId(skill);
        if (skillCd >= 0L) {
            builder.skill(skill, skillCd);
        }
        if (group != null) {
            builder.sharedGroup(group, groupCd);
        }
        if (globalCd > 0L) {
            builder.globalCooldown(globalCd);
        }
        return builder.build();
    }

    private static void corruptDeadline(CooldownArbitrator arbitrator, String player,
                                        CooldownScope scope, String skillId,
                                        long tamperedDeadline) throws Exception {
        Field mapsField = CooldownArbitrator.class.getDeclaredField("stripeMaps");
        mapsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        HashMap<String, CooldownEntry>[] maps =
                (HashMap<String, CooldownEntry>[]) mapsField.get(arbitrator);
        String slotId = scope.name() + ':' + skillId;
        String key = player + '\u0000' + slotId;
        int stripe = Math.floorMod(player.hashCode(), maps.length);
        CooldownEntry entry = maps[stripe].get(key);
        check(entry != null, "tamper setup entry should exist");
        Field deadlineField = CooldownEntry.class.getDeclaredField("expiresAtNanos");
        deadlineField.setAccessible(true);
        deadlineField.setLong(entry, tamperedDeadline);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            failures++;
            System.out.println("FAIL: " + message);
        }
    }
}
