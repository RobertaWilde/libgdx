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
 * Receives callbacks when a sampled {@link AnimationEvent} point is reached by an {@link AnimationEventTracker}.
 * @param <T> the key frame type of the tracked animation. */
public interface AnimationEventListener<T> {

	/** Called once per event firing, during {@link AnimationEventTracker#update(float)}/{@link AnimationEventTracker#settle(float)},
	 * after the tracker's frame time has advanced.
	 * @param event the event whose scheduled time was reached.
	 * @param tracker the tracker that fired the event.
	 * @param scheduledTime the state time at which the event was originally scheduled.
	 * @param actualTime the state time at which the event is actually fired. {@code actualTime - scheduledTime} is the
	 *           sampling deviation; it is zero when the event is caught up exactly, positive when the frame step overshot
	 *           the event point.
	 * @param caughtUp {@code true} if the event was missed by an earlier frame and is being replayed as part of
	 *           cross-frame compensation or a state time jump, {@code false} for a regular firing. */
	void onEvent (AnimationEvent<T> event, AnimationEventTracker<T> tracker, float scheduledTime, float actualTime,
		boolean caughtUp);
}
