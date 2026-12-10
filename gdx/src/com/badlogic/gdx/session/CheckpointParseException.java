
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Null;

/** Internal parse failure with enough context to point at the missing checkpoint item. */
final class CheckpointParseException extends Exception {
	private final String path;
	private final String expected;
	private final String actual;
	private final int revision;
	private final int stepIndex;
	private final String stepId;

	CheckpointParseException (String path, @Null String expected, @Null String actual, int revision, int stepIndex,
		@Null String stepId, @Null Throwable cause) {
		super(path + ": expected " + expected + ", actual " + actual, cause);
		this.path = path;
		this.expected = expected;
		this.actual = actual;
		this.revision = revision;
		this.stepIndex = stepIndex;
		this.stepId = stepId;
	}

	String getPath () {
		return path;
	}

	int getRevision () {
		return revision;
	}

	int getStepIndex () {
		return stepIndex;
	}

	@Null
	String getStepId () {
		return stepId;
	}

	CheckpointParseException withRevision (int revision) {
		if (this.revision >= 0) return this;
		return new CheckpointParseException(path, expected, actual, revision, stepIndex, stepId, getCause());
	}
}
