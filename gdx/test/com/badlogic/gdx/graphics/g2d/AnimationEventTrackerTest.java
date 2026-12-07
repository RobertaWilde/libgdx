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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.badlogic.gdx.utils.Array;

import org.junit.Test;

public class AnimationEventTrackerTest {

	static class RecordingListener implements AnimationEventListener<String> {
		final StringBuilder log = new StringBuilder();
		int fired;
		int caughtUp;
		float lastScheduled = Float.NaN;
		float lastActual = Float.NaN;

		public void onEvent (AnimationEvent<String> event, AnimationEventTracker<String> tracker, float scheduledTime,
			float actualTime, boolean wasCaughtUp) {
			log.append(event.getPayload()).append('@').append(scheduledTime).append(' ');
			fired++;
			if (wasCaughtUp) caughtUp++;
			lastScheduled = scheduledTime;
			lastActual = actualTime;
		}
	}

	private Animation<String> animation (int frames, float frameDuration, Animation.PlayMode mode) {
		String[] keyFrames = new String[frames];
		for (int i = 0; i < frames; i++)
			keyFrames[i] = "frame" + i;
		Animation<String> animation = new Animation<String>(frameDuration, keyFrames);
		animation.setPlayMode(mode);
		return animation;
	}

	@Test
	public void firesAtExactFrameSampledPoint () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "step"));

		// The frame 1 event point is sampled exactly when state time reaches 0.1.
		assertEquals(1, tracker.update(0.1f));
		assertEquals(0.1f, listener.lastScheduled, 0f);
		assertEquals(0.1f, listener.lastActual, 0f);
		assertEquals(0, listener.caughtUp);
		assertTrue(tracker.getEventTable().get(0).isTriggered());
	}

	@Test
	public void multipleEventsWithinOneFrameFireInOrder () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "first"));
		tracker.addEvent(new AnimationEvent<String>(animation, 2, "third"));
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "second"));

		// One frame step crosses all three event points at once; they must fire in scheduled order.
		int fired = tracker.update(0.35f);
		assertEquals(3, fired);
		assertEquals("first@0.0 second@0.1 third@0.2 ", listener.log.toString());
		assertEquals(3, tracker.getStats().getMaxEventsInOneSettle());
	}

	@Test
	public void crossFrameCompensationReplaysMissedEventOnce () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "step"));

		// A long frame skips past the frame 0 event point (0.0): it must still fire exactly once.
		assertEquals(1, tracker.update(0.25f));
		assertEquals(0.0f, listener.lastScheduled, 0f);
		assertEquals(0.25f, listener.lastActual, 0f);
		// The 0.25 overshoot is larger than one frame (0.1), so this is a catch-up replay.
		assertEquals(1, listener.caughtUp);
		assertEquals(0, tracker.update(0.05f));
		assertEquals(1, listener.fired);

		// Registering an event whose point is already in the past, then advancing, replays it
		// as catch-up because the frame boundary that should have sampled it was skipped.
		AnimationEventTracker<String> jumping = new AnimationEventTracker<String>(animation, new RecordingListener());
		RecordingListener jumpListener = (RecordingListener)jumping.getListener();
		jumping.settle(0.15f); // advance before any event exists
		jumping.addEvent(new AnimationEvent<String>(animation, 1, "late")); // point 0.1 now overdue
		assertEquals(1, jumping.settle(0.2f));
		assertEquals(1, jumpListener.caughtUp);
	}

	@Test
	public void pausedAnimationDoesNotAdvanceOrFire () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "step"));

		tracker.setPaused(true);
		assertEquals(0, tracker.update(0.5f));
		assertEquals(0f, tracker.getStateTime(), 0f);
		assertFalse(tracker.getEventTable().get(0).isTriggered());

		tracker.setPaused(false);
		assertEquals(1, tracker.update(0.05f));
	}

	@Test
	public void timeScaleOtherThanOneScalesStateTime () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 2, "step"));
		tracker.setTimeScale(0.5f);

		tracker.update(0.2f); // advances 0.1 of state time; the frame 2 point is at 0.2
		assertEquals(0.1f, tracker.getStateTime(), 0f);
		assertEquals(0, listener.fired);
		tracker.update(0.2f); // state time exactly 0.2 -> the point fires now
		assertEquals(1, listener.fired);
		assertEquals(0.2f, listener.lastScheduled, 0f);
	}

	@Test
	public void timeScaleDoesNotDistortDeviationMeasurement () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "step"));
		tracker.setTimeScale(2f);

		tracker.update(0.1f); // state time advances 0.2; the 0.0 point fires with 0.2 state-time deviation
		assertEquals(0.2f, listener.lastActual - listener.lastScheduled, 1e-7f);
		assertEquals(0.2f, tracker.getStats().getMaxDeviation(), 1e-7f);
	}

	@Test
	public void eventExactlyOnLastFrameFiresOnceAndNoLater () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 3, "end"));

		assertEquals(1, tracker.update(0.3f));
		assertEquals(0.3f, listener.lastScheduled, 0f);
		// Further updates after the non-looping animation finished must not re-fire.
		assertEquals(0, tracker.update(1f));
		assertEquals(0, tracker.update(1f));
		assertEquals(1, listener.fired);
	}

	@Test
	public void lastFrameEventReachedExactlyAtAnimationDuration () {
		Animation<String> animation = animation(2, 0.25f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "end")); // scheduled at 0.25

		// Sampling the exact duration value (the boundary after the last frame) still fires it.
		assertEquals(1, tracker.settle(0.5f));
		assertEquals(0.25f, listener.lastScheduled, 0f);
		assertEquals(0.5f, listener.lastActual, 0f);
	}

	@Test
	public void singleFrameAnimationFiresItsOnlyEvent () {
		Animation<String> animation = animation(1, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "only"));

		assertEquals(1, tracker.update(0.1f));
		assertEquals(1, listener.fired);
		assertEquals(0, tracker.update(0.1f));
	}

	@Test(expected = IllegalArgumentException.class)
	public void eventFrameOutsideAnimationIsRejected () {
		Animation<String> animation = animation(3, 0.1f, Animation.PlayMode.NORMAL);
		new AnimationEvent<String>(animation, 3, "bad");
	}

	@Test(expected = IllegalArgumentException.class)
	public void eventFromOtherAnimationIsRejected () {
		Animation<String> first = animation(3, 0.1f, Animation.PlayMode.NORMAL);
		Animation<String> second = animation(3, 0.1f, Animation.PlayMode.NORMAL);
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(first);
		tracker.addEvent(new AnimationEvent<String>(second, 0, "foreign"));
	}

	@Test
	public void atTimeFactoryClampsToLastFrame () {
		Animation<String> animation = animation(3, 0.1f, Animation.PlayMode.NORMAL);
		AnimationEvent<String> event = AnimationEvent.atTime(animation, 0.99f, "late");
		assertEquals(2, event.getFrame());
		assertEquals(0.2f, event.getLocalTime(), 1e-7f);
	}

	@Test
	public void loopReArmsAndFiresEveryCycle () {
		Animation<String> animation = animation(3, 0.1f, Animation.PlayMode.LOOP);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "step"));

		// Frame 1 point fires at 0.1 (cycle 0) and again at 0.4 (cycle 1).
		tracker.update(0.55f);
		assertEquals(2, listener.fired);
		assertEquals(0.4f, listener.lastScheduled, 0f);
		AnimationEventRow<String> row = tracker.getEventTable().get(0);
		assertTrue(row.isTriggered());
		assertEquals(1, row.getFiredCycle());

		tracker.update(0.05f); // state time 0.6, same cycle, no new firing
		assertEquals(2, listener.fired);
		tracker.update(0.1f); // state time 0.7 -> event cycle 2 at 0.7
		assertEquals(3, listener.fired);
	}

	@Test
	public void giantFrameStepReplaysEverySkippedLoopCycle () {
		Animation<String> animation = animation(3, 0.1f, Animation.PlayMode.LOOP);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "step")); // period 0.3, point at 0.1

		// A single step from 0 to 1.0 crosses the point at 0.1, 0.4, 0.7 and 1.0.
		assertEquals(4, tracker.settle(1.0f));
		assertEquals(4, listener.fired);
		// The 1.0 occurrence lands exactly on the sampled boundary; the other three overshoot it by
		// more than one frame, so they are replays of skipped frame boundaries.
		assertEquals(3, listener.caughtUp);
	}

	@Test
	public void reverseModesScheduleFromEnd () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.REVERSED);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		// Frame 1 event (forward time 0.1) is reached backwards at 0.4 - 0.1 = 0.3.
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "step"));

		assertEquals(0, tracker.update(0.25f));
		assertEquals(1, tracker.update(0.1f));
		assertEquals(0.3f, listener.lastScheduled, 0f);
	}

	@Test
	public void pingPongFiresOnBothDirections () {
		Animation<String> animation = animation(3, 0.1f, Animation.PlayMode.LOOP_PINGPONG);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		// Frame 1 point is hit forward at 0.1 and backward at cycleLength 0.4 - 0.1 = 0.3.
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "step"));

		tracker.update(0.35f);
		assertEquals(2, listener.fired);
		assertEquals(0.3f, listener.lastScheduled, 0f);
	}

	@Test
	public void rewindReArmsEventsWithoutFiring () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "step"));

		tracker.update(0.2f);
		assertEquals(1, listener.fired);
		assertTrue(tracker.getEventTable().get(0).isTriggered());

		tracker.settle(0.05f); // seek back before the 0.1 event point
		assertEquals(1, listener.fired);
		assertFalse(tracker.getEventTable().get(0).isTriggered());
		assertEquals(1, tracker.update(0.1f)); // fires again at 0.1
		assertEquals(2, listener.fired);
	}

	@Test
	public void deviationStatsAreCollected () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.LOOP);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "a"));
		tracker.addEvent(new AnimationEvent<String>(animation, 2, "b"));

		// a fires at 0.0 with deviation 0.25 (overshoot > one frame -> catch-up); b at 0.2 with deviation 0.05.
		tracker.update(0.25f);
		AnimationEventStats stats = tracker.getStats();
		assertEquals(2, stats.getEventCount());
		assertEquals(1, stats.getCaughtUpCount());
		assertEquals(0.25f, stats.getMaxDeviation(), 1e-7f);
		assertEquals(0.15f, stats.getAverageDeviation(), 1e-7f);
		assertTrue(stats.getDeviationStandardDeviation() > 0f);

		// An event added while its current-cycle point is already overdue is replayed as catch-up.
		tracker.addEvent(new AnimationEvent<String>(animation, 1, "c")); // point 0.1, already past at state 0.25
		tracker.update(0.1f);
		assertTrue("expected replayed events, got " + stats.getCaughtUpCount(), stats.getCaughtUpCount() > 0);
	}

	@Test
	public void eventTableExposesFrameAndTriggeredState () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation);
		tracker.addEvent(new AnimationEvent<String>(animation, 0, "a"));
		tracker.addEvent(new AnimationEvent<String>(animation, 3, "b"));

		Array<AnimationEventRow<String>> table = tracker.getEventTable();
		assertEquals(2, table.size);
		assertEquals(0, table.get(0).getEvent().getFrame());
		assertEquals(3, table.get(1).getEvent().getFrame());
		assertFalse(table.get(0).isTriggered());

		tracker.update(0.05f);
		assertTrue(table.get(0).isTriggered());
		assertFalse(table.get(1).isTriggered());
	}

	@Test
	public void subFrameOffsetSchedulesBetweenFrames () {
		Animation<String> animation = animation(4, 0.1f, Animation.PlayMode.NORMAL);
		RecordingListener listener = new RecordingListener();
		AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
		tracker.addEvent(new AnimationEvent<String>(animation, 1, 0.5f, "half"));

		assertEquals(0, tracker.update(0.14f));
		assertEquals(1, tracker.update(0.02f)); // state time 0.16 crosses 0.15
		assertEquals(0.15f, listener.lastScheduled, 0f);
	}
}
