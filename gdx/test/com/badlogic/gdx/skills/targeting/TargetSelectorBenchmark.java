
package com.badlogic.gdx.skills.targeting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Standalone micro-benchmark comparing {@link TargetSelector} with a conventional direct implementation using sqrt/atan2 and
 * per-call result lists.
 *
 * <p>
 * Run after compiling the targeting package and this class:
 * 
 * <pre>
 * javac -d /tmp/target-selector-bench \
 *   gdx/src/com/badlogic/gdx/skills/targeting/*.java \
 *   gdx/test/com/badlogic/gdx/skills/targeting/TargetSelectorBenchmark.java
 * java -cp /tmp/target-selector-bench com.badlogic.gdx.skills.targeting.TargetSelectorBenchmark
 * </pre>
 */
public final class TargetSelectorBenchmark {
	private static final int CANDIDATE_COUNT = 100_000;
	private static final int LIGHT_WARMUP_CALLS = 2_000;
	private static final int LIGHT_MEASURED_CALLS = 2_000;
	private static final int CHAIN_WARMUP_CALLS = 100;
	private static final int CHAIN_MEASURED_CALLS = 300;
	private static final int ROUNDS = 3;
	private static final double QUERY_RANGE = 1_000.0;
	private static final long CHAIN_SEED_ID = 0L;

	private TargetSelectorBenchmark () {
	}

	public static void main (String[] args) {
		List<BenchTarget> candidates = generateCandidates(CANDIDATE_COUNT);
		TargetView<BenchTarget> view = new TargetView<BenchTarget>() {
			@Override
			public long id (BenchTarget target) {
				return target.id;
			}

			@Override
			public float x (BenchTarget target) {
				return target.x;
			}

			@Override
			public float y (BenchTarget target) {
				return target.y;
			}

			@Override
			public boolean alive (BenchTarget target) {
				return target.alive;
			}
		};
		TargetSelector selector = new TargetSelector(
			new SelectionLimits(SelectionLimits.ABSOLUTE_MAX_CANDIDATES, 100_000, 32, 1_024));

		System.out.printf("candidates=%d rounds=%d; light modes use %d warmup/%d measured calls; chain uses %d/%d%n",
			CANDIDATE_COUNT, ROUNDS, LIGHT_WARMUP_CALLS, LIGHT_MEASURED_CALLS, CHAIN_WARMUP_CALLS, CHAIN_MEASURED_CALLS);
		benchmarkSingle(candidates, view, selector);
		benchmarkArea(candidates, view, selector);
		benchmarkSector(candidates, view, selector);
		benchmarkChain(candidates, view, selector);
	}

	private static void benchmarkSingle (List<BenchTarget> candidates, TargetView<BenchTarget> view, TargetSelector selector) {
		SelectionQuery query = SelectionQuery.single(0, 0, QUERY_RANGE);
		Runnable newCall = new Runnable() {
			@Override
			public void run () {
				checksum(selector.select(query, candidates, view));
			}
		};
		Runnable legacyCall = new Runnable() {
			@Override
			public void run () {
				checksumTargets(LegacyTargetFilter.single(candidates, 0, 0, QUERY_RANGE));
			}
		};
		report("SINGLE", newCall, legacyCall, LIGHT_WARMUP_CALLS, LIGHT_MEASURED_CALLS);
	}

	private static void benchmarkArea (List<BenchTarget> candidates, TargetView<BenchTarget> view, TargetSelector selector) {
		SelectionQuery query = SelectionQuery.area(0, 0, QUERY_RANGE, 100_000);
		Runnable newCall = new Runnable() {
			@Override
			public void run () {
				checksum(selector.select(query, candidates, view));
			}
		};
		Runnable legacyCall = new Runnable() {
			@Override
			public void run () {
				checksumTargets(LegacyTargetFilter.area(candidates, 0, 0, QUERY_RANGE));
			}
		};
		report("AREA", newCall, legacyCall, LIGHT_WARMUP_CALLS, LIGHT_MEASURED_CALLS);
	}

