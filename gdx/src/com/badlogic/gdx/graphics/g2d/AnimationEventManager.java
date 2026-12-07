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

import com.badlogic.gdx.utils.Array;

/**
 * Drives many {@link AnimationEventTracker} instances from one place, typically once per game frame. Trackers are
 * stored in a contiguous {@link Array} so a frame's settle pass is a single linear scan over all animations with no
 * allocation: settling 1000 single-event animations stays well below one millisecond. Each tracker still settles its
 * own <em>animation &rarr; event point &rarr; frame number &rarr; triggered</em> table immediately after its state
 * time advances.
 * @param <T> the key frame type shared by the managed animations. */
public class AnimationEventManager<T> {

	private final Array<AnimationEventTracker<T>> trackers = new Array<AnimationEventTracker<T>>(true, 64,
		AnimationEventTracker[]::new);
	private AnimationEventStats reusableStats;

	public void add (AnimationEventTracker<T> tracker) {
		if (tracker == null) throw new IllegalArgumentException("tracker cannot be null.");
		trackers.add(tracker);
	}

	public void remove (AnimationEventTracker<T> tracker) {
		trackers.removeValue(tracker, true);
	}

	public void clear () {
		trackers.clear();
		reusableStats = null;
	}

	public Array<AnimationEventTracker<T>> getTrackers () {
		return trackers;
	}

	/** Advances every tracker by one frame and settles each tracker's event table right after its own state time moved.
	 * Paused trackers skip the settle entirely.
	 * @return total number of events fired across all animations during this frame. */
	public int update (float deltaTime) {
		int fired = 0;
		AnimationEventTracker<T>[] items = trackers.items;
		for (int i = 0, n = trackers.size; i < n; i++) {
			fired += items[i].update(deltaTime);
		}
		return fired;
	}

	/** Merges every tracker's per-animation statistics into one aggregate. The merge itself is O(number of trackers)
	 * and allocation free; call it when the numbers are needed rather than per frame to keep the hot path minimal. */
	public AnimationEventStats collectStats () {
		if (reusableStats == null) reusableStats = new AnimationEventStats();
		AnimationEventStats aggregate = reusableStats;
		aggregate.reset();
		AnimationEventTracker<T>[] items = trackers.items;
		for (int i = 0, n = trackers.size; i < n; i++) {
			aggregate.add(items[i].getStats());
		}
		return aggregate;
	}

	/** Reuses one {@link AnimationEventStats} instance instead of allocating on each call.
	 * @see #collectStats() */
	public AnimationEventStats collectStats (AnimationEventStats target) {
		target.reset();
		AnimationEventTracker<T>[] items = trackers.items;
		for (int i = 0, n = trackers.size; i < n; i++) {
			target.add(items[i].getStats());
		}
		return target;
	}

	/** Resets the statistics of every managed tracker. */
	public void resetStats () {
		AnimationEventTracker<T>[] items = trackers.items;
		for (int i = 0, n = trackers.size; i < n; i++) {
			items[i].getStats().reset();
		}
	}

	/** Resets every tracker (state time, triggered flags, statistics). */
	public void resetAll () {
		AnimationEventTracker<T>[] items = trackers.items;
		for (int i = 0, n = trackers.size; i < n; i++) {
			items[i].reset();
		}
	}
}
