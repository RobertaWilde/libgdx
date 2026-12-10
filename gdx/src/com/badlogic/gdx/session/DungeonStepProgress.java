
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.ObjectMap;

/** Progress for one completed dungeon step. The state map is copied on input and output. */
public final class DungeonStepProgress {
	private final String stepId;
	private final ObjectMap<String, String> state;
	private final long completedAtMillis;

	public DungeonStepProgress (String stepId, ObjectMap<String, String> state, long completedAtMillis) {
		if (stepId == null || stepId.length() == 0) throw new IllegalArgumentException("stepId cannot be empty.");
		if (completedAtMillis < 0) throw new IllegalArgumentException("completedAtMillis cannot be negative.");
		this.stepId = stepId;
		this.state = DungeonProgress.copyMap(state);
		this.completedAtMillis = completedAtMillis;
	}

	public String getStepId () {
		return stepId;
	}

	public ObjectMap<String, String> getState () {
		return DungeonProgress.copyMap(state);
	}

	public String getState (String key) {
		return state.get(key);
	}

	public long getCompletedAtMillis () {
		return completedAtMillis;
	}

	@Override
	public boolean equals (Object obj) {
		if (this == obj) return true;
		if (!(obj instanceof DungeonStepProgress)) return false;
		DungeonStepProgress other = (DungeonStepProgress)obj;
		return stepId.equals(other.stepId) && completedAtMillis == other.completedAtMillis && state.equals(other.state);
	}

	@Override
	public int hashCode () {
		int result = stepId.hashCode();
		result = 31 * result + state.hashCode();
		result = 31 * result + (int)(completedAtMillis ^ (completedAtMillis >>> 32));
		return result;
	}

	@Override
	public String toString () {
		return stepId + state;
	}
}
