
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;
import com.badlogic.gdx.utils.ObjectMap;

/** Immutable, item-by-item comparable snapshot of a dungeon run. */
public final class DungeonProgress {
	private final String playerId;
	private final String dungeonId;
	private final String runId;
	private final long revision;
	private final int currentStepIndex;
	private final long updatedAtMillis;
	private final Array<DungeonStepProgress> completedSteps;
	private final ObjectMap<String, String> context;

	DungeonProgress (String playerId, String dungeonId, String runId, long revision, int currentStepIndex, long updatedAtMillis,
		Array<DungeonStepProgress> completedSteps, ObjectMap<String, String> context) {
		if (playerId == null || playerId.length() == 0) throw new IllegalArgumentException("playerId cannot be empty.");
		if (dungeonId == null || dungeonId.length() == 0) throw new IllegalArgumentException("dungeonId cannot be empty.");
		if (runId == null || runId.length() == 0) throw new IllegalArgumentException("runId cannot be empty.");
		if (revision < 0) throw new IllegalArgumentException("revision cannot be negative.");
		if (currentStepIndex < 0) throw new IllegalArgumentException("currentStepIndex cannot be negative.");
		if (updatedAtMillis < 0) throw new IllegalArgumentException("updatedAtMillis cannot be negative.");
		this.playerId = playerId;
		this.dungeonId = dungeonId;
		this.runId = runId;
		this.revision = revision;
		this.currentStepIndex = currentStepIndex;
		this.updatedAtMillis = updatedAtMillis;
		this.completedSteps = new Array<DungeonStepProgress>(completedSteps);
		this.context = copyMap(context);
	}

	public String getPlayerId () {
		return playerId;
	}

	public String getDungeonId () {
		return dungeonId;
	}

	/** Stable id of this run. It survives disconnect and process restarts. */
	public String getRunId () {
		return runId;
	}

	/** Monotonically increasing checkpoint revision. */
	public long getRevision () {
		return revision;
	}

	/** Number of completed steps, which is also the next step index while the run is in progress. */
	public int getCurrentStepIndex () {
		return currentStepIndex;
	}

	public long getUpdatedAtMillis () {
		return updatedAtMillis;
	}

	public Array<DungeonStepProgress> getCompletedSteps () {
		return new Array<DungeonStepProgress>(completedSteps);
	}

	public ObjectMap<String, String> getContext () {
		return copyMap(context);
	}

	public @Null String getContext (String key) {
		return context.get(key);
	}

	public boolean isComplete (DungeonDefinition definition) {
		return currentStepIndex == definition.size();
	}

	/** Returns the first difference against another snapshot, or null when every item is identical. */
	public @Null ProgressDifference findDifference (@Null DungeonProgress other) {
		if (other == null) return new ProgressDifference("$", "progress", "null", -1, null);
		ProgressDifference difference = compareValue("$.playerId", playerId, other.playerId, -1, null);
		if (difference != null) return difference;
		difference = compareValue("$.dungeonId", dungeonId, other.dungeonId, -1, null);
		if (difference != null) return difference;
		difference = compareValue("$.runId", runId, other.runId, -1, null);
		if (difference != null) return difference;
		difference = compareValue("$.revision", Long.toString(revision), Long.toString(other.revision), -1, null);
		if (difference != null) return difference;
		difference = compareValue("$.currentStepIndex", Integer.toString(currentStepIndex),
			Integer.toString(other.currentStepIndex), -1, null);
		if (difference != null) return difference;
		difference = compareValue("$.updatedAtMillis", Long.toString(updatedAtMillis), Long.toString(other.updatedAtMillis), -1,
			null);
		if (difference != null) return difference;

		int commonSteps = Math.min(completedSteps.size, other.completedSteps.size);
		for (int i = 0; i < commonSteps; i++) {
			DungeonStepProgress expectedStep = completedSteps.get(i);
			DungeonStepProgress actualStep = other.completedSteps.get(i);
			String path = "$.steps[" + i + "]";
			difference = compareValue(path + ".stepId", expectedStep.getStepId(), actualStep.getStepId(), i,
				expectedStep.getStepId());
			if (difference != null) return difference;
			difference = compareValue(path + ".completedAtMillis", Long.toString(expectedStep.getCompletedAtMillis()),
				Long.toString(actualStep.getCompletedAtMillis()), i, expectedStep.getStepId());
			if (difference != null) return difference;
			difference = compareMap(path + ".state", expectedStep.getState(), actualStep.getState(), i, expectedStep.getStepId());
			if (difference != null) return difference;
		}
		if (completedSteps.size != other.completedSteps.size) {
			int index = commonSteps;
			String stepId = null;
			if (index < completedSteps.size) stepId = completedSteps.get(index).getStepId();
			if (stepId == null && index < other.completedSteps.size) stepId = other.completedSteps.get(index).getStepId();
			if (stepId == null && index > 0) stepId = completedSteps.get(index - 1).getStepId();
			return new ProgressDifference("$.steps", Integer.toString(completedSteps.size),
				Integer.toString(other.completedSteps.size), index, stepId);
		}
		return compareMap("$.context", context, other.context, -1, null);
	}

