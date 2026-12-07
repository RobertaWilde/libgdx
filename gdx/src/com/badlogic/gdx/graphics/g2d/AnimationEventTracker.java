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
 * Drives the event time line of one {@link Animation} and guarantees deterministic firing order against frame
 * sampling. A tracker owns the table <em>animation &rarr; event point &rarr; frame number &rarr; triggered</em>
 * (exposed via {@link #getEventTable()}) and settles that table after every frame advance
 * ({@link #update(float)}): every event whose sampled point was crossed by the advance fires exactly once, in
 * ascending scheduled time, including events crossed by a single large step (cross-frame compensation) and events
 * missed by a state time jump (replay / catch-up).
 * <p>
 * Time scaling ({@link #setTimeScale(float)}) is applied to the incoming delta before accumulation, so the scheduling
 * math always runs in animation state time and deviation statistics stay comparable at any time scale. Pausing
 * ({@link #setPaused(boolean)}) freezes the state time, hence no event can fire while paused.
 * @param <T> the key frame type of the tracked animation. */
public class AnimationEventTracker<T> {

	/** Scheduled entry inside one play-through / loop cycle. Entries are sorted by {@link #offset}. */
	static final class Entry {
		final int rowIndex;
		final float offset;
		/** Absolute state time up to which this entry has already settled. {@link Float#NEGATIVE_INFINITY}
		 * means nothing has fired yet. Each entry tracks its own cursor, so the two ping-pong
		 * directions of one event do not interfere with each other. */
		float lastScheduledTime = Float.NEGATIVE_INFINITY;

		Entry (int rowIndex, float offset) {
			this.rowIndex = rowIndex;
			this.offset = offset;
		}
	}

	private static final float TOLERANCE = 1e-6f;

	private final Animation<T> animation;
	private final Array<AnimationEvent<T>> events = new Array<AnimationEvent<T>>(true, 8, AnimationEvent[]::new);
	private final Array<AnimationEventRow<T>> rows = new Array<AnimationEventRow<T>>(true, 8, AnimationEventRow[]::new);
	private final Array<Entry> entries = new Array<Entry>(true, 16, Entry[]::new);
	// Reused scratch space for the looping k-way merge; never reallocated on the hot path.
	private float[] mergeTimes = new float[16];
	private int[] mergeCycles = new int[16];
	private final AnimationEventStats stats = new AnimationEventStats();

	private AnimationEventListener<T> listener;
	private float stateTime;
	private float timeScale = 1f;
	private boolean paused;

	private Animation.PlayMode scheduledPlayMode;
	private float scheduledFrameDuration = Float.NaN;
	private float cycleDuration;
	private boolean looping;

	public AnimationEventTracker (Animation<T> animation) {
		this(animation, null);
	}

	public AnimationEventTracker (Animation<T> animation, AnimationEventListener<T> listener) {
		if (animation == null) throw new IllegalArgumentException("animation cannot be null.");
		this.animation = animation;
		this.listener = listener;
	}

	/** Convenience constructor adding one frame-anchored event. */
	public AnimationEventTracker (Animation<T> animation, int eventFrame, T payload, AnimationEventListener<T> listener) {
		this(animation, listener);
		addEvent(new AnimationEvent<T>(animation, eventFrame, payload));
	}

	/** Adds an event point. Events must reference this tracker's animation. The internal table is rebuilt lazily on the
	 * next settle, so adding events outside the hot path costs nothing per frame. */
	public void addEvent (AnimationEvent<T> event) {
		if (event == null) throw new IllegalArgumentException("event cannot be null.");
		if (event.getAnimation() != animation) {
			throw new IllegalArgumentException("event belongs to a different animation instance.");
		}
		events.add(event);
		rows.add(new AnimationEventRow<T>(event));
		invalidateSchedule();
	}

	public void removeEvent (AnimationEvent<T> event) {
		int index = events.indexOf(event, true);
		if (index >= 0) {
			events.removeIndex(index);
			rows.removeIndex(index);
			invalidateSchedule();
		}
	}

	public void clearEvents () {
		events.clear();
		rows.clear();
		invalidateSchedule();
	}

	private void invalidateSchedule () {
		scheduledPlayMode = null;
		scheduledFrameDuration = Float.NaN;
	}

	/** Advances the animation's state time by {@code deltaTime * timeScale} and then settles the event table. Does
	 * nothing while paused or when the delta is zero.
	 * @return the number of events fired by this frame advance. */
	public int update (float deltaTime) {
		if (paused || deltaTime == 0f) return 0;
		return settle(stateTime + deltaTime * timeScale);
	}

	/** Moves the state time to {@code targetStateTime} and settles the table against the previous state time. A forward
	 * jump replays every missed event exactly once (catch-up); a backward jump re-arms the event points that lie in the
	 * future again without firing. This is the hook to use after an explicit seek/teleport.
	 * @return the number of events fired (replayed) by the jump. */
	public int settle (float targetStateTime) {
		float previousStateTime = stateTime;
		stateTime = targetStateTime;
		if (targetStateTime < previousStateTime) {
			rearmAfterRewind(targetStateTime);
			return 0;
		}
		if (targetStateTime == previousStateTime) return 0;
		return settleRange(targetStateTime);
	}

	/** Recomputes the scheduled entries for the current {@link Animation.PlayMode} and frame duration, then fires every
	 * event point reached up to {@code toStateTime}, in ascending scheduled order. Points whose cursor is already past
	 * the target are skipped, so each occurrence fires exactly once. */
	private int settleRange (float toStateTime) {
		ensureScheduled();
		int fired = 0;
		Entry[] items = entries.items;
		if (!looping) {
			for (int i = 0, n = entries.size; i < n; i++) {
				Entry entry = items[i];
				if (entry.lastScheduledTime != Float.NEGATIVE_INFINITY) continue;
				float clampedEnd = Math.min(toStateTime, cycleDuration);
				if (!reached(entry.offset, clampedEnd)) continue;
				entry.lastScheduledTime = entry.offset;
				boolean caughtUp = isCaughtUp(entry.offset, clampedEnd);
				fire(entry, entry.offset, clampedEnd, caughtUp);
				fired++;
			}
			stats.recordSettle(fired);
			return fired;
		}

		// Looping: k-way merge over the per-entry cycle cursors. Entries are sorted by their
		// cycle-relative offset, so repeatedly picking the smallest next scheduled time yields
		// the globally correct firing order (including both ping-pong directions) without sorting.
		ensureMergeCapacity(entries.size);
		float[] nextTime = mergeTimes;
		int[] nextCycle = mergeCycles;
		for (int i = 0, n = entries.size; i < n; i++) {
			Entry entry = items[i];
			int cycle = entry.lastScheduledTime == Float.NEGATIVE_INFINITY ? 0
				: (int)Math.round((entry.lastScheduledTime - entry.offset) / cycleDuration) + 1;
			nextCycle[i] = cycle;
			nextTime[i] = entry.offset + cycle * cycleDuration;
		}
		float endBound = toStateTime + tolerance(toStateTime);
		while (true) {
			int best = -1;
			for (int i = 0, n = entries.size; i < n; i++) {
				if (nextTime[i] > endBound) continue;
				if (best == -1 || Float.compare(nextTime[i], nextTime[best]) < 0) best = i;
			}
			if (best == -1) break;
			Entry entry = items[best];
			float scheduledTime = nextTime[best];
			boolean caughtUp = isCaughtUp(scheduledTime, toStateTime);
			entry.lastScheduledTime = scheduledTime;
			fire(entry, scheduledTime, toStateTime, caughtUp);
			nextCycle[best]++;
			nextTime[best] = entry.offset + nextCycle[best] * cycleDuration;
			fired++;
		}
		stats.recordSettle(fired);
		return fired;
	}

	private void fire (Entry entry, float scheduledTime, float actualTime, boolean caughtUp) {
		AnimationEventRow<T> row = rows.get(entry.rowIndex);
		row.triggered = true;
		row.firedCycle = looping ? (int)Math.round((scheduledTime - entry.offset) / cycleDuration) : 0;
		row.lastScheduledTime = scheduledTime;
		row.lastActualTime = actualTime;
		float deviation = actualTime - scheduledTime;
		stats.recordFiring(deviation, caughtUp);
		if (listener != null) listener.onEvent(events.get(entry.rowIndex), this, scheduledTime, actualTime, caughtUp);
	}

	/** Re-arms entries whose next scheduled point is strictly after {@code targetStateTime}, so a seek backwards makes
	 * those events fire again on the next forward advance. */
	private void rearmAfterRewind (float targetStateTime) {
		ensureScheduled();
		Entry[] items = entries.items;
		for (int i = 0, n = entries.size; i < n; i++) {
			Entry entry = items[i];
			// Point the cursor at the latest occurrence that is already in the past, so the
			// next forward advance fires the following occurrence rather than replaying this one.
			entry.lastScheduledTime = looping && targetStateTime >= entry.offset
				? entry.offset + (int)Math.floor((targetStateTime - entry.offset) / cycleDuration) * cycleDuration
				: Float.NEGATIVE_INFINITY;
			AnimationEventRow<T> row = rows.get(entry.rowIndex);
			row.triggered = entry.lastScheduledTime != Float.NEGATIVE_INFINITY;
			row.firedCycle = entry.lastScheduledTime == Float.NEGATIVE_INFINITY ? -1
				: (int)Math.floor((targetStateTime - entry.offset) / cycleDuration);
		}
	}

	private static float tolerance (float time) {
		return TOLERANCE * Math.max(1f, Math.abs(time));
	}

	private static boolean reached (float offset, float time) {
		return offset <= time + tolerance(time);
	}

	/** A firing is a catch-up replay when the frame boundary that should have sampled the point was skipped: the
	 * sampling deviation is one frame duration or more. A normal frame step overshoots by strictly less than a frame
	 * (the point is first reached within the current step), so its deviation stays below this threshold. */
	private boolean isCaughtUp (float scheduledTime, float actualTime) {
		return actualTime - scheduledTime >= animation.getFrameDuration() - tolerance(actualTime);
	}

	/** Rebuilds the cycle-relative scheduled entries. All allocation happens here and only when the play mode or the
	 * frame duration changed since the last settle. */
	private void ensureScheduled () {
		Animation.PlayMode playMode = animation.getPlayMode();
		float frameDuration = animation.getFrameDuration();
		if (playMode == scheduledPlayMode && frameDuration == scheduledFrameDuration) return;
		scheduledPlayMode = playMode;
		scheduledFrameDuration = frameDuration;
		looping = playMode == Animation.PlayMode.LOOP || playMode == Animation.PlayMode.LOOP_REVERSED
			|| playMode == Animation.PlayMode.LOOP_PINGPONG || playMode == Animation.PlayMode.LOOP_RANDOM;
		entries.clear();
		int frameCount = animation.getKeyFrames().length;
		float duration = frameDuration * frameCount;
		switch (playMode) {
		case LOOP_PINGPONG: {
			cycleDuration = frameDuration * (frameCount * 2 - 2);
			for (int i = 0; i < events.size; i++) {
				AnimationEvent<T> event = events.get(i);
				float localTime = event.getLocalTime();
				addEntry(i, localTime);
				float reverseOffset = cycleDuration - localTime;
				if (reverseOffset != localTime) addEntry(i, reverseOffset);
			}
			break;
		}
		case REVERSED:
		case LOOP_REVERSED: {
			cycleDuration = duration;
			for (int i = 0; i < events.size; i++) {
				addEntry(i, duration - events.get(i).getLocalTime());
			}
			break;
		}
		default: {
			// NORMAL, LOOP and LOOP_RANDOM share the forward time line; random frame
			// selection changes which frame is shown, not when event points are reached.
			cycleDuration = duration;
			for (int i = 0; i < events.size; i++) {
				addEntry(i, events.get(i).getLocalTime());
			}
			break;
		}
		}
		insertionSortEntries();
		for (Entry entry : entries) {
			entry.lastScheduledTime = Float.NEGATIVE_INFINITY;
		}
		for (AnimationEventRow<T> row : rows) {
			row.triggered = false;
			row.firedCycle = -1;
		}
	}

	private void addEntry (int rowIndex, float offset) {
		entries.add(new Entry(rowIndex, offset));
	}

	private void ensureMergeCapacity (int size) {
		if (mergeTimes.length >= size) return;
		int capacity = Math.max(size, mergeTimes.length * 2);
		float[] grownTimes = new float[capacity];
		int[] grownCycles = new int[capacity];
		System.arraycopy(mergeTimes, 0, grownTimes, 0, mergeTimes.length);
		System.arraycopy(mergeCycles, 0, grownCycles, 0, mergeCycles.length);
		mergeTimes = grownTimes;
		mergeCycles = grownCycles;
	}

	private void insertionSortEntries () {
		Entry[] items = entries.items;
		for (int i = 1; i < entries.size; i++) {
			Entry key = items[i];
			int j = i - 1;
			while (j >= 0 && Float.compare(items[j].offset, key.offset) > 0) {
				items[j + 1] = items[j];
				j--;
			}
			items[j + 1] = key;
		}
	}

	/** Resets the state time, all triggered flags and the statistics, as if the tracker had never advanced. */
	public void reset () {
		stateTime = 0f;
		stats.reset();
		invalidateSchedule();
		ensureScheduled();
	}

	public Animation<T> getAnimation () {
		return animation;
	}

	public AnimationEventListener<T> getListener () {
		return listener;
	}

	public void setListener (AnimationEventListener<T> listener) {
		this.listener = listener;
	}

	public float getStateTime () {
		return stateTime;
	}

	/** @see #settle(float) */
	public void setStateTime (float stateTime) {
		settle(stateTime);
	}

	public float getTimeScale () {
		return timeScale;
	}

	/** Multiplies every delta passed to {@link #update(float)}. A value other than 1 slows down or speeds up the
	 * animation without affecting per-event deviation measurements; a negative value makes updates seek backwards. */
	public void setTimeScale (float timeScale) {
		this.timeScale = timeScale;
	}

	public boolean isPaused () {
		return paused;
	}

	/** While paused, {@link #update(float)} keeps the state time fixed and no event can fire. Settling via
	 * {@link #settle(float)} remains available for explicit seeks. */
	public void setPaused (boolean paused) {
		this.paused = paused;
	}

	/** @return the key frame index the underlying animation samples at the current state time. */
	public int getCurrentFrameNumber () {
		return animation.getKeyFrameIndex(stateTime);
	}

	/** @return the live <em>animation &rarr; event point &rarr; frame number &rarr; triggered</em> table. The returned
	 *         array and rows are reused across frames. */
	public Array<AnimationEventRow<T>> getEventTable () {
		ensureScheduled();
		return rows;
	}

	public AnimationEventStats getStats () {
		return stats;
	}
}
