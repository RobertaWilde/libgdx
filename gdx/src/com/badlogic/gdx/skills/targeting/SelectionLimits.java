
package com.badlogic.gdx.skills.targeting;

/** Hard safety limits for one selector configuration.
 *
 * <p>
 * Values above the absolute process-wide ceilings are clamped, so callers cannot configure an unbounded temporary buffer through
 * this component. */
public final class SelectionLimits {
	public static final int ABSOLUTE_MAX_CANDIDATES = 2_000_000;
	public static final int ABSOLUTE_MAX_RESULTS = 1_000_000;
	public static final int ABSOLUTE_MAX_CHAIN_HOPS = 256;
	public static final int ABSOLUTE_REJECTION_SAMPLES = 1_024;

	private final int maxCandidates;
	private final int maxResults;
	private final int maxChainHops;
	private final int maxRejectionSamples;

	public SelectionLimits (int maxCandidates, int maxResults, int maxChainHops, int maxRejectionSamples) {
		this.maxCandidates = clamp(maxCandidates, 1, ABSOLUTE_MAX_CANDIDATES);
		this.maxResults = clamp(maxResults, 1, ABSOLUTE_MAX_RESULTS);
		this.maxChainHops = clamp(maxChainHops, 1, ABSOLUTE_MAX_CHAIN_HOPS);
		this.maxRejectionSamples = clamp(maxRejectionSamples, 0, ABSOLUTE_REJECTION_SAMPLES);
	}

	public static SelectionLimits defaults () {
		return new SelectionLimits(200_000, 4_096, 16, 256);
	}

	public static SelectionLimits maximum () {
		return new SelectionLimits(ABSOLUTE_MAX_CANDIDATES, ABSOLUTE_MAX_RESULTS, ABSOLUTE_MAX_CHAIN_HOPS,
			ABSOLUTE_REJECTION_SAMPLES);
	}

	public int maxCandidates () {
		return maxCandidates;
	}

	public int maxResults () {
		return maxResults;
	}

	public int maxChainHops () {
		return maxChainHops;
	}

	public int maxRejectionSamples () {
		return maxRejectionSamples;
	}

	private static int clamp (int value, int minimum, int maximum) {
		if (value < minimum) {
			return minimum;
		}
		return Math.min(value, maximum);
	}
}
