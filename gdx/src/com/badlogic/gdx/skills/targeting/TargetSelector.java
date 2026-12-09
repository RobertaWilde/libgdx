
package com.badlogic.gdx.skills.targeting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Thread-safe target filter for the four skill shapes.
 *
 * <p>
 * The selector has no mutable per-cast state. Each call creates its own result, visited set and bounded diagnostic buffers, so
 * one shared instance can be used by one hundred concurrent casts. Candidate iteration and entity access must still use a
 * thread-safe candidate source if the game world mutates the collection concurrently.
 *
 * <p>
 * Boundary rules are inclusive. Distance comparisons use squared distances on the fast path and fall back to overflow-resistant
 * {@link Math#hypot} for extreme values. Ties are resolved by stable target id, making nearest-target selection independent of
 * candidate iteration order. */
public final class TargetSelector {
	public static final TargetSelector DEFAULT = new TargetSelector();

	private static final double GEOMETRY_EPSILON = 1.0e-12;
	private static final double ANGLE_EPSILON_RADIANS = 1.0e-12;

	private final SelectionLimits limits;

	public TargetSelector () {
		this(SelectionLimits.defaults());
	}

	public TargetSelector (SelectionLimits limits) {
		this.limits = limits == null ? SelectionLimits.defaults() : limits;
	}

	public SelectionLimits limits () {
		return limits;
	}

	/** Selects targets from an engine-neutral candidate collection.
	 *
	 * @param query immutable selection request
	 * @param candidates candidate entities; may contain null entries
	 * @param view adapter used to read id, position and lifecycle state
	 * @return never null; invalid requests and hard-limit violations are observable results */
	public <T> SelectionResult<T> select (SelectionQuery query, Iterable<T> candidates, TargetView<T> view) {
		if (query == null) {
			return rejected("INVALID_QUERY", "selection query must not be null", new Report(limits.maxRejectionSamples()));
		}
		String queryError = query.validationError();
		if (queryError != null) {
			return rejected("INVALID_QUERY", queryError, new Report(limits.maxRejectionSamples()));
		}
		if (candidates == null) {
			return rejected("NULL_CANDIDATES", "candidate collection must not be null", new Report(limits.maxRejectionSamples()));
		}
		if (view == null) {
			return rejected("NULL_TARGET_VIEW", "target view must not be null", new Report(limits.maxRejectionSamples()));
		}

		Report report = new Report(limits.maxRejectionSamples());
		List<T> targets = new ArrayList<T>();
		try {
			switch (query.shape()) {
			case SINGLE:
				selectSingle(query, candidates, view, report, targets);
				break;
			case AREA:
			case SECTOR:
				selectAreaOrSector(query, candidates, view, report, targets);
				break;
			case CHAIN: {
				SelectionResult<T> chainFailure = selectChain(query, candidates, view, report, targets);
				if (chainFailure != null) {
					return chainFailure;
				}
				break;
			}
			default:
				return rejected("UNSUPPORTED_SHAPE", "unsupported shape: " + query.shape(), report);
			}
		} catch (RuntimeException exception) {
			return rejected("SELECTOR_FAILURE", exception.getClass().getSimpleName() + ": " + exception.getMessage(), report);
		}

		if (report.candidateLimitExceeded) {
			return rejected(RejectionReason.CANDIDATE_LIMIT_EXCEEDED.code(),
				"candidate scan exceeded hard limit " + limits.maxCandidates(), report);
		}

		SelectionResult.Status status = SelectionResult.Status.COMPLETE;
		String code = "OK";
		String message = null;
		if ((query.shape() == TargetShape.AREA || query.shape() == TargetShape.SECTOR)
			&& report.matching > effectiveResultCap(query)) {
			status = SelectionResult.Status.TRUNCATED;
			code = "RESULT_CAPACITY_TRUNCATED";
			message = "more matches than result cap; nearest targets retained";
		}
		return new SelectionResult<T>(status, code, message, targets, report.scanned, report.matching, report.outsideFilter,
			report.hops, report.counts(), report.samples());
	}

	/** Convenience overload for entities implementing {@link SkillTarget}. */
	public SelectionResult<SkillTarget> selectSkillTargets (SelectionQuery query, Iterable<SkillTarget> candidates) {
		return select(query, candidates, TargetView.SKILL_TARGETS);
	}

	private <T> void selectSingle (SelectionQuery query, Iterable<T> candidates, TargetView<T> view, Report report,
		List<T> targets) {
		final SingleBest<T> best = new SingleBest<T>();
		final RangeMetric rangeMetric = new RangeMetric(query.range());
		final Snapshot snapshot = new Snapshot();
		int maximumCandidates = limits.maxCandidates();
		int scanned = 0;
		int outsideFilter = 0;
		int matching = 0;

		if (candidates instanceof List) {
			List<T> list = (List<T>)candidates;
			int size = list.size();
			if (size > maximumCandidates) {
				markCandidateLimit(report, size);
				return;
			}
			for (int index = 0; index < size; index++) {
				if (index >= maximumCandidates) {
					markCandidateLimit(report, maximumCandidates);
					return;
				}
				scanned++;
				T candidate;
				try {
					candidate = list.get(index);
				} catch (RuntimeException exception) {
					report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
						"candidate access threw " + exception.getClass().getSimpleName());
					continue;
				}
				int outcome = considerSingleCandidate(candidate, query, view, rangeMetric, snapshot, report, best);
				if (outcome == 1) {
					outsideFilter++;
				} else if (outcome == 2) {
					matching++;
				}
			}
		} else {
			Iterator<T> iterator = candidates.iterator();
			while (iterator.hasNext()) {
				if (scanned >= maximumCandidates) {
					markCandidateLimit(report, maximumCandidates);
					return;
				}
				scanned++;
				T candidate;
				try {
					candidate = iterator.next();
				} catch (RuntimeException exception) {
					report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
						"candidate iterator threw " + exception.getClass().getSimpleName());
					continue;
				}
				int outcome = considerSingleCandidate(candidate, query, view, rangeMetric, snapshot, report, best);
				if (outcome == 1) {
					outsideFilter++;
				} else if (outcome == 2) {
					matching++;
				}
			}
		}

		report.scanned += scanned;
		report.outsideFilter += outsideFilter;
		report.matching += matching;
		if (best.target != null) {
			targets.add(best.target);
		}
	}

	private <T> int considerSingleCandidate (T candidate, SelectionQuery query, TargetView<T> view, RangeMetric rangeMetric,
		Snapshot snapshot, Report report, SingleBest<T> best) {
		if (!readCandidate(candidate, view, snapshot, report, query.worldBounds())) {
			return 0;
		}
		double dx = snapshot.x - query.originX();
		double dy = snapshot.y - query.originY();
		double distanceSquared = distanceSquared(dx, dy);
		if (!rangeMetric.contains(dx, dy, distanceSquared)) {
			return 1;
		}
		if (best.target == null || distanceSquared < best.distanceSquared
			|| (distanceSquared == best.distanceSquared && snapshot.id < best.id)) {
			best.target = candidate;
			best.id = snapshot.id;
			best.distanceSquared = distanceSquared;
		}
		return 2;
	}

	private <T> void selectAreaOrSector (SelectionQuery query, Iterable<T> candidates, TargetView<T> view, Report report,
		List<T> targets) {
		final int capacity = effectiveResultCap(query);
		final NearestBuffer<T> buffer = new NearestBuffer<T>(capacity);
		final RangeMetric rangeMetric = new RangeMetric(query.range());
		final SectorGeometry sector = query.shape() == TargetShape.SECTOR
			? new SectorGeometry(query.directionX(), query.directionY(), query.sectorAngleDegrees())
			: null;

		scanCandidates(candidates, report, new CandidateAction<T>() {
			@Override
			public void apply (T candidate, Snapshot snapshot, Report currentReport) {
				if (!readCandidate(candidate, view, snapshot, currentReport, query.worldBounds())) {
					return;
				}
				double dx = snapshot.x - query.originX();
				double dy = snapshot.y - query.originY();
				double distanceSquared = distanceSquared(dx, dy);
				boolean matches = query.shape() == TargetShape.AREA ? rangeMetric.contains(dx, dy, distanceSquared)
					: withinSector(dx, dy, distanceSquared, rangeMetric, sector);
				if (!matches) {
					currentReport.outsideFilter++;
					return;
				}
				if (buffer.containsId(snapshot.id)) {
					currentReport.reject(RejectionReason.DUPLICATE_TARGET, snapshot.id, snapshot.x, snapshot.y,
						"duplicate target id in candidate set");
					return;
				}
				currentReport.matching++;
				buffer.add(candidate, snapshot.id, distanceSquared);
			}
		});
		targets.addAll(buffer.finish());
	}

	private <T> SelectionResult<T> selectChain (SelectionQuery query, Iterable<T> candidates, TargetView<T> view, Report report,
		List<T> targets) {
		final Location<T> anchor = new Location<T>();
		if (query.seedSpecified()) {
			Location<T> seed = findChainSeed(query, candidates, view, report);
			if (report.candidateLimitExceeded) {
				return null;
			}
			if (seed.target == null) {
				return rejected("CHAIN_SEED_UNAVAILABLE",
					"chain seed " + query.seedId() + " is missing, destroyed, invalid, or outside bounds", report);
			}
			anchor.target = seed.target;
			anchor.id = seed.id;
			anchor.x = seed.x;
			anchor.y = seed.y;
		} else {
			anchor.x = query.originX();
			anchor.y = query.originY();
			anchor.id = Long.MIN_VALUE;
		}

		Set<Long> visited = new HashSet<Long>(Math.min(effectiveResultCap(query), 64) + 1);
		if (query.seedSpecified()) {
			visited.add(anchor.id);
			if (query.includeSeed()) {
				targets.add(anchor.target);
			}
		}

		int maxHops = query.maxChainHops() > 0 ? Math.min(query.maxChainHops(), limits.maxChainHops()) : limits.maxChainHops();
		int capacity = effectiveResultCap(query);
		final RangeMetric rangeMetric = new RangeMetric(query.range());
		int hops = 0;
		while (targets.size() < capacity && hops < maxHops) {
			final Nearest<T> nearest = new Nearest<T>();
			scanCandidates(candidates, report, new CandidateAction<T>() {
				@Override
				public void apply (T candidate, Snapshot snapshot, Report currentReport) {
					if (!readCandidate(candidate, view, snapshot, currentReport, query.worldBounds())) {
						return;
					}
					double dx = snapshot.x - anchor.x;
					double dy = snapshot.y - anchor.y;
					double distanceSquared = distanceSquared(dx, dy);
					if (!rangeMetric.contains(dx, dy, distanceSquared)) {
						currentReport.outsideFilter++;
						return;
					}
					if (visited.contains(snapshot.id)) {
						return;
					}
					if (nearest.target == null || isBetter(snapshot.id, distanceSquared, nearest.id, nearest.distanceSquared)) {
						nearest.set(candidate, snapshot.id, snapshot.x, snapshot.y, distanceSquared);
					}
				}
			});
			if (report.candidateLimitExceeded) {
				return null;
			}
			if (nearest.target == null) {
				break;
			}
			targets.add(nearest.target);
			visited.add(nearest.id);
			anchor.target = nearest.target;
			anchor.id = nearest.id;
			anchor.x = nearest.x;
			anchor.y = nearest.y;
			hops++;
		}
		report.hops = hops;
		return null;
	}

	private <T> Location<T> findChainSeed (SelectionQuery query, Iterable<T> candidates, TargetView<T> view, Report report) {
		Snapshot snapshot = new Snapshot();
		int maximumCandidates = limits.maxCandidates();
		if (candidates instanceof List) {
			List<T> list = (List<T>)candidates;
			int size = list.size();
			if (size > maximumCandidates) {
				markCandidateLimit(report, size);
				return null;
			}
			for (int index = 0; index < size; index++) {
				if (index >= maximumCandidates) {
					markCandidateLimit(report, maximumCandidates);
					return null;
				}
				report.scanned++;
				T candidate;
				try {
					candidate = list.get(index);
				} catch (RuntimeException exception) {
					report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
						"candidate access threw " + exception.getClass().getSimpleName());
					continue;
				}
				if (readCandidate(candidate, view, snapshot, report, query.worldBounds()) && snapshot.id == query.seedId()) {
					Location<T> seed = new Location<T>();
					seed.target = candidate;
					seed.id = snapshot.id;
					seed.x = snapshot.x;
					seed.y = snapshot.y;
					return seed;
				}
			}
			return null;
		}
		Iterator<T> iterator = candidates.iterator();
		int observed = 0;
		while (iterator.hasNext()) {
			if (observed >= maximumCandidates) {
				markCandidateLimit(report, maximumCandidates);
				return null;
			}
			observed++;
			report.scanned++;
			T candidate;
			try {
				candidate = iterator.next();
			} catch (RuntimeException exception) {
				report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
					"candidate iterator threw " + exception.getClass().getSimpleName());
				continue;
			}
			if (readCandidate(candidate, view, snapshot, report, query.worldBounds()) && snapshot.id == query.seedId()) {
				Location<T> seed = new Location<T>();
				seed.target = candidate;
				seed.id = snapshot.id;
				seed.x = snapshot.x;
				seed.y = snapshot.y;
				return seed;
			}
		}
		return null;
	}

	private <T> boolean readCandidate (T candidate, TargetView<T> view, Snapshot snapshot, Report report, WorldBounds bounds) {
		if (candidate == null) {
			report.reject(RejectionReason.NULL_TARGET, -1L, Double.NaN, Double.NaN, "candidate is null");
			return false;
		}
		try {
			snapshot.id = view.id(candidate);
			float x = view.x(candidate);
			float y = view.y(candidate);
			snapshot.x = x;
			snapshot.y = y;
			snapshot.alive = view.alive(candidate);
		} catch (RuntimeException exception) {
			report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
				"target access threw " + exception.getClass().getSimpleName());
			return false;
		}
		if (!snapshot.alive) {
			report.reject(RejectionReason.DEAD_TARGET, snapshot.id, snapshot.x, snapshot.y, "target is destroyed");
			return false;
		}
		if (!Float.isFinite(snapshot.x) || !Float.isFinite(snapshot.y)) {
			report.reject(RejectionReason.INVALID_POSITION, snapshot.id, snapshot.x, snapshot.y,
				"target position is NaN or infinite");
			return false;
		}
		if (bounds != null && !bounds.contains(snapshot.x, snapshot.y)) {
			report.reject(RejectionReason.OUT_OF_BOUNDS, snapshot.id, snapshot.x, snapshot.y, "target is outside world bounds");
			return false;
		}
		return true;
	}

	private <T> void scanCandidates (Iterable<T> candidates, Report report, CandidateAction<T> action) {
		Snapshot snapshot = new Snapshot();
		int maximumCandidates = limits.maxCandidates();
		if (candidates instanceof List) {
			List<T> list = (List<T>)candidates;
			int size = list.size();
			if (size > maximumCandidates) {
				markCandidateLimit(report, size);
				return;
			}
			int scanned = 0;
			for (int index = 0; index < size; index++) {
				if (index >= maximumCandidates) {
					markCandidateLimit(report, maximumCandidates);
					return;
				}
				scanned++;
				T candidate;
				try {
					candidate = list.get(index);
				} catch (RuntimeException exception) {
					report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
						"candidate access threw " + exception.getClass().getSimpleName());
					continue;
				}
				action.apply(candidate, snapshot, report);
			}
			report.scanned += scanned;
			return;
		}
		if (candidates instanceof Collection) {
			int size = ((Collection<?>)candidates).size();
			if (size > maximumCandidates) {
				markCandidateLimit(report, size);
				return;
			}
		}
		int observed = 0;
		Iterator<T> iterator = candidates.iterator();
		while (iterator.hasNext()) {
			if (observed >= limits.maxCandidates()) {
				markCandidateLimit(report, maximumCandidates);
				return;
			}
			observed++;
			T candidate;
			try {
				candidate = iterator.next();
			} catch (RuntimeException exception) {
				report.reject(RejectionReason.UNREADABLE_TARGET, -1L, Double.NaN, Double.NaN,
					"candidate iterator threw " + exception.getClass().getSimpleName());
				continue;
			}
			action.apply(candidate, snapshot, report);
		}
		report.scanned += observed;
	}

	private void markCandidateLimit (Report report, int observedSize) {
		report.candidateLimitExceeded = true;
		report.scanned = Math.max(report.scanned, observedSize);
		report.reject(RejectionReason.CANDIDATE_LIMIT_EXCEEDED, -1L, Double.NaN, Double.NaN,
			"candidate scan exceeded hard limit " + limits.maxCandidates());
	}

	private int effectiveResultCap (SelectionQuery query) {
		return query.maxTargets() > 0 ? Math.min(query.maxTargets(), limits.maxResults()) : limits.maxResults();
	}

	private static boolean isBetter (long candidateId, double candidateDistanceSquared, long bestId, double bestDistanceSquared) {
		int distanceComparison = Double.compare(candidateDistanceSquared, bestDistanceSquared);
		if (distanceComparison != 0) {
			return distanceComparison < 0;
		}
		return Long.compare(candidateId, bestId) < 0;
	}

	private static double distanceSquared (double dx, double dy) {
		return dx * dx + dy * dy;
	}

	private static boolean withinSector (double dx, double dy, double distanceSquared, RangeMetric range, SectorGeometry sector) {
		if (!range.contains(dx, dy, distanceSquared)) {
			return false;
		}
		if (sector.allDirections) {
			return true;
		}
		double cross = sector.directionX * dy - sector.directionY * dx;
		double dot = sector.directionX * dx + sector.directionY * dy;
		double angle = Math.abs(Math.atan2(cross, dot));
		return angle <= sector.halfAngleRadians + ANGLE_EPSILON_RADIANS;
	}

	private static boolean isFinite (double value) {
		return !Double.isNaN(value) && !Double.isInfinite(value);
	}

	private static final class RangeMetric {
		private final double range;
		private final double squaredLimit;

		private RangeMetric (double range) {
			this.range = range;
			double rangeSquared = range * range;
			if (isFinite(rangeSquared)) {
				this.squaredLimit = rangeSquared + GEOMETRY_EPSILON * Math.max(1.0, Math.abs(rangeSquared));
			} else {
				this.squaredLimit = Double.NaN;
			}
		}

		private boolean contains (double dx, double dy, double distanceSquared) {
			if (isFinite(squaredLimit)) {
				return distanceSquared <= squaredLimit;
			}
			return Math.hypot(dx, dy) <= range + GEOMETRY_EPSILON * Math.max(1.0, Math.abs(range));
		}
	}

	private static <T> SelectionResult<T> rejected (String code, String message, Report report) {
		return new SelectionResult<T>(SelectionResult.Status.REJECTED, code, message, Collections.<T> emptyList(), report.scanned,
			report.matching, report.outsideFilter, report.hops, report.counts(), report.samples());
	}

	private interface CandidateAction<T> {
		void apply (T candidate, Snapshot snapshot, Report report);
	}

	private static final class Report {
		private int scanned;
		private int matching;
		private int outsideFilter;
		private int hops;
		private boolean candidateLimitExceeded;
		private Map<RejectionReason, Integer> counts;
		private List<RejectedTarget> samples;
		private final int sampleLimit;

		private Report (int sampleLimit) {
			this.sampleLimit = sampleLimit;
		}

		private void reject (RejectionReason reason, long targetId, double x, double y, String message) {
			if (counts == null) {
				counts = new EnumMap<RejectionReason, Integer>(RejectionReason.class);
			}
			Integer count = counts.get(reason);
			counts.put(reason, count == null ? 1 : count + 1);
			if (samples == null) {
				samples = new ArrayList<RejectedTarget>(Math.min(Math.max(sampleLimit, 0), 64));
			}
			if (samples.size() < sampleLimit) {
				samples.add(new RejectedTarget(reason, targetId, x, y, message));
			}
		}

		private Map<RejectionReason, Integer> counts () {
			return counts == null ? Collections.<RejectionReason, Integer> emptyMap() : counts;
		}

		private List<RejectedTarget> samples () {
			return samples == null ? Collections.<RejectedTarget> emptyList() : samples;
		}
	}

	private static final class Snapshot {
		private long id;
		private float x;
		private float y;
		private boolean alive;
	}

	private static final class SingleBest<T> {
		private T target;
		private long id;
		private double distanceSquared = Double.POSITIVE_INFINITY;
	}

	private static class Location<T> {
		T target;
		long id;
		double x;
		double y;
	}

	private static final class Nearest<T> extends Location<T> {
		double distanceSquared = Double.POSITIVE_INFINITY;

		private void set (T target, long id, double x, double y, double distanceSquared) {
			this.target = target;
			this.id = id;
			this.x = x;
			this.y = y;
			this.distanceSquared = distanceSquared;
		}
	}

	private static final class SectorGeometry {
		private final double directionX;
		private final double directionY;
		private final double halfAngleRadians;
		private final boolean allDirections;

		private SectorGeometry (double rawDirectionX, double rawDirectionY, double angleDegrees) {
			if (angleDegrees >= 360.0) {
				this.directionX = 1.0;
				this.directionY = 0.0;
				this.halfAngleRadians = Math.PI;
				this.allDirections = true;
				return;
			}
			double scale = Math.max(Math.abs(rawDirectionX), Math.abs(rawDirectionY));
			double normalizedX = rawDirectionX / scale;
			double normalizedY = rawDirectionY / scale;
			double length = Math.sqrt(normalizedX * normalizedX + normalizedY * normalizedY);
			this.directionX = normalizedX / length;
			this.directionY = normalizedY / length;
			this.halfAngleRadians = Math.toRadians(angleDegrees / 2.0);
			this.allDirections = false;
		}
	}

	private static final class ScoredTarget<T> {
		private final T target;
		private final long id;
		private final double distanceSquared;

		private ScoredTarget (T target, long id, double distanceSquared) {
			this.target = target;
			this.id = id;
			this.distanceSquared = distanceSquared;
		}
	}

	/** Bounded nearest-target buffer. While the result count is below capacity it keeps insertion order and avoids heap/sort
	 * overhead. Once capacity is exceeded it keeps the nearest capacity targets in a max-heap and returns them nearest-first. */
	private static final class NearestBuffer<T> {
		private final int capacity;
		private final Set<Long> retainedIds = new HashSet<Long>();
		private List<ScoredTarget<T>> collected;
		private PriorityQueue<ScoredTarget<T>> heap;

		private NearestBuffer (int capacity) {
			this.capacity = capacity;
			this.collected = new ArrayList<ScoredTarget<T>>(Math.min(capacity, 64));
		}

		private boolean containsId (long id) {
			return retainedIds.contains(id);
		}

		private void add (T target, long id, double distanceSquared) {
			if (heap == null && collected.size() < capacity) {
				collected.add(new ScoredTarget<T>(target, id, distanceSquared));
				retainedIds.add(id);
				return;
			}
			if (heap == null) {
				heap = new PriorityQueue<ScoredTarget<T>>(capacity + 1, worstComparator());
				heap.addAll(collected);
				collected = null;
			}
			ScoredTarget<T> worst = heap.peek();
			if (isBetter(id, distanceSquared, worst.id, worst.distanceSquared)) {
				heap.poll();
				retainedIds.remove(worst.id);
				ScoredTarget<T> replacement = new ScoredTarget<T>(target, id, distanceSquared);
				heap.offer(replacement);
				retainedIds.add(id);
			}
		}

		private List<T> finish () {
			List<ScoredTarget<T>> ordered;
			if (heap == null) {
				ordered = collected;
			} else {
				ordered = new ArrayList<ScoredTarget<T>>(heap);
				Collections.sort(ordered, bestComparator());
			}
			List<T> result = new ArrayList<T>(ordered.size());
			for (ScoredTarget<T> scored : ordered) {
				result.add(scored.target);
			}
			return result;
		}

		private static <T> Comparator<ScoredTarget<T>> worstComparator () {
			return new Comparator<ScoredTarget<T>>() {
				@Override
				public int compare (ScoredTarget<T> left, ScoredTarget<T> right) {
					int distanceComparison = Double.compare(right.distanceSquared, left.distanceSquared);
					if (distanceComparison != 0) {
						return distanceComparison;
					}
					return Long.compare(right.id, left.id);
				}
			};
		}

		private static <T> Comparator<ScoredTarget<T>> bestComparator () {
			return new Comparator<ScoredTarget<T>>() {
				@Override
				public int compare (ScoredTarget<T> left, ScoredTarget<T> right) {
					int distanceComparison = Double.compare(left.distanceSquared, right.distanceSquared);
					if (distanceComparison != 0) {
						return distanceComparison;
					}
					return Long.compare(left.id, right.id);
				}
			};
		}
	}
}
