
package com.badlogic.gdx.skills.targeting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Immutable result of one target selection.
 *
 * <p>
 * {@link Status#REJECTED} means the request or candidate source violated a hard safety rule; the caller should not apply a
 * partial hit list. {@link Status#TRUNCATED} means more distinct matches existed than the configured result cap, and the returned
 * targets are the nearest deterministic prefix under the tie-breaking rule.
 *
 * @param <T> target entity type */
public final class SelectionResult<T> {
	public enum Status {
		COMPLETE, TRUNCATED, REJECTED
	}

	private final Status status;
	private final String code;
	private final String message;
	private final List<T> targets;
	private final int scannedCandidates;
	private final int matchingTargets;
	private final int outsideFilterTargets;
	private final int chainHops;
	private final Map<RejectionReason, Integer> rejectionCounts;
	private final List<RejectedTarget> rejectionSamples;

	public SelectionResult (Status status, String code, String message, List<T> targets, int scannedCandidates,
		int matchingTargets, int outsideFilterTargets, int chainHops, Map<RejectionReason, Integer> rejectionCounts,
		List<RejectedTarget> rejectionSamples) {
		this.status = status;
		this.code = code;
		this.message = message;
		this.targets = Collections.unmodifiableList(new ArrayList<T>(targets));
		this.scannedCandidates = scannedCandidates;
		this.matchingTargets = matchingTargets;
		this.outsideFilterTargets = outsideFilterTargets;
		this.chainHops = chainHops;
		if (rejectionCounts.isEmpty()) {
			this.rejectionCounts = Collections.emptyMap();
		} else {
			this.rejectionCounts = Collections.unmodifiableMap(new EnumMap<RejectionReason, Integer>(rejectionCounts));
		}
		this.rejectionSamples = Collections.unmodifiableList(new ArrayList<RejectedTarget>(rejectionSamples));
	}

	public boolean isAccepted () {
		return status != Status.REJECTED;
	}

	public Status status () {
		return status;
	}

	public String code () {
		return code;
	}

	public String message () {
		return message;
	}

	public List<T> targets () {
		return targets;
	}

	public int scannedCandidates () {
		return scannedCandidates;
	}

	public int matchingTargets () {
		return matchingTargets;
	}

	public int outsideFilterTargets () {
		return outsideFilterTargets;
	}

	public int chainHops () {
		return chainHops;
	}

	public Map<RejectionReason, Integer> rejectionCounts () {
		return rejectionCounts;
	}

	public int rejectionCount (RejectionReason reason) {
		Integer count = rejectionCounts.get(reason);
		return count == null ? 0 : count;
	}

	public List<RejectedTarget> rejectionSamples () {
		return rejectionSamples;
	}
}
