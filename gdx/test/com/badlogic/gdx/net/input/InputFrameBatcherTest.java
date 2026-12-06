package com.badlogic.gdx.net.input;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

public class InputFrameBatcherTest {
	private static final int CLIENT = 1;

	private InputFrameBatcher batcher;
	private InputBatch batch;

	@Before
	public void setUp () {
		batcher = new InputFrameBatcher();
		batch = new InputBatch();
	}

	@Test
	public void packsContiguousRealInput () {
		for (int i = 0; i < 10; i++)
			assertTrue(batcher.put(CLIENT, (short)i, new InputSample(i, i, i)));

		assertEquals(10, batcher.pack(CLIENT, 100, batch));
		assertEquals(CLIENT, batch.clientId);
		assertEquals(0, batch.baseSeq);
		for (int i = 0; i < 10; i++) {
			assertEquals(i, batch.seqAt(i));
			assertEquals(i, batch.keys[i]);
			assertFalse(batch.filled[i]);
		}
		assertEquals(10, batcher.getHeadSeq(CLIENT));
	}

	/** 整段缺失: only the first and last frame of a segment arrive, everything between is filled. */
	@Test
	public void fillsWholeMissingSegment () {
		batcher.put(CLIENT, (short)0, new InputSample(7, 1f, 2f));
		batcher.put(CLIENT, (short)999, new InputSample(9, 3f, 4f));

		assertEquals(1000, batcher.pack(CLIENT, 1000, batch));
		assertFalse(batch.filled[0]);
		for (int i = 1; i < 999; i++) {
			assertTrue("frame " + i + " should be filled", batch.filled[i]);
			assertEquals(7, batch.keys[i]);
			assertEquals(1f, batch.xs[i], 0f);
			assertEquals(2f, batch.ys[i], 0f);
		}
		assertFalse(batch.filled[999]);
		assertEquals(9, batch.keys[999]);
	}

	/** 乱序到达: samples arriving out of order land in their own frame slots. */
	@Test
	public void handlesOutOfOrderArrival () {
		short[] order = {0, 4, 2, 5, 1, 3};
		for (short seq : order)
			assertTrue(batcher.put(CLIENT, seq, new InputSample(seq, seq, seq)));

		assertEquals(6, batcher.pack(CLIENT, 100, batch));
		for (int i = 0; i < 6; i++) {
			assertEquals(i, batch.keys[i]);
			assertFalse(batch.filled[i]);
		}
	}

	/** 乱序到达: a late sample fills its gap before packing, so only the remaining holes are filled. */
	@Test
	public void lateArrivalPlugsItsOwnGap () {
		batcher.put(CLIENT, (short)0, new InputSample(0, 0f, 0f));
		batcher.put(CLIENT, (short)4, new InputSample(4, 4f, 4f));
		batcher.put(CLIENT, (short)2, new InputSample(2, 2f, 2f));

		assertEquals(5, batcher.pack(CLIENT, 100, batch));
		assertFalse(batch.filled[0]);
		assertTrue(batch.filled[1]);
		assertFalse(batch.filled[2]);
		assertTrue(batch.filled[3]);
		assertFalse(batch.filled[4]);
		assertEquals(2, batch.keys[2]);
	}

	/** 填充帧被后续真实输入覆盖: a real sample arriving after packing replaces the fill. */
	@Test
	public void realInputOverwritesFilledFrame () {
		batcher.put(CLIENT, (short)0, new InputSample(0, 0f, 0f));
		batcher.put(CLIENT, (short)5, new InputSample(5, 5f, 5f));
		assertEquals(6, batcher.pack(CLIENT, 100, batch));
		assertTrue(batch.filled[3]);
		assertTrue(batcher.isFilled(CLIENT, (short)3));

		assertTrue(batcher.put(CLIENT, (short)3, new InputSample(33, 33f, 33f)));
		assertFalse(batcher.isFilled(CLIENT, (short)3));
		InputSample sample = new InputSample();
		assertTrue(batcher.getSample(CLIENT, (short)3, sample));
		assertEquals(new InputSample(33, 33f, 33f), sample);

		// re-packing the range picks up the real sample
		assertEquals(6, batcher.packRange(CLIENT, (short)0, 6, batch));
		assertFalse(batch.filled[3]);
		assertEquals(33, batch.keys[3]);
		assertTrue(batch.filled[1]);
		assertTrue(batch.filled[2]);
		assertTrue(batch.filled[4]);
	}

	/** 帧序号回绕: sequence numbers wrap from 65535 to 0 without breaking order or fills. */
	@Test
	public void handlesSequenceWraparound () {
		short[] seqs = {(short)65533, (short)65534, (short)65535, (short)0, (short)1};
		for (short seq : seqs)
			assertTrue(batcher.put(CLIENT, seq, new InputSample(seq, seq, seq)));

		assertEquals(5, batcher.pack(CLIENT, 100, batch));
		assertEquals((short)65533, batch.baseSeq);
		for (int i = 0; i < 5; i++) {
			assertEquals(seqs[i], batch.seqAt(i));
			assertEquals(seqs[i], batch.keys[i]);
			assertFalse(batch.filled[i]);
		}
		assertEquals(2, batcher.getHeadSeq(CLIENT));
	}

