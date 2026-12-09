package com.feedback.cooldown;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 100-player concurrent overhead benchmark.
 *
 * <p>Compares the arbitrator with a representative globally synchronized HashMap gate. Each player
 * has one stable key and advances the logical clock past the cooldown, so all measured calls take
 * the commit path. Both wall-time amortization and summed worker CPU time are reported; the CPU
 * ratio is the per-arbitration overhead criterion.
 */
public final class CooldownConcurrencyBenchmark {
    private static final int PLAYERS = 100;
    private static final int ITERATIONS_PER_PLAYER = 20_000;
    private static final int WARMUP_ITERATIONS = 2_000;
    private static final int TRIALS = 5;
    private static final long COOLDOWN_NANOS = 1_000_000L;
    private static final long CLOCK_STEP_NANOS = COOLDOWN_NANOS + 1L;

    private static final ThreadMXBean THREAD_BEAN = ManagementFactory.getThreadMXBean();
    private static final boolean CPU_TIME_AVAILABLE;

    static {
        CPU_TIME_AVAILABLE = THREAD_BEAN.isThreadCpuTimeSupported();
        if (CPU_TIME_AVAILABLE && !THREAD_BEAN.isThreadCpuTimeEnabled()) {
            THREAD_BEAN.setThreadCpuTimeEnabled(true);
        }
    }

    public static void main(String[] args) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(PLAYERS);
        LegacyGlobalSyncGate legacy = new LegacyGlobalSyncGate();
        CooldownArbitrator arbitrator = CooldownArbitrator.builder()
                .maxEntries(100_000)
                .lockStripes(256)
                .build();