	private static void benchmarkSector (List<BenchTarget> candidates, TargetView<BenchTarget> view, TargetSelector selector) {
		SelectionQuery query = SelectionQuery.sector(0, 0, 1, 0, QUERY_RANGE, 90, 100_000);
		Runnable newCall = new Runnable() {
			@Override
			public void run () {
				checksum(selector.select(query, candidates, view));
			}
		};
		Runnable legacyCall = new Runnable() {
			@Override
			public void run () {
				checksumTargets(LegacyTargetFilter.sector(candidates, 0, 0, 1, 0, QUERY_RANGE, 90));
			}
		};
		report("SECTOR", newCall, legacyCall, LIGHT_WARMUP_CALLS, LIGHT_MEASURED_CALLS);
	}

	private static void benchmarkChain (List<BenchTarget> candidates, TargetView<BenchTarget> view, TargetSelector selector) {
		SelectionQuery query = SelectionQuery.chain(CHAIN_SEED_ID, QUERY_RANGE, 8);
		Runnable newCall = new Runnable() {
			@Override
			public void run () {
				checksum(selector.select(query, candidates, view));
			}
		};
		Runnable legacyCall = new Runnable() {
			@Override
			public void run () {
				checksumTargets(LegacyTargetFilter.chain(candidates, CHAIN_SEED_ID, QUERY_RANGE, 8));
			}
		};
		report("CHAIN", newCall, legacyCall, CHAIN_WARMUP_CALLS, CHAIN_MEASURED_CALLS);
	}

	private static void report (String name, Runnable newCall, Runnable legacyCall, int warmupCalls, int measuredCalls) {
		for (int warmup = 0; warmup < warmupCalls; warmup++) {
			newCall.run();
			legacyCall.run();
		}

		double[] newAverages = new double[ROUNDS];
		double[] legacyAverages = new double[ROUNDS];
		for (int round = 0; round < ROUNDS; round++) {
			newAverages[round] = averageNanos(newCall, measuredCalls);
			legacyAverages[round] = averageNanos(legacyCall, measuredCalls);
		}
		double newMedian = median(newAverages);
		double legacyMedian = median(legacyAverages);
		double ratio = newMedian / legacyMedian;
		System.out.printf("%-7s new=%9.3f ms/call legacy=%9.3f ms/call ratio=%.4f limit=1.1000 %s%n", name, newMedian / 1_000_000.0,
			legacyMedian / 1_000_000.0, ratio, ratio <= 1.1 ? "PASS" : "FAIL");
	}

	private static double averageNanos (Runnable call, int measuredCalls) {
		long start = System.nanoTime();
		for (int iteration = 0; iteration < measuredCalls; iteration++) {
			call.run();
		}
		long elapsed = System.nanoTime() - start;
		return elapsed / (double)measuredCalls;
	}

	private static double median (double[] values) {
		double[] sorted = values.clone();
		java.util.Arrays.sort(sorted);
		int middle = sorted.length / 2;
		if (sorted.length % 2 == 0) {
			return (sorted[middle - 1] + sorted[middle]) / 2.0;
		}
		return sorted[middle];
	}

	private static List<BenchTarget> generateCandidates (int count) {
		List<BenchTarget> candidates = new ArrayList<BenchTarget>(count);
		candidates.add(new BenchTarget(CHAIN_SEED_ID, 0.0f, 0.0f, true));
		Random random = new Random(76659L);
		for (long id = 1; id < count; id++) {
			float x = (float)(random.nextDouble() * 20_000.0 - 10_000.0);
			float y = (float)(random.nextDouble() * 20_000.0 - 10_000.0);
			candidates.add(new BenchTarget(id, x, y, true));
		}
		return candidates;
	}

	private static void checksum (SelectionResult<BenchTarget> result) {
		long checksum = result.targets().size();
		for (BenchTarget target : result.targets()) {
			checksum += target.id;
		}
		if (checksum == Long.MIN_VALUE) {
			throw new AssertionError("benchmark dead-code elimination guard");
		}
	}

