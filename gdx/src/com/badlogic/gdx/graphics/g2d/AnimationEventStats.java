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
 * Sampling deviation statistics collected by {@link AnimationEventTracker} and aggregated by
 * {@link AnimationEventManager}. All times are in animation state time seconds (the time line after time scaling, so a
 * time scale other than 1 does not distort the measurements).
 * <p>
 * The deviation of a firing is {@code actualTime - scheduledTime}: {@code 0} when an event lands exactly on its sampled
 * point, positive when a frame step overshoots it. {@link #getMaxDeviation()} therefore answers the "how late can a
 * footstep sound be relative to its animation" question directly. */
public class AnimationEventStats {

	private long eventCount;
	private long caughtUpCount;
	private long settleCount;
	private long maxEventsInOneSettle;
	private float totalDeviation;
	private float totalSquaredDeviation;
	private float maxDeviation;

	/** Records a single firing.
	 * @param deviation {@code actualTime - scheduledTime}, always {@code >= 0}.
	 * @param caughtUp whether the firing is a replay of a previously missed event. */
	public void recordFiring (float deviation, boolean caughtUp) {
		eventCount++;
		if (caughtUp) caughtUpCount++;
		totalDeviation += deviation;
		totalSquaredDeviation += deviation * deviation;
		if (deviation > maxDeviation) maxDeviation = deviation;
	}

	/** Records one {@link AnimationEventTracker#settle(float) settle} call and how many events it produced. */
	public void recordSettle (int eventsFired) {
		settleCount++;
		if (eventsFired > maxEventsInOneSettle) maxEventsInOneSettle = eventsFired;
	}

	/** Adds all counters of {@code other} into this instance. Used by {@link AnimationEventManager} to merge per-animation
	 * statistics without allocating. */
	public void add (AnimationEventStats other) {
		eventCount += other.eventCount;
		caughtUpCount += other.caughtUpCount;
		settleCount += other.settleCount;
		maxEventsInOneSettle = Math.max(maxEventsInOneSettle, other.maxEventsInOneSettle);
		totalDeviation += other.totalDeviation;
		totalSquaredDeviation += other.totalSquaredDeviation;
		maxDeviation = Math.max(maxDeviation, other.maxDeviation);
	}

	public void reset () {
		eventCount = 0;
		caughtUpCount = 0;
		settleCount = 0;
		maxEventsInOneSettle = 0;
		totalDeviation = 0f;
		totalSquaredDeviation = 0f;
		maxDeviation = 0f;
	}

	/** @return total number of event firings, including replays. */
	public long getEventCount () {
		return eventCount;
	}

	/** @return number of firings that were replays of missed events (cross-frame compensation / state time jumps). */
	public long getCaughtUpCount () {
		return caughtUpCount;
	}

	/** @return number of settle passes that have been observed. */
	public long getSettleCount () {
		return settleCount;
	}

	/** @return largest number of events produced by a single settle pass (covers multiple events inside one frame). */
	public long getMaxEventsInOneSettle () {
		return maxEventsInOneSettle;
	}

	/** @return mean sampling deviation in seconds, or 0 when no event has fired yet. */
	public float getAverageDeviation () {
		return eventCount == 0 ? 0f : totalDeviation / eventCount;
	}

	/** @return largest sampling deviation observed so far in seconds. */
	public float getMaxDeviation () {
		return maxDeviation;
	}

	/** @return population standard deviation of the sampling deviation in seconds, or 0 when no event has fired yet. */
	public float getDeviationStandardDeviation () {
		if (eventCount == 0) return 0f;
		float mean = getAverageDeviation();
		float variance = totalSquaredDeviation / eventCount - mean * mean;
		return (float)Math.sqrt(Math.max(0f, variance));
	}

	public String toString () {
		return "AnimationEventStats[events=" + eventCount + ", caughtUp=" + caughtUpCount + ", settles=" + settleCount
			+ ", maxEventsPerSettle=" + maxEventsInOneSettle + ", avgDeviation=" + getAverageDeviation()
			+ ", maxDeviation=" + maxDeviation + ", deviationStdDev=" + getDeviationStandardDeviation() + "]";
	}
}
