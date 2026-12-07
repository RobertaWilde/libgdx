/*******************************************************************************
 * Copyright 2011 See AUTHORS file.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 ******************************************************************************/

package com.badlogic.gdx.graphics.g2d;

/**
 * One row of the per-animation event table <em>animation &rarr; event point &rarr; frame number &rarr; triggered</em>
 * maintained by {@link AnimationEventTracker}. Rows are updated in place during every settle pass, so the same row
 * instances are returned repeatedly without allocation. */
public class AnimationEventRow<T> {

	final AnimationEvent<T> event;
	boolean triggered;
	int firedCycle;
	float lastScheduledTime;
	float lastActualTime;

	AnimationEventRow (AnimationEvent<T> event) {
		this.event = event;
	}

	/** @return the event descriptor this row tracks (the event point and its frame number). */
	public AnimationEvent<T> getEvent () {
		return event;
	}

	/** @return whether the event has already triggered for its current play-through / loop cycle. The flag re-arms when
	 *         the animation wraps into the next cycle. */
	public boolean isTriggered () {
		return triggered;
	}

	/** @return the zero based loop cycle in which the event last fired, 0 for non-looping animations. */
	public int getFiredCycle () {
		return firedCycle;
	}

	/** @return the state time at which the event was scheduled the last time it fired, 0 before the first firing. */
	public float getLastScheduledTime () {
		return lastScheduledTime;
	}

	/** @return the state time at which the event actually fired the last time, 0 before the first firing. The
	 *         difference to {@link #getLastScheduledTime()} is the per-firing sampling deviation. */
	public float getLastActualTime () {
		return lastActualTime;
	}
}

