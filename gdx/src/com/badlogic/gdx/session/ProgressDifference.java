
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Null;

/** First item that differs between two dungeon progress snapshots. */
public final class ProgressDifference {
	private final String path;
	private final String expected;
	private final String actual;
	private final int missingStepIndex;
	private final String missingStepId;

	ProgressDifference (String path, @Null String expected, @Null String actual, int missingStepIndex,
		@Null String missingStepId) {
		this.path = path;
		this.expected = expected;
		this.actual = actual;
		this.missingStepIndex = missingStepIndex;
		this.missingStepId = missingStepId;
	}

	/** JSON-like path of the first differing item, for example {@code $.steps[2].state.hp}. */
	public String getPath () {
		return path;
	}

	public @Null String getExpected () {
		return expected;
	}

	public @Null String getActual () {
		return actual;
	}

	/** @return the affected step index, or -1 when the difference is not tied to a step. */
	public int getMissingStepIndex () {
		return missingStepIndex;
	}

	public @Null String getMissingStepId () {
		return missingStepId;
	}

	@Override
	public String toString () {
		StringBuilder buffer = new StringBuilder();
		buffer.append(path).append(": expected ").append(expected).append(", actual ").append(actual);
		if (missingStepIndex >= 0) buffer.append(" (step ").append(missingStepIndex);
		if (missingStepId != null) buffer.append(' ').append(missingStepId);
		if (missingStepIndex >= 0) buffer.append(')');
		return buffer.toString();
	}
}
