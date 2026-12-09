
package com.badlogic.gdx.skills.targeting;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

public class TargetSelectorTest {
	private static final TargetView<FakeTarget> VIEW = new TargetView<FakeTarget>() {
		@Override
		public long id (FakeTarget target) {
			return target.id;
		}

		@Override
		public float x (FakeTarget target) {
			return (float)target.x;
		}

		@Override
		public float y (FakeTarget target) {
			return (float)target.y;
		}

		@Override
		public boolean alive (FakeTarget target) {
			return target.alive;
		}
	};

	@Test
	public void singleSelectsNearestWithInclusiveBoundaryAndStableTie () {
		TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		FakeTarget near = target(10, 1.0, 0.0);
		FakeTarget edge = target(20, 5.0, 0.0);
		FakeTarget far = target(30, 10.0, 0.0);

		SelectionResult<FakeTarget> regression = selector.select(SelectionQuery.single(0, 0, 5), targets(far, edge, near), VIEW);
		assertTrue(regression.isAccepted());
		assertEquals(Collections.singletonList(10L), ids(regression));

		SelectionResult<FakeTarget> boundary = selector.select(SelectionQuery.single(0, 0, 5), targets(edge), VIEW);
		assertEquals(Collections.singletonList(20L), ids(boundary));

		FakeTarget outside = target(21, 5.0002, 0.0);
		SelectionResult<FakeTarget> outsideResult = selector.select(SelectionQuery.single(0, 0, 5), targets(outside), VIEW);
		assertTrue(outsideResult.isAccepted());
		assertTrue(outsideResult.targets().isEmpty());

		FakeTarget tieLowerId = target(1, 4.0, 3.0);
		FakeTarget tieHigherId = target(2, 3.0, 4.0);
		SelectionResult<FakeTarget> tie = selector.select(SelectionQuery.single(0, 0, 5), targets(tieHigherId, tieLowerId), VIEW);
		assertEquals(Collections.singletonList(1L), ids(tie));
	}

	@Test
	public void areaIncludesCircleBoundaryAndExcludesOutside () {
		TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		FakeTarget inside = target(1, 1.0, 0.0);
		FakeTarget eastEdge = target(2, 5.0, 0.0);
		FakeTarget northEdge = target(3, 0.0, 5.0);
		FakeTarget diagonalEdge = target(4, -3.0, -4.0);
		FakeTarget eastOutside = target(5, 5.0002, 0.0);
		FakeTarget northOutside = target(6, 0.0, 5.0002);

		SelectionResult<FakeTarget> result = selector.select(SelectionQuery.area(0, 0, 5, 100),
			targets(inside, eastEdge, northEdge, diagonalEdge, eastOutside, northOutside), VIEW);

		assertTrue(result.isAccepted());
		assertEquals(SelectionResult.Status.COMPLETE, result.status());
		assertEquals(new HashSet<Long>(Arrays.asList(1L, 2L, 3L, 4L)), new HashSet<Long>(ids(result)));
		assertEquals(4, result.matchingTargets());
		assertEquals(2, result.outsideFilterTargets());
	}

	@Test
	public void sectorUsesInclusiveAngleBoundaries () {
		TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		FakeTarget forward = target(1, 10.0, 0.0);
		FakeTarget upperBoundary = target(2, 1.0, 1.0);
		FakeTarget lowerBoundary = target(3, 1.0, -1.0);
		FakeTarget angleOutside = target(4, 1.0, 2.0);
		FakeTarget behind = target(5, -1.0, 0.0);

		SelectionResult<FakeTarget> result = selector.select(SelectionQuery.sector(0, 0, 1, 0, 10, 90, 100),
			targets(forward, upperBoundary, lowerBoundary, angleOutside, behind), VIEW);

		assertTrue(result.isAccepted());
		assertEquals(new HashSet<Long>(Arrays.asList(1L, 2L, 3L)), new HashSet<Long>(ids(result)));
		assertEquals(3, result.matchingTargets());
		assertEquals(2, result.outsideFilterTargets());

		FakeTarget perpendicularUp = target(10, 0.0, 10.0);
		FakeTarget perpendicularDown = target(11, 0.0, -10.0);
		FakeTarget justBehindHalfPlane = target(12, -0.1, 10.0);
		FakeTarget behindAxis = target(13, -10.0, 0.0);
		SelectionResult<FakeTarget> halfPlane = selector.select(SelectionQuery.sector(0, 0, 1, 0, 10, 180, 100),
			targets(perpendicularUp, perpendicularDown, justBehindHalfPlane, behindAxis), VIEW);
		assertEquals(new HashSet<Long>(Arrays.asList(10L, 11L)), new HashSet<Long>(ids(halfPlane)));

		SelectionResult<FakeTarget> fullCircle = selector.select(SelectionQuery.sector(0, 0, 1, 0, 10, 360, 100),
			targets(behindAxis), VIEW);
		assertEquals(Collections.singletonList(13L), ids(fullCircle));
	}

