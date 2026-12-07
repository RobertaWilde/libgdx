/*******************************************************************************
 * Copyright 2026 See AUTHORS file.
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

package com.badlogic.gdx.graphics.g3d.socket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.math.Matrix4;

/** Performance gate: recomputing the world transforms of 1000 sockets in one {@link BoneSocketTable#update()}
 * pass must stay within 0.5 ms. The budget can be overridden with {@code -Dbonesocket.update.maxNanos=...} for
 * slow/contended CI machines. The median of several measured single passes is asserted so scheduling spikes do not
 * cause flaky failures; warmup iterations keep JIT and allocation growth out of the measurement. */
public class BoneSocketTablePerformanceTest {
	private static final int SOCKET_COUNT = 1000;
	private static final int BONE_COUNT = 32;
	private static final int WARMUP_ITERATIONS = 50;
	private static final int SAMPLE_ITERATIONS = 31;
	private static final long BUDGET_NANOS = Long.getLong("bonesocket.update.maxNanos", 500_000L);

	@Test
	public void updatesOneThousandSocketsWithinHalfMillis () {
		ModelInstance character = SocketTestSupport.wideCharacter(BONE_COUNT);
		BoneSocketTable table = new BoneSocketTable(character);

		for (int i = 0; i < SOCKET_COUNT; i++) {
			String boneId = "bone_" + (i % BONE_COUNT);
			Matrix4 offset = new Matrix4().setToTranslation((i % 11) * 0.01f, (i % 7) * 0.01f, (i % 5) * 0.01f);
			table.bind("socket_" + i, boneId, offset);
		}
		assertEquals(SOCKET_COUNT, table.size());

		for (int i = 0; i < WARMUP_ITERATIONS; i++)
			table.update();

		long[] samples = new long[SAMPLE_ITERATIONS];
		long totalNanos = 0;
		for (int i = 0; i < SAMPLE_ITERATIONS; i++) {
			long start = System.nanoTime();
			table.update();
			long elapsed = System.nanoTime() - start;
			samples[i] = elapsed;
			totalNanos += elapsed;
		}
		Arrays.sort(samples);
		long medianNanos = samples[SAMPLE_ITERATIONS / 2];
		double medianMillis = medianNanos / 1_000_000.0;
		double averageMillis = (totalNanos / SAMPLE_ITERATIONS) / 1_000_000.0;
		System.out.println("[BoneSocketPerf] " + SOCKET_COUNT + " sockets: median=" + medianMillis + " ms, average="
			+ averageMillis + " ms, budget=" + (BUDGET_NANOS / 1_000_000.0) + " ms");

		assertTrue("median update of " + SOCKET_COUNT + " sockets took " + medianMillis + " ms, budget is "
			+ (BUDGET_NANOS / 1_000_000.0) + " ms (samples ns: " + Arrays.toString(samples) + ")",
			medianNanos <= BUDGET_NANOS);

		for (int i = 0; i < SOCKET_COUNT; i++)
			assertTrue("socket_" + i + " world transform must stay finite",
				SocketAlignmentDetector.isFinite(table.get(i).worldTransform));
	}
}
