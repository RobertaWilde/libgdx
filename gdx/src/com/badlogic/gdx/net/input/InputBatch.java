package com.badlogic.gdx.net.input;

import java.util.Arrays;

/** A packed run of consecutive frames for one client, ready to be uploaded. Frames are stored in parallel arrays indexed
 * by offset from {@link #baseSeq}; {@link #filled} marks frames that were reconstructed from the previous input because
 * the real sample never arrived. The batch is reused across packs to stay allocation free.
 * @see InputFrameBatcher */
public class InputBatch {
	/** the client these frames belong to */
	public int clientId;
	/** frame sequence number of the first frame in this batch */
	public short baseSeq;
	/** number of valid frames in the arrays */
	public int count;
	/** pressed keys/buttons bitmask per frame */
	public int[] keys = new int[0];
	/** primary pointer/axis position per frame */
	public float[] xs = new float[0];
	public float[] ys = new float[0];
	/** true when the frame was filled with the previous input instead of a real sample */
	public boolean[] filled = new boolean[0];

	/** Returns the frame sequence number of the frame at the given index, wraparound aware. */
	public short seqAt (int index) {
		return (short)(baseSeq + index);
	}

	public void ensureCapacity (int capacity) {
		if (keys.length >= capacity) return;
		keys = Arrays.copyOf(keys, capacity);
		xs = Arrays.copyOf(xs, capacity);
		ys = Arrays.copyOf(ys, capacity);
		filled = Arrays.copyOf(filled, capacity);
	}

	public void clear () {
		count = 0;
	}
}