	@Test
	public void chainWalksExactBoundariesAndNeverRepeatsTarget () {
		TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		FakeTarget seed = target(1, 0.0, 0.0);
		FakeTarget first = target(2, 5.0, 0.0);
		FakeTarget second = target(3, 10.0, 0.0);
		FakeTarget third = target(4, 15.0, 0.0);
		FakeTarget beyond = target(5, 20.0002, 0.0);
		List<FakeTarget> candidates = new ArrayList<FakeTarget>(Arrays.asList(seed, first, second, third, beyond, seed, second));

		SelectionResult<FakeTarget> threeHops = selector.select(SelectionQuery.chain(1, 5, 3), candidates, VIEW);
		assertTrue(threeHops.isAccepted());
		assertEquals(Arrays.asList(1L, 2L, 3L, 4L), ids(threeHops));
		assertUniqueIds(threeHops);
		assertEquals(3, threeHops.chainHops());

		SelectionResult<FakeTarget> twoHops = selector.select(SelectionQuery.chain(1, 5, 2), candidates, VIEW);
		assertEquals(Arrays.asList(1L, 2L, 3L), ids(twoHops));
		assertUniqueIds(twoHops);

		FakeTarget brokenNext = target(6, 10.0002, 0.0);
		SelectionResult<FakeTarget> brokenChain = selector.select(SelectionQuery.chain(2, 5, 2), targets(first, brokenNext), VIEW);
		assertEquals(Arrays.asList(2L), ids(brokenChain));
	}

	@Test
	public void chainChoosesNearestHopAndSupportsOriginAnchor () {
		TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		FakeTarget seed = target(1, 0.0, 0.0);
		FakeTarget nearHop = target(2, 4.0, 0.0);
		FakeTarget boundaryHop = target(3, 5.0, 0.0);

		SelectionResult<FakeTarget> nearestHop = selector.select(SelectionQuery.chain(1, 5, 1), targets(seed, boundaryHop, nearHop),
			VIEW);
		assertEquals(Arrays.asList(1L, 2L), ids(nearestHop));

		SelectionResult<FakeTarget> fromOrigin = selector.select(SelectionQuery.chainFromOrigin(0, 0, 5, 1), targets(boundaryHop),
			VIEW);
		assertEquals(Collections.singletonList(3L), ids(fromOrigin));
	}

	@Test
	public void invalidDestroyedAndOutOfBoundsCandidatesAreObservable () {
		TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		List<FakeTarget> candidates = new ArrayList<FakeTarget>();
		candidates.add(null);
		candidates.add(target(1, Double.NaN, 0.0));
		candidates.add(target(2, 0.0, Double.POSITIVE_INFINITY));
		FakeTarget dead = target(3, 1.0, 1.0);
		dead.alive = false;
		candidates.add(dead);
		candidates.add(target(4, 11.0, 0.0));
		FakeTarget good = target(5, 1.0, 0.0);
		candidates.add(good);
		candidates.add(target(6, 1.0, 1.0));

		TargetView<FakeTarget> throwingView = new TargetView<FakeTarget>() {
			@Override
			public long id (FakeTarget target) {
				if (target.id == 6) {
					throw new IllegalStateException("destroyed proxy");
				}
				return VIEW.id(target);
			}

			@Override
			public float x (FakeTarget target) {
				return VIEW.x(target);
			}

			@Override
			public float y (FakeTarget target) {
				return VIEW.y(target);
			}

			@Override
			public boolean alive (FakeTarget target) {
				return VIEW.alive(target);
			}
		};

		SelectionQuery query = SelectionQuery.builder(TargetShape.AREA).origin(0, 0).range(100)
			.worldBounds(WorldBounds.of(-10, -10, 10, 10)).build();
		SelectionResult<FakeTarget> result = selector.select(query, candidates, throwingView);

		assertTrue(result.isAccepted());
		assertEquals(Collections.singletonList(5L), ids(result));
		assertEquals(1, result.rejectionCount(RejectionReason.NULL_TARGET));
		assertEquals(2, result.rejectionCount(RejectionReason.INVALID_POSITION));
		assertEquals(1, result.rejectionCount(RejectionReason.DEAD_TARGET));
		assertEquals(1, result.rejectionCount(RejectionReason.OUT_OF_BOUNDS));
		assertEquals(1, result.rejectionCount(RejectionReason.UNREADABLE_TARGET));
		assertTrue(result.rejectionSamples().size() >= 6);
	}