	private static void checksumTargets (List<BenchTarget> targets) {
		long checksum = targets.size();
		for (BenchTarget target : targets) {
			checksum += target.id;
		}
		if (checksum == Long.MIN_VALUE) {
			throw new AssertionError("benchmark dead-code elimination guard");
		}
	}

	private static final class BenchTarget {
		private final long id;
		private final float x;
		private final float y;
		private final boolean alive;

		private BenchTarget (long id, float x, float y, boolean alive) {
			this.id = id;
			this.x = x;
			this.y = y;
			this.alive = alive;
		}
	}

	/** Conventional direct implementation used as the pre-change performance baseline. */
	private static final class LegacyTargetFilter {
		private static List<BenchTarget> single (List<BenchTarget> candidates, double originX, double originY, double range) {
			BenchTarget best = null;
			double bestDistance = Double.POSITIVE_INFINITY;
			for (BenchTarget target : candidates) {
				if (!target.alive || !Float.isFinite(target.x) || !Float.isFinite(target.y)) {
					continue;
				}
				double dx = target.x - originX;
				double dy = target.y - originY;
				double distance = Math.sqrt(dx * dx + dy * dy);
				if (distance <= range && distance < bestDistance) {
					best = target;
					bestDistance = distance;
				}
			}
			List<BenchTarget> result = new ArrayList<BenchTarget>(1);
			if (best != null) {
				result.add(best);
			}
			return result;
		}

		private static List<BenchTarget> area (List<BenchTarget> candidates, double originX, double originY, double range) {
			List<BenchTarget> result = new ArrayList<BenchTarget>();
			for (BenchTarget target : candidates) {
				if (!target.alive || !Float.isFinite(target.x) || !Float.isFinite(target.y)) {
					continue;
				}
				double dx = target.x - originX;
				double dy = target.y - originY;
				if (Math.hypot(dx, dy) <= range) {
					result.add(target);
				}
			}
			return result;
		}

		private static List<BenchTarget> sector (List<BenchTarget> candidates, double originX, double originY, double directionX,
			double directionY, double range, double angleDegrees) {
			double directionLength = Math.hypot(directionX, directionY);
			double ux = directionX / directionLength;
			double uy = directionY / directionLength;
			double halfAngle = Math.toRadians(angleDegrees / 2.0);
			List<BenchTarget> result = new ArrayList<BenchTarget>();
			for (BenchTarget target : candidates) {
				if (!target.alive || !Float.isFinite(target.x) || !Float.isFinite(target.y)) {
					continue;
				}
				double dx = target.x - originX;
				double dy = target.y - originY;
				if (Math.hypot(dx, dy) > range) {
					continue;
				}
				double cross = ux * dy - uy * dx;
				double dot = ux * dx + uy * dy;
				double angle = Math.abs(Math.atan2(cross, dot));
				if (angle <= halfAngle) {
					result.add(target);
				}
			}
			return result;
		}

		private static List<BenchTarget> chain (List<BenchTarget> candidates, long seedId, double hopRange, int maxHops) {
			BenchTarget current = null;
			for (BenchTarget target : candidates) {
				if (target.alive && target.id == seedId) {
					current = target;
					break;
				}
			}
			List<BenchTarget> path = new ArrayList<BenchTarget>();
			if (current == null) {
				return path;
			}
			Set<Long> visited = new HashSet<Long>();
			visited.add(current.id);
			path.add(current);
			for (int hop = 0; hop < maxHops; hop++) {
				BenchTarget next = null;
				double bestDistance = Double.POSITIVE_INFINITY;
				for (BenchTarget target : candidates) {
					if (!target.alive || visited.contains(target.id)) {
						continue;
					}
					double dx = target.x - current.x;
					double dy = target.y - current.y;
					double distance = Math.sqrt(dx * dx + dy * dy);
					if (distance <= hopRange && distance < bestDistance) {
						next = target;
						bestDistance = distance;
					}
				}
				if (next == null) {
					break;
				}
				path.add(next);
				visited.add(next.id);
				current = next;
			}
			return path;
		}
	}
}
