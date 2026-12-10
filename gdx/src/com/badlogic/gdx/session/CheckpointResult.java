
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;

/** Result of an explicit checkpoint/flush request. */
public final class CheckpointResult {
	private final boolean durable;
	private final long revision;
	private final int stepIndex;
	private final String stepId;
	private final String diagnostic;
	private final Array<String> warnings;

	CheckpointResult (boolean durable, long revision, int stepIndex, @Null String stepId, String diagnostic,
		Array<String> warnings) {
		this.durable = durable;
		this.revision = revision;
		this.stepIndex = stepIndex;
		this.stepId = stepId;
		this.diagnostic = diagnostic;
		this.warnings = new Array<String>(warnings);
	}

	public boolean isDurable () {
		return durable;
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

	public String getDiagnostic () {
		return diagnostic;
	}

	public Array<String> getWarnings () {
		return new Array<String>(warnings);
	}
}