	@Test
	public void invalidRequestsAndNullDependenciesReturnRejectedResults () {
		TargetSelector selector = new TargetSelector();
		List<FakeTarget> candidates = targets(target(1, 0, 0));
		SelectionQuery query = SelectionQuery.area(0, 0, 10);

		assertEquals(SelectionResult.Status.REJECTED, selector.select(null, candidates, VIEW).status());
		assertEquals(SelectionResult.Status.REJECTED, selector.select(query, null, VIEW).status());
		assertEquals(SelectionResult.Status.REJECTED, selector.select(query, candidates, null).status());

		try {
			SelectionQuery.builder(TargetShape.SECTOR).direction(0, 0).range(10).sectorAngle(90).build();
			assertFalse("zero direction must be rejected by builder", true);
		} catch (IllegalArgumentException expected) {
			// Expected fail-fast configuration validation.
		}
	}

	@Test
	public void rejectionDiagnosticSamplesAreBounded () {
		TargetSelector selector = new TargetSelector(new SelectionLimits(1_000, 10, 2, 1));
		List<FakeTarget> invalid = targets(target(1, Double.NaN, 0), target(2, Double.NaN, 0), target(3, Double.NaN, 0));
		SelectionResult<FakeTarget> result = selector.select(SelectionQuery.area(0, 0, 10), invalid, VIEW);
		assertEquals(3, result.rejectionCount(RejectionReason.INVALID_POSITION));
		assertEquals(1, result.rejectionSamples().size());
	}

	@Test(timeout = 60_000)
	public void veryLargeCrowdIsBoundedAndOversizedSourceIsRejectedObservably () {
		int candidateCount = 100_000;
		List<FakeTarget> crowd = new ArrayList<FakeTarget>(candidateCount);
		Random random = new Random(76659L);
		for (int index = 0; index < candidateCount; index++) {
			crowd.add(new FakeTarget(index, random.nextDouble() * 2_000.0 - 1_000.0, random.nextDouble() * 2_000.0 - 1_000.0));
		}

		TargetSelector boundedSelector = new TargetSelector(new SelectionLimits(1_000_000, 1_000, 64, 64));
		SelectionResult<FakeTarget> bounded = boundedSelector.select(SelectionQuery.area(0, 0, 2_000, 1_000), crowd, VIEW);
		assertTrue(bounded.isAccepted());
		assertEquals(SelectionResult.Status.TRUNCATED, bounded.status());
		assertEquals(1_000, bounded.targets().size());
		assertEquals(candidateCount, bounded.matchingTargets());
		assertUniqueIds(bounded);
		assertNearestOrder(bounded);

		TargetSelector tinySourceSelector = new TargetSelector(new SelectionLimits(1_000, 100, 4, 16));
		SelectionResult<FakeTarget> rejectedList = tinySourceSelector.select(SelectionQuery.area(0, 0, 10_000), crowd, VIEW);
		assertEquals(SelectionResult.Status.REJECTED, rejectedList.status());
		assertEquals(RejectionReason.CANDIDATE_LIMIT_EXCEEDED.code(), rejectedList.code());
		assertTrue(rejectedList.targets().isEmpty());
		assertEquals(candidateCount, rejectedList.scannedCandidates());
		assertEquals(1, rejectedList.rejectionCount(RejectionReason.CANDIDATE_LIMIT_EXCEEDED));

		final List<FakeTarget> iterableSource = crowd;
		Iterable<FakeTarget> iterable = new Iterable<FakeTarget>() {
			@Override
			public java.util.Iterator<FakeTarget> iterator () {
				return iterableSource.iterator();
			}
		};
		SelectionResult<FakeTarget> rejectedIterable = tinySourceSelector.select(SelectionQuery.area(0, 0, 10_000), iterable, VIEW);
		assertEquals(SelectionResult.Status.REJECTED, rejectedIterable.status());
		assertEquals(RejectionReason.CANDIDATE_LIMIT_EXCEEDED.code(), rejectedIterable.code());
		assertEquals(1_000, rejectedIterable.scannedCandidates());
	}