        try {
            runTrial(pool, legacy::tryCast, WARMUP_ITERATIONS, "warmup-legacy", "warmup-legacy-");
            runTrial(pool, (player, skill, now, cd) ->
                    arbitrator.arbitrateSingleSkill(player, skill, now, cd).isAllowed(),
                    WARMUP_ITERATIONS, "warmup-arbitrator", "warmup-arb-");

            List<TrialResult> legacyResults = new ArrayList<TrialResult>();
            List<TrialResult> arbitratorResults = new ArrayList<TrialResult>();
            for (int trial = 0; trial < TRIALS; trial++) {
                TrialResult legacyResult;
                TrialResult arbitratorResult;
                if ((trial & 1) == 0) {
                    legacyResult = runTrial(pool, legacy::tryCast, ITERATIONS_PER_PLAYER,
                            "legacy-" + trial, "trial" + trial + "-legacy-");
                    arbitratorResult = runTrial(pool,
                            (player, skill, now, cd) -> arbitrator.arbitrateSingleSkill(
                                    player, skill, now, cd).isAllowed(),
                            ITERATIONS_PER_PLAYER, "arbitrator-" + trial,
                            "trial" + trial + "-arb-");
                } else {
                    arbitratorResult = runTrial(pool,
                            (player, skill, now, cd) -> arbitrator.arbitrateSingleSkill(
                                    player, skill, now, cd).isAllowed(),
                            ITERATIONS_PER_PLAYER, "arbitrator-" + trial,
                            "trial" + trial + "-arb-");
                    legacyResult = runTrial(pool, legacy::tryCast, ITERATIONS_PER_PLAYER,
                            "legacy-" + trial, "trial" + trial + "-legacy-");
                }
                legacyResults.add(legacyResult);
                arbitratorResults.add(arbitratorResult);
                System.out.printf(
                        "trial %d: legacy wall=%.2f cpu=%.2f | arb wall=%.2f cpu=%.2f | cpuRatio=%.4f%n",
                        trial, legacyResult.wallNanosPerCall, legacyResult.cpuNanosPerCall,
                        arbitratorResult.wallNanosPerCall, arbitratorResult.cpuNanosPerCall,
                        arbitratorResult.cpuNanosPerCall / legacyResult.cpuNanosPerCall);
            }

            double legacyCpuMedian = medianCpu(legacyResults);
            double arbitratorCpuMedian = medianCpu(arbitratorResults);
            double cpuRatio = arbitratorCpuMedian / legacyCpuMedian;
            double legacyWallMedian = medianWall(legacyResults);
            double arbitratorWallMedian = medianWall(arbitratorResults);
            System.out.printf(
                    "median: legacy cpu=%.2f ns/call wall=%.2f | arbitrator cpu=%.2f ns/call wall=%.2f | cpuRatio=%.4f (limit 1.0500)%n",
                    legacyCpuMedian, legacyWallMedian, arbitratorCpuMedian,
                    arbitratorWallMedian, cpuRatio);
            System.out.println("arbitrator calls=" + arbitrator.getMetrics().getArbitrationCalls()
                    + ", allowed=" + arbitrator.getMetrics().getAllowedCount()
                    + ", tracked=" + arbitrator.getMetrics().getTrackedEntryCount()
                    + ", cpuTimeAvailable=" + CPU_TIME_AVAILABLE);

            if (!CPU_TIME_AVAILABLE) {
                System.err.println("Thread CPU time is unavailable; cannot enforce CPU ratio");
                System.exit(2);
            }
            if (cpuRatio > 1.05d) {
                System.err.printf("CPU overhead ratio %.4f exceeds 1.05%n", cpuRatio);
                System.exit(1);
            }
            System.out.println("Concurrent per-arbitration overhead requirement satisfied.");
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private static TrialResult runTrial(ExecutorService pool, final CastCall castCall,
                                        int iterationsPerPlayer, String label,
                                        final String playerPrefix) throws Exception {
        final int totalCalls = PLAYERS * iterationsPerPlayer;
        final AtomicLong cpuNanos = new AtomicLong();
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(PLAYERS);
        List<Future<Integer>> futures = new ArrayList<Future<Integer>>();
        for (int player = 0; player < PLAYERS; player++) {
            final int playerId = player;
            futures.add(pool.submit(new java.util.concurrent.Callable<Integer>() {
                @Override
                public Integer call() throws Exception {
                    start.await(10, TimeUnit.SECONDS);
                    String playerIdText = playerPrefix + playerId;
                    long clock = 0L;
                    int allowed = 0;
                    long cpuStart = CPU_TIME_AVAILABLE ? THREAD_BEAN.getCurrentThreadCpuTime() : 0L;
                    for (int i = 0; i < iterationsPerPlayer; i++) {
                        clock += CLOCK_STEP_NANOS;
                        if (castCall.cast(playerIdText, "bench-skill", clock, COOLDOWN_NANOS)) {
                            allowed++;
                        }
                    }
                    if (CPU_TIME_AVAILABLE) {
                        cpuNanos.addAndGet(THREAD_BEAN.getCurrentThreadCpuTime() - cpuStart);
                    }
                    done.countDown();
                    return allowed;
                }
            }));
        }
        long begin = System.nanoTime();
        start.countDown();
        if (!done.await(120, TimeUnit.SECONDS)) {
            throw new AssertionError(label + " timed out");
        }
        long elapsed = System.nanoTime() - begin;
        int allowedTotal = 0;
        for (Future<Integer> future : futures) {
            allowedTotal += future.get(30, TimeUnit.SECONDS);
        }
        if (allowedTotal != totalCalls) {
            throw new AssertionError(label + " allowed " + allowedTotal + " of " + totalCalls);
        }
        return new TrialResult(elapsed / (double) totalCalls,
                cpuNanos.get() / (double) totalCalls);
    }

    private static double medianCpu(List<TrialResult> results) {
        List<Double> values = new ArrayList<Double>();
        for (TrialResult result : results) {
            values.add(result.cpuNanosPerCall);
        }
        return median(values);
    }

    private static double medianWall(List<TrialResult> results) {
        List<Double> values = new ArrayList<Double>();
        for (TrialResult result : results) {
            values.add(result.wallNanosPerCall);
        }
        return median(values);
    }

    private static double median(List<Double> values) {
        Collections.sort(values);
        int middle = values.size() / 2;
        if ((values.size() & 1) == 1) {
            return values.get(middle);
        }
        return (values.get(middle - 1) + values.get(middle)) / 2.0d;
    }

    private interface CastCall {
        boolean cast(String playerId, String skillId, long nowNanos, long cooldownNanos);
    }

    private static final class TrialResult {
        private final double wallNanosPerCall;
        private final double cpuNanosPerCall;

        private TrialResult(double wallNanosPerCall, double cpuNanosPerCall) {
            this.wallNanosPerCall = wallNanosPerCall;
            this.cpuNanosPerCall = cpuNanosPerCall;
        }
    }

    static final class LegacyGlobalSyncGate {
        private final java.util.Map<String, Long> deadlines =
                new java.util.HashMap<String, Long>();

        synchronized boolean tryCast(String playerId, String skillId, long nowNanos,
                                     long cooldownNanos) {
            String key = playerId + '\0' + skillId;
            Long deadline = deadlines.get(key);
            if (deadline != null && nowNanos < deadline.longValue()) {
                return false;
            }
            deadlines.put(key, Long.valueOf(nowNanos + cooldownNanos));
            return true;
        }
    }
}
