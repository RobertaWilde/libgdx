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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AnimationEventManagerTest {

	static int totalFired;

	static final AnimationEventListener<String> listener = new AnimationEventListener<String>() {
		public void onEvent (AnimationEvent<String> event, AnimationEventTracker<String> tracker, float scheduledTime,
			float actualTime, boolean caughtUp) {
			totalFired++;
		}
	};

	private AnimationEventManager<String> createManager (int trackerCount, int eventsPerTracker) {
		AnimationEventManager<String> manager = new AnimationEventManager<String>();
		for (int i = 0; i < trackerCount; i++) {
			Animation<String> animation = new Animation<String>(0.1f, "f0", "f1", "f2", "f3", "f4", "f5", "f6", "f7");
			animation.setPlayMode(Animation.PlayMode.LOOP);
			AnimationEventTracker<String> tracker = new AnimationEventTracker<String>(animation, listener);
			for (int j = 0; j < eventsPerTracker; j++) {
				tracker.addEvent(new AnimationEvent<String>(animation, j, "e" + j));
			}
			manager.add(tracker);
		}
		return manager;
	}

	@Test
	public void updatesAllTrackersAndAggregatesStats () {
		totalFired = 0;
		AnimationEventManager<String> manager = createManager(10, 2);

		int fired = manager.update(0.25f); // crosses frame 0 (0.0) and frame 1 (0.1) for every tracker
		assertEquals(20, fired);
		assertEquals(20, totalFired);

		AnimationEventStats stats = manager.collectStats();
		assertEquals(20, stats.getEventCount());
		assertEquals(10, manager.getTrackers().size);

		AnimationEventStats reused = manager.collectStats(new AnimationEventStats());
		assertEquals(20, reused.getEventCount());
	}

	@Test
	public void pausedTrackersAreSkipped () {
		totalFired = 0;
		AnimationEventManager<String> manager = createManager(5, 1);
		manager.getTrackers().get(0).setPaused(true);

		assertEquals(4, manager.update(0.5f));
		assertEquals(4, totalFired);
	}

	/**
	 * Performance gate: settling one frame across 1000 animations (two sampled event points each) must stay below one
	 * millisecond on average. The assertion uses the median of several measured frames and a relaxed CI ceiling; run
	 * with {@code -Danimation.event.budget.ms=...} to override.
	 */
	@Test
	public void oneFrameSettleOf1000AnimationsStaysUnderOneMillisecond () {
		AnimationEventManager<String> manager = createManager(1000, 2);

		// Warm up so the JIT sees the hot path and schedules are fully built.
		for (int i = 0; i < 20_000; i++) {
			manager.update(0.016f);
		}

		int frames = 200;
		long[] elapsed = new long[frames];
		for (int i = 0; i < frames; i++) {
			long start = System.nanoTime();
			manager.update(0.016f);
			elapsed[i] = System.nanoTime() - start;
		}
		java.util.Arrays.sort(elapsed);
		double medianMs = elapsed[frames / 2] / 1_000_000.0;
		double p95Ms = elapsed[(int)(frames * 0.95)] / 1_000_000.0;
		double budgetMs = Double.parseDouble(System.getProperty("animation.event.budget.ms", "1.0"));

		System.out.println("1000 trackers, one frame settle: median=" + medianMs + "ms, p95=" + p95Ms + "ms");
		assertTrue("median settle time " + medianMs + "ms exceeded budget " + budgetMs + "ms", medianMs <= budgetMs);
	}
}