	@Test
	public void hardLimitsAreClampedToAbsoluteCeilings () {
		SelectionLimits limits = new SelectionLimits(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
		assertEquals(SelectionLimits.ABSOLUTE_MAX_CANDIDATES, limits.maxCandidates());
		assertEquals(SelectionLimits.ABSOLUTE_MAX_RESULTS, limits.maxResults());
		assertEquals(SelectionLimits.ABSOLUTE_MAX_CHAIN_HOPS, limits.maxChainHops());
		assertEquals(SelectionLimits.ABSOLUTE_REJECTION_SAMPLES, limits.maxRejectionSamples());
	}

	@Test(timeout = 60_000)
	public void oneHundredConcurrentCastsHaveNoRaceAndNoDuplicateHits () throws Exception {
		int threadCount = 100;
		int roundsPerThread = 5;
		List<FakeTarget> crowd = new ArrayList<FakeTarget>(2_000);
		for (int index = 0; index < 2_000; index++) {
			crowd.add(new FakeTarget(index, (index % 80) - 40.0, (index / 80) % 80 - 40.0));
		}

		final TargetSelector selector = new TargetSelector(SelectionLimits.maximum());
		final CountDownLatch ready = new CountDownLatch(threadCount);
		final CountDownLatch start = new CountDownLatch(1);
		final AtomicInteger completedCasts = new AtomicInteger();
		final List<Throwable> failures = Collections.synchronizedList(new ArrayList<Throwable>());
		Thread[] threads = new Thread[threadCount];

		for (int threadIndex = 0; threadIndex < threadCount; threadIndex++) {
			final int workerIndex = threadIndex;
			threads[threadIndex] = new Thread(new Runnable() {
				@Override
				public void run () {
					try {
						ready.countDown();
						start.await(10, TimeUnit.SECONDS);
						for (int round = 0; round < roundsPerThread; round++) {
							SelectionResult<FakeTarget> single = selector.select(SelectionQuery.single(0, 0, 1_000), crowd, VIEW);
							assertTrue(single.isAccepted());
							assertUniqueIds(single);

							SelectionResult<FakeTarget> area = selector.select(SelectionQuery.area(0, 0, 1_000, 512), crowd, VIEW);
							assertTrue(area.isAccepted());
							assertEquals(512, area.targets().size());
							assertUniqueIds(area);

							SelectionResult<FakeTarget> sector = selector.select(SelectionQuery.sector(0, 0, 1, 0, 1_000, 90, 256),
								crowd, VIEW);
							assertTrue(sector.isAccepted());
							assertEquals(256, sector.targets().size());
							assertUniqueIds(sector);

							SelectionResult<FakeTarget> chain = selector.select(SelectionQuery.chain(0, 20, 6), crowd, VIEW);
							assertTrue(chain.isAccepted());
							assertEquals(7, chain.targets().size());
							assertUniqueIds(chain);

							completedCasts.incrementAndGet();
						}
					} catch (Throwable throwable) {
						failures.add(throwable);
					}
				}
			}, "target-selector-cast-" + workerIndex);
			threads[threadIndex].start();
		}

		assertTrue("workers did not become ready", ready.await(10, TimeUnit.SECONDS));
		start.countDown();
		for (Thread thread : threads) {
			thread.join(30_000);
			assertFalse("concurrent worker did not finish", thread.isAlive());
		}

		assertTrue("concurrent failures: " + failures, failures.isEmpty());
		assertEquals(threadCount * roundsPerThread, completedCasts.get());
	}

	private static FakeTarget target (long id, double x, double y) {
		return new FakeTarget(id, x, y);
	}

	private static List<FakeTarget> targets (FakeTarget... values) {
		return new ArrayList<FakeTarget>(Arrays.asList(values));
	}

	private static List<Long> ids (SelectionResult<FakeTarget> result) {
		List<Long> ids = new ArrayList<Long>();
		for (FakeTarget target : result.targets()) {
			ids.add(target.id);
		}
		return ids;
	}

	private static void assertUniqueIds (SelectionResult<FakeTarget> result) {
		Set<Long> uniqueIds = new HashSet<Long>();
		for (FakeTarget target : result.targets()) {
			assertTrue("duplicate target id " + target.id, uniqueIds.add(target.id));
		}
	}

	private static void assertNearestOrder (SelectionResult<FakeTarget> result) {
		double previousDistanceSquared = Double.NEGATIVE_INFINITY;
		long previousId = Long.MIN_VALUE;
		for (FakeTarget target : result.targets()) {
			double dx = target.x;
			double dy = target.y;
			double distanceSquared = dx * dx + dy * dy;
			int comparison = Double.compare(distanceSquared, previousDistanceSquared);
			assertTrue("result is not nearest-ordered",
				comparison > 0 || (comparison == 0 && Long.compare(target.id, previousId) >= 0));
			previousDistanceSquared = distanceSquared;
			previousId = target.id;
		}
	}

	private static final class FakeTarget implements SkillTarget {
		private final long id;
		private final double x;
		private final double y;
		private boolean alive = true;

		private FakeTarget (long id, double x, double y) {
			this.id = id;
			this.x = x;
			this.y = y;
		}

		@Override
		public long getTargetId () {
			return id;
		}

		@Override
		public float getX () {
			return (float)x;
		}

		@Override
		public float getY () {
			return (float)y;
		}

		@Override
		public boolean isTargetAlive () {
			return alive;
		}
	}
}
