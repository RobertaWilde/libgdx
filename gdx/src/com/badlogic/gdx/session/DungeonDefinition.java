
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Array;

/** Ordered list of steps (rooms, waves or levels) in a dungeon. */
public final class DungeonDefinition {
	private final Array<String> stepIds;

	public DungeonDefinition (String... stepIds) {
		this(Array.with(stepIds));
	}

	public DungeonDefinition (Array<String> stepIds) {
		if (stepIds == null || stepIds.size == 0) throw new IllegalArgumentException("stepIds cannot be empty.");
		this.stepIds = new Array<String>(stepIds.size);
		for (int i = 0; i < stepIds.size; i++) {
			String stepId = stepIds.get(i);
			if (stepId == null || stepId.length() == 0) throw new IllegalArgumentException("stepIds[" + i + "] cannot be empty.");
			if (this.stepIds.contains(stepId, false)) throw new IllegalArgumentException("Duplicate step id: " + stepId);
			this.stepIds.add(stepId);
		}
	}

	public int size () {
		return stepIds.size;
	}

	/** @return the step id, or null when {@code index} is outside the definition. */
	public String getStepId (int index) {
		if (index < 0 || index >= stepIds.size) return null;
		return stepIds.get(index);
	}

	public int indexOf (String stepId) {
		return stepIds.indexOf(stepId, false);
	}

	public Array<String> getStepIds () {
		return new Array<String>(stepIds);
	}

	@Override
	public boolean equals (Object obj) {
		if (this == obj) return true;
		if (!(obj instanceof DungeonDefinition)) return false;
		return stepIds.equals(((DungeonDefinition)obj).stepIds);
	}

	@Override
	public int hashCode () {
		return stepIds.hashCode();
	}

	@Override
	public String toString () {
		return stepIds.toString();
	}
}