	/** 帧序号回绕: a gap spanning the wrap point is filled with the pre-wrap input. */
	@Test
	public void fillsGapAcrossWraparound () {
		batcher.put(CLIENT, (short)65534, new InputSample(7, 1f, 2f));
		batcher.put(CLIENT, (short)1, new InputSample(9, 3f, 4f));

		assertEquals(4, batcher.pack(CLIENT, 100, batch));
		assertEquals((short)65534, batch.baseSeq);
		assertFalse(batch.filled[0]);
		assertTrue(batch.filled[1]); // 65535
		assertTrue(batch.filled[2]); // 0
		assertFalse(batch.filled[3]); // 1
		assertEquals(7, batch.keys[1]);
		assertEquals(7, batch.keys[2]);
		assertEquals((short)0, batch.seqAt(2));
	}

	@Test
	public void packAdvancesHeadAndRespectsMaxFrames () {
		for (int i = 0; i < 10; i++)
			batcher.put(CLIENT, (short)i, new InputSample(i, i, i));

		assertEquals(4, batcher.pack(CLIENT, 4, batch));
		assertEquals(0, batch.baseSeq);
		assertEquals(4, batcher.getHeadSeq(CLIENT));

		assertEquals(6, batcher.pack(CLIENT, 100, batch));
		assertEquals(4, batch.baseSeq);
		assertEquals(0, batcher.pack(CLIENT, 100, batch));
	}

	@Test
	public void rejectsFramesOutsideWindow () {
		InputFrameBatcher small = new InputFrameBatcher(8);
		assertTrue(small.put(CLIENT, (short)0, new InputSample()));
		assertFalse(small.put(CLIENT, (short)100, new InputSample())); // too far ahead
		for (int i = 1; i < 8; i++)
			assertTrue(small.put(CLIENT, (short)i, new InputSample()));
		assertEquals(8, small.pack(CLIENT, 100, batch));
		assertTrue(small.put(CLIENT, (short)7, new InputSample())); // late real input still accepted
		assertTrue(small.put(CLIENT, (short)8, new InputSample())); // advances the window, reuses slot of frame 0
		assertFalse(small.put(CLIENT, (short)0, new InputSample())); // slot reused by frame 8, frame 0 is gone
	}

	@Test
	public void keepsClientsIsolated () {
		for (int i = 0; i < 3; i++)
			batcher.put(1, (short)i, new InputSample(i, i, i));
		batcher.put(2, (short)0, new InputSample(100, 100f, 100f));

		assertEquals(3, batcher.pack(1, 100, batch));
		assertEquals(1, batch.clientId);
		assertEquals(3, batch.count);

		assertEquals(1, batcher.pack(2, 100, batch));
		assertEquals(2, batch.clientId);
		assertEquals(100, batch.keys[0]);

		assertEquals(0, batcher.pack(3, 100, batch));
	}

	@Test(expected = IllegalArgumentException.class)
	public void rejectsNonPowerOfTwoWindow () {
		new InputFrameBatcher(1000);
	}

	/** 性能门槛: packing 1000 frames (real or filled) stays well under 5 ms. */
	@Test
	public void packsThousandFramesUnderFiveMilliseconds () {
		// warm up the JIT on a separate batcher
		runPackBenchmark(new InputFrameBatcher(2048), new InputBatch(), false);
		runPackBenchmark(new InputFrameBatcher(2048), new InputBatch(), true);

		long realNanos = runPackBenchmark(new InputFrameBatcher(2048), new InputBatch(), false);
		long filledNanos = runPackBenchmark(new InputFrameBatcher(2048), new InputBatch(), true);

		long budget = 5 * 1000 * 1000;
		assertTrue("packing 1000 real frames took " + realNanos + " ns", realNanos < budget);
		assertTrue("packing 1000 filled frames took " + filledNanos + " ns", filledNanos < budget);
	}

	private long runPackBenchmark (InputFrameBatcher benchBatcher, InputBatch out, boolean withGaps) {
		if (withGaps) {
			benchBatcher.put(CLIENT, (short)0, new InputSample(1, 1f, 1f));
			benchBatcher.put(CLIENT, (short)999, new InputSample(2, 2f, 2f));
		} else {
			InputSample sample = new InputSample();
			for (int i = 0; i < 1000; i++)
				benchBatcher.put(CLIENT, (short)i, sample.set(i, i, i));
		}
		long start = System.nanoTime();
		int count = benchBatcher.pack(CLIENT, 1000, out);
		long elapsed = System.nanoTime() - start;
		assertEquals(1000, count);
		return elapsed;
	}
}
