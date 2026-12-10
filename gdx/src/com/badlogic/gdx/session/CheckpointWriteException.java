
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Null;

/** Thrown when a step cannot be made durable. The current step is included so a caller can report exactly what was not saved. */
public final class CheckpointWriteException extends RuntimeException {
	private final long revision;
	private final int stepIndex;
	private final String stepId;

	CheckpointWriteException (long revision, int stepIndex, @Null String stepId, Throwable cause) {
		super("Failed to persist dungeon checkpoint at step " + stepIndex + (stepId == null ? "" : " (" + stepId + ")"), cause);
		this.revision = revision;
		this.stepIndex = stepIndex;
		this.stepId = stepId;
	}

	public long getRevision () {
		return revision;
	}

	public int getStepIndex () {
		return stepIndex;
	}

	public @Null String getStepId () {
		return stepId;
	}
}