	private static @Null ProgressDifference compareValue (String path, @Null String expected, @Null String actual, int stepIndex,
		@Null String stepId) {
		if (expected == null ? actual == null : expected.equals(actual)) return null;
		return new ProgressDifference(path, expected, actual, stepIndex, stepId);
	}

	private static @Null ProgressDifference compareMap (String path, ObjectMap<String, String> expected,
		ObjectMap<String, String> actual, int stepIndex, @Null String stepId) {
		if (expected.size != actual.size) {
			String missingKey = null;
			for (ObjectMap.Entry<String, String> entry : expected) {
				if (!actual.containsKey(entry.key)) {
					missingKey = entry.key;
					break;
				}
			}
			if (missingKey == null) {
				for (ObjectMap.Entry<String, String> entry : actual) {
					if (!expected.containsKey(entry.key)) {
						missingKey = entry.key;
						break;
					}
				}
			}
			if (missingKey != null) return new ProgressDifference(path + "." + missingKey, Integer.toString(expected.size),
				Integer.toString(actual.size), stepIndex, stepId);
		}
		for (ObjectMap.Entry<String, String> entry : expected) {
			if (!actual.containsKey(entry.key))
				return new ProgressDifference(path + "." + entry.key, entry.value, null, stepIndex, stepId);
			String actualValue = actual.get(entry.key);
			if (!entry.value.equals(actualValue))
				return new ProgressDifference(path + "." + entry.key, entry.value, actualValue, stepIndex, stepId);
		}
		return null;
	}

	static ObjectMap<String, String> copyMap (@Null ObjectMap<String, String> source) {
		ObjectMap<String, String> copy = new ObjectMap<String, String>(source == null ? 16 : source.size);
		if (source == null) return copy;
		for (ObjectMap.Entry<String, String> entry : source) {
			if (entry.key == null || entry.key.length() == 0)
				throw new IllegalArgumentException("Progress state keys cannot be empty.");
			if (entry.value == null) throw new IllegalArgumentException("Progress state value cannot be null: " + entry.key);
			copy.put(entry.key, entry.value);
		}
		return copy;
	}

	@Override
	public boolean equals (Object obj) {
		if (this == obj) return true;
		if (!(obj instanceof DungeonProgress)) return false;
		return findDifference((DungeonProgress)obj) == null;
	}

	@Override
	public int hashCode () {
		int result = playerId.hashCode();
		result = 31 * result + dungeonId.hashCode();
		result = 31 * result + runId.hashCode();
		result = 31 * result + (int)(revision ^ (revision >>> 32));
		result = 31 * result + currentStepIndex;
		result = 31 * result + (int)(updatedAtMillis ^ (updatedAtMillis >>> 32));
		result = 31 * result + completedSteps.hashCode();
		result = 31 * result + context.hashCode();
		return result;
	}

	@Override
	public String toString () {
		return "revision " + revision + ", step " + currentStepIndex + "/" + completedSteps.size;
	}
}
