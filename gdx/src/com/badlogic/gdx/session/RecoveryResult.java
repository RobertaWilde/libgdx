
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;

/** Result of restoring a dungeon run, including the first missing item when recovery fails. */
public final class RecoveryResult {
	private final RecoveryStatus status;
	private final InterruptionCause cause;
	private final DungeonProgress progress;
	private final int checkpointSlot;
	private final String missingPath;
	private final int missingStepIndex;
	private final String missingStepId;
	private final String expectedValue;
	private final String actualValue;
	private final String diagnostic;
	private final Array<String> warnings;

	RecoveryResult (RecoveryStatus status, InterruptionCause cause, @Null DungeonProgress progress, int checkpointSlot,
		@Null String missingPath, int missingStepIndex, @Null String missingStepId, @Null String expectedValue,
		@Null String actualValue, String diagnostic, Array<String> warnings) {
		this.status = status;
		this.cause = cause;
		this.progress = progress;
		this.checkpointSlot = checkpointSlot;
		this.missingPath = missingPath;
		this.missingStepIndex = missingStepIndex;
		this.missingStepId = missingStepId;
		this.expectedValue = expectedValue;
		this.actualValue = actualValue;
		this.diagnostic = diagnostic;
		this.warnings = new Array<String>(warnings);
	}

	public boolean isRecovered () {
		return status == RecoveryStatus.RECOVERED;
	}

	public RecoveryStatus getStatus () {
		return status;
	}

	public InterruptionCause getCause () {
		return cause;
	}

	public @Null DungeonProgress getProgress () {
		return progress;
	}

	/** @return the slot used for recovery, or -1 when no slot was selected. */
	public int getCheckpointSlot () {
		return checkpointSlot;
	}

	public @Null String getMissingPath () {
		return missingPath;
	}

	public int getMissingStepIndex () {
		return missingStepIndex;
	}

	public @Null String getMissingStepId () {
		return missingStepId;
	}

	public @Null String getExpectedValue () {
		return expectedValue;
	}

	public @Null String getActualValue () {
		return actualValue;
	}

	public String getDiagnostic () {
		return diagnostic;
	}

	public Array<String> getWarnings () {
		return new Array<String>(warnings);
	}

	@Override
	public String toString () {
		return status + ": " + diagnostic;
	}
}
