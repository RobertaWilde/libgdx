package com.feedback.cooldown;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class CooldownConcurrencyStressTest {
    private static final int PLAYERS = 100;
    private static final int DUPLICATES_PER_PLAYER = 16;
    private static final int WAVES = 24;
    private static final long SKILL_CD_NANOS = 1_000_000L;
    private static final long GLOBAL_CD_NANOS = 1_000_000L;
    private static final long GROUP_CD_NANOS = 5_000_000L;

    public static void main(String[] args) throws Exception {
        repeatedDuplicateWaves();
        competingSkillsShareOneGroup();
        concurrentRequestIdDeduplication();
        System.out.println("All concurrency stress tests passed: 100 players, no duplicate release.");
    }

    private static void repeatedDuplicateWaves() throws Exception {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .maxEntries(200_000)
                .lockStripes(256)
                .build();
        ExecutorService pool = Executors.newFixedThreadPool(256);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger totalAllowed = new AtomicInteger();
        AtomicReference<Throwable> workerError = new AtomicReference<Throwable>();
        AtomicInteger[] playerTotals = new AtomicInteger[PLAYERS];
        for (int player = 0; player < PLAYERS; player++) {
            playerTotals[player] = new AtomicInteger();
        }

        try {
            long waveStepNanos = GROUP_CD_NANOS + 1L;
            for (int wave = 0; wave < WAVES; wave++) {
                final long nowNanos = wave * waveStepNanos;
                CountDownLatch done = new CountDownLatch(PLAYERS * DUPLICATES_PER_PLAYER);
                AtomicInteger[] waveAllowed = new AtomicInteger[PLAYERS];
                for (int player = 0; player < PLAYERS; player++) {
                    waveAllowed[player] = new AtomicInteger();
                }

                List<Future<?>> futures = new ArrayList<Future<?>>();
                for (int player = 0; player < PLAYERS; player++) {
                    final int playerId = player;
                    for (int duplicate = 0; duplicate < DUPLICATES_PER_PLAYER; duplicate++) {
                        futures.add(pool.submit(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    start.await(10, TimeUnit.SECONDS);
                                    CastRequest request = CastRequest.builder(
                                                    "player-" + playerId, nowNanos)
                                            .primarySkillId("main-skill")
                                            .skill("main-skill", SKILL_CD_NANOS)
                                            .sharedGroup("main-group", GROUP_CD_NANOS)
                                            .globalCooldown(GLOBAL_CD_NANOS)
                                            .build();
                                    ArbitrationResult result = arbitrator.arbitrate(request);
                                    if (result.isAllowed()) {
                                        totalAllowed.incrementAndGet();
                                        waveAllowed[playerId].incrementAndGet();
                                        playerTotals[playerId].incrementAndGet();
                                    }
                                } catch (Throwable throwable) {
                                    workerError.compareAndSet(null, throwable);
                                } finally {
                                    done.countDown();
                                }
                            }
                        }));
                    }
                }
                start.countDown();
                if (!done.await(60, TimeUnit.SECONDS)) {
                    throw new AssertionError("Wave " + wave + " timed out");
                }
                if (workerError.get() != null) {
                    throw new AssertionError("Worker failed in wave " + wave, workerError.get());
                }
                for (int player = 0; player < PLAYERS; player++) {
                    int allowed = waveAllowed[player].get();
                    if (allowed != 1) {
                        throw new AssertionError("Wave " + wave + " player-" + player
                                + " allowed " + allowed + " times, expected exactly 1");
                    }
                }
                for (Future<?> future : futures) {
                    future.get(10, TimeUnit.SECONDS);
                }
            }
        } finally {
            pool.shutdownNow();
            if (!pool.awaitTermination(10, TimeUnit.SECONDS)) {
                throw new AssertionError("Executor did not terminate");
            }
        }

        int expectedCalls = PLAYERS * DUPLICATES_PER_PLAYER * WAVES;
        if (arbitrator.getMetrics().getArbitrationCalls() != expectedCalls) {
            throw new AssertionError("Expected " + expectedCalls + " calls, got "
                    + arbitrator.getMetrics().getArbitrationCalls());
        }
        if (totalAllowed.get() != PLAYERS * WAVES) {
            throw new AssertionError("Expected " + (PLAYERS * WAVES) + " allowed casts, got "
                    + totalAllowed.get());
        }
        for (int player = 0; player < PLAYERS; player++) {
            if (playerTotals[player].get() != WAVES) {
                throw new AssertionError("player-" + player + " allowed "
                        + playerTotals[player].get() + " over all waves");
            }
        }
        if (arbitrator.getMetrics().getTrackedEntryCount() > 200_000L) {
            throw new AssertionError("Entry cap violated: "
                    + arbitrator.getMetrics().getTrackedEntryCount());
        }
        System.out.println("  repeated waves: calls=" + expectedCalls
                + ", allowed=" + totalAllowed.get()
                + ", trackedEntries=" + arbitrator.getMetrics().getTrackedEntryCount()
                + ", rejected=" + arbitrator.getMetrics().getRejectedCount());
    }

    private static void competingSkillsShareOneGroup() throws Exception {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .maxEntries(100_000)
                .lockStripes(256)
                .build();
        int skillsPerPlayer = 8;
        int copiesPerSkill = 4;
        int taskCount = PLAYERS * skillsPerPlayer * copiesPerSkill;
        ExecutorService pool = Executors.newFixedThreadPool(256);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(taskCount);
        AtomicInteger allowed = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<Throwable>();
        AtomicInteger[] byPlayer = new AtomicInteger[PLAYERS];
        for (int player = 0; player < PLAYERS; player++) {
            byPlayer[player] = new AtomicInteger();
        }

        try {
            for (int player = 0; player < PLAYERS; player++) {
                final int playerId = player;
                for (int skill = 0; skill < skillsPerPlayer; skill++) {
                    final String skillId = "skill-" + skill;
                    for (int copy = 0; copy < copiesPerSkill; copy++) {
                        pool.submit(new Runnable() {
                            @Override
                            public void run() {
                                try {
                                    start.await(10, TimeUnit.SECONDS);
                                    CastRequest request = CastRequest.builder(
                                                    "compete-player-" + playerId, 123_456_789L)
                                            .primarySkillId(skillId)
                                            .skill(skillId, 1_000_000L)
                                            .sharedGroup("compete-group", 10_000_000L)
                                            .globalCooldown(1_000_000L)
                                            .build();
                                    if (arbitrator.arbitrate(request).isAllowed()) {
                                        allowed.incrementAndGet();
                                        byPlayer[playerId].incrementAndGet();
                                    }
                                } catch (Throwable throwable) {
                                    error.compareAndSet(null, throwable);
                                } finally {
                                    done.countDown();
                                }
                            }
                        });
                    }
                }
            }
            start.countDown();
            if (!done.await(60, TimeUnit.SECONDS)) {
                throw new AssertionError("Competing-skill stress timed out");
            }
            if (error.get() != null) {
                throw new AssertionError("Competing-skill worker failed", error.get());
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }

        if (allowed.get() != PLAYERS) {
            throw new AssertionError("Exactly one competing cast per player should pass, got "
                    + allowed.get());
        }
        for (int player = 0; player < PLAYERS; player++) {
            if (byPlayer[player].get() != 1) {
                throw new AssertionError("Competing player " + player + " allowed "
                        + byPlayer[player].get());
            }
        }
        System.out.println("  competing skills: tasks=" + taskCount + ", allowed="
                + allowed.get() + ", rejected=" + arbitrator.getMetrics().getRejectedCount());
    }

    private static void concurrentRequestIdDeduplication() throws Exception {
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .maxEntries(100_000)
                .requestTtlNanos(TimeUnit.MINUTES.toNanos(10L))
                .lockStripes(256)
                .build();
        int copiesPerPlayer = 32;
        int taskCount = PLAYERS * copiesPerPlayer;
        ExecutorService pool = Executors.newFixedThreadPool(256);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(taskCount);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger duplicates = new AtomicInteger();
        AtomicReference<Throwable> error = new AtomicReference<Throwable>();

        try {
            for (int player = 0; player < PLAYERS; player++) {
                final int playerId = player;
                for (int copy = 0; copy < copiesPerPlayer; copy++) {
                    pool.submit(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                start.await(10, TimeUnit.SECONDS);
                                CastRequest request = CastRequest.builder(
                                                "dedupe-player-" + playerId, 777L)
                                        .primarySkillId("unique-skill")
                                        .skill("unique-skill", TimeUnit.HOURS.toNanos(1L))
                                        .requestId("same-request-" + playerId)
                                        .dedupeTtlNanos(TimeUnit.MINUTES.toNanos(10L))
                                        .build();
                                ArbitrationResult result = arbitrator.arbitrate(request);
                                if (result.isAllowed()) {
                                    allowed.incrementAndGet();
                                } else if (result.getCode() == RejectionCode.DUPLICATE_REQUEST) {
                                    duplicates.incrementAndGet();
                                }
                            } catch (Throwable throwable) {
                                error.compareAndSet(null, throwable);
                            } finally {
                                done.countDown();
                            }
                        }
                    });
                }
            }
            start.countDown();
            if (!done.await(60, TimeUnit.SECONDS)) {
                throw new AssertionError("Request-id stress timed out");
            }
            if (error.get() != null) {
                throw new AssertionError("Request-id worker failed", error.get());
            }
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }

        if (allowed.get() != PLAYERS) {
            throw new AssertionError("Exactly one request per player should pass, got "
                    + allowed.get());
        }
        if (duplicates.get() != PLAYERS * (copiesPerPlayer - 1)) {
            throw new AssertionError("Expected " + (PLAYERS * (copiesPerPlayer - 1))
                    + " duplicate rejections, got " + duplicates.get());
        }
        System.out.println("  request ids: tasks=" + taskCount + ", allowed=" + allowed.get()
                + ", duplicates=" + duplicates.get());
    }
}
