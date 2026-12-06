package com.badlogic.gdx.net.input;

import com.badlogic.gdx.utils.IntMap;

/** Batches sampled inputs per client and compensates dropped frames before upload.
 * <p>
 * Clients sample their input every frame but may only send every n-th frame (depending on their frame rate), so samples
 * arrive in bursts, out of order, or not at all. For every client this batcher keeps a table of
 * {@code (client, frame sequence, input sample, filled flag)} rows in a ring buffer indexed by frame sequence number.
 * {@link #pack(int, int, InputBatch)} turns the oldest unpacked frames into an {@link InputBatch} right before upload;
 * frames without a real sample are filled with the previous frame's input and marked as filled. A real sample that
 * arrives late for an already filled frame overwrites it and clears the filled flag.
 * <p>
 * Frame sequence numbers are 16 bit and wrap around; all comparisons use serial number arithmetic, so a window of at
 * most 32768 frames is unambiguous.
 * @see InputBatch */
public class InputFrameBatcher {
	/** frame sequence numbers wrap at 2^16 */
	public static final int SEQUENCE_MODULUS = 1 << 16;
	/** default number of frames kept per client for reordering and late arrivals */
	public static final int DEFAULT_WINDOW_SIZE = 1024;

	private static final int FLAG_OCCUPIED = 1;
	private static final int FLAG_FILLED = 2;

	private final IntMap<ClientBuffer> clients = new IntMap<ClientBuffer>();
	private final int windowSize;
	private final int mask;

	public InputFrameBatcher () {
		this(DEFAULT_WINDOW_SIZE);
	}

	/** @param windowSize frames kept per client for reordering and late arrivals; power of two, at most 32768 */
	public InputFrameBatcher (int windowSize) {
		if (windowSize < 2 || (windowSize & (windowSize - 1)) != 0 || windowSize > SEQUENCE_MODULUS / 2)
			throw new IllegalArgumentException("windowSize must be a power of two between 2 and " + SEQUENCE_MODULUS / 2 + ": "
				+ windowSize);
		this.windowSize = windowSize;
		this.mask = windowSize - 1;
	}

	/** Records a real input sample for a client frame. If the frame was previously filled by {@link #pack}, the real
	 * sample replaces the fill and clears the filled flag.
	 * @return false if the frame is outside the reordering window (too far ahead of the newest frame, or so old its slot
	 *         was reused) and the sample was dropped */
	public boolean put (int clientId, short frameSeq, InputSample sample) {
		if (sample == null) throw new IllegalArgumentException("sample cannot be null");
		ClientBuffer buffer = clients.get(clientId);
		if (buffer == null) {
			buffer = new ClientBuffer(windowSize, mask);
			clients.put(clientId, buffer);
		}
		return buffer.put(frameSeq, sample);
	}

	/** Packs up to {@code maxFrames} frames for a client, starting at the oldest unpacked frame, and advances the pack
	 * head past them. Missing frames are filled with the previous frame's input and marked filled in both the batch and
	 * the client table.
	 * @return the number of frames written to {@code out} */
	public int pack (int clientId, int maxFrames, InputBatch out) {
		ClientBuffer buffer = clients.get(clientId);
		if (buffer == null || !buffer.started || maxFrames <= 0) return 0;
		int available = (short)(buffer.latestSeq - buffer.headSeq) + 1;
		if (available <= 0) return 0;
		int count = Math.min(available, maxFrames);
		fillRange(clientId, buffer, buffer.headSeq, count, out);
		buffer.headSeq = (short)(buffer.headSeq + count);
		return count;
	}

	/** Packs an arbitrary range of frames without advancing the pack head. Used to re-send a range, which picks up real
	 * samples that overwrote fills since the original pack.
	 * @return the number of frames written to {@code out} */
	public int packRange (int clientId, short startSeq, int frameCount, InputBatch out) {
		ClientBuffer buffer = clients.get(clientId);
		if (buffer == null || !buffer.started || frameCount <= 0) return 0;
		fillRange(clientId, buffer, startSeq, frameCount, out);
		return frameCount;
	}

	/** Returns true if the given frame currently holds a filled (not real) sample. */
	public boolean isFilled (int clientId, short frameSeq) {
		ClientBuffer buffer = clients.get(clientId);
		if (buffer == null) return false;
		int index = frameSeq & buffer.mask;
		return buffer.seqs[index] == frameSeq
			&& (buffer.flags[index] & (FLAG_OCCUPIED | FLAG_FILLED)) == (FLAG_OCCUPIED | FLAG_FILLED);
	}

	/** Copies the stored sample (real or filled) for the given frame into {@code out}.
	 * @return false if the frame is not present in the client table */
	public boolean getSample (int clientId, short frameSeq, InputSample out) {
		ClientBuffer buffer = clients.get(clientId);
		if (buffer == null) return false;
		int index = frameSeq & buffer.mask;
		if (buffer.seqs[index] != frameSeq || (buffer.flags[index] & FLAG_OCCUPIED) == 0) return false;
		out.set(buffer.keys[index], buffer.xs[index], buffer.ys[index]);
		return true;
	}

	/** Returns the sequence number of the next frame {@link #pack} will emit, or 0 if the client is unknown. */
	public short getHeadSeq (int clientId) {
		ClientBuffer buffer = clients.get(clientId);
		return buffer == null ? 0 : buffer.headSeq;
	}

	public void removeClient (int clientId) {
		clients.remove(clientId);
	}

	public void clear () {
		clients.clear();
	}

	private void fillRange (int clientId, ClientBuffer buffer, short startSeq, int count, InputBatch out) {
		out.ensureCapacity(count);
		out.clientId = clientId;
		out.baseSeq = startSeq;
		out.count = count;

		int mask = buffer.mask;
		// seed the fill chain with the frame right before the range, if known
		short beforeSeq = (short)(startSeq - 1);
		int beforeIndex = beforeSeq & mask;
		boolean prevKnown = buffer.seqs[beforeIndex] == beforeSeq && (buffer.flags[beforeIndex] & FLAG_OCCUPIED) != 0;
		int prevKeys = prevKnown ? buffer.keys[beforeIndex] : 0;
		float prevX = prevKnown ? buffer.xs[beforeIndex] : 0f;
		float prevY = prevKnown ? buffer.ys[beforeIndex] : 0f;

		for (int i = 0; i < count; i++) {
			short seq = (short)(startSeq + i);
			int index = seq & mask;
			if (buffer.seqs[index] == seq && (buffer.flags[index] & FLAG_OCCUPIED) != 0) {
				out.keys[i] = buffer.keys[index];
				out.xs[i] = buffer.xs[index];
				out.ys[i] = buffer.ys[index];
				out.filled[i] = (buffer.flags[index] & FLAG_FILLED) != 0;
			} else {
				// dropped frame: replay the previous input and mark it as filled
				out.keys[i] = prevKeys;
				out.xs[i] = prevX;
				out.ys[i] = prevY;
				out.filled[i] = true;
				buffer.seqs[index] = seq;
				buffer.keys[index] = prevKeys;
				buffer.xs[index] = prevX;
				buffer.ys[index] = prevY;
				buffer.flags[index] = FLAG_OCCUPIED | FLAG_FILLED;
			}
			prevKeys = out.keys[i];
			prevX = out.xs[i];
			prevY = out.ys[i];
		}
	}

	/** Per-client ring buffer of {@code (frame sequence, input sample, filled flag)} rows indexed by sequence number. */
	private static class ClientBuffer {
		final short[] seqs;
		final int[] keys;
		final float[] xs;
		final float[] ys;
		final byte[] flags;
		final int mask;
		boolean started;
		/** next frame to pack */
		short headSeq;
		/** newest frame seen so far */
		short latestSeq;

		ClientBuffer (int windowSize, int mask) {
			seqs = new short[windowSize];
			keys = new int[windowSize];
			xs = new float[windowSize];
			ys = new float[windowSize];
			flags = new byte[windowSize];
			this.mask = mask;
		}

		boolean put (short seq, InputSample sample) {
			int index = seq & mask;
			if ((flags[index] & FLAG_OCCUPIED) != 0 && seqs[index] == seq) {
				// real input replaces a filled (or duplicate) slot
				keys[index] = sample.keys;
				xs[index] = sample.x;
				ys[index] = sample.y;
				flags[index] = FLAG_OCCUPIED;
				return true;
			}
			if (!started) {
				started = true;
				headSeq = seq;
				latestSeq = seq;
			} else {
				int ahead = (short)(seq - latestSeq);
				if (ahead > 0) {
					if (ahead >= seqs.length) return false; // beyond the reordering window
					latestSeq = seq;
				} else {
					int behind = (short)(headSeq - seq);
					if (behind >= seqs.length) return false; // too old, its slot was reused
				}
			}
			seqs[index] = seq;
			keys[index] = sample.keys;
			xs[index] = sample.x;
			ys[index] = sample.y;
			flags[index] = FLAG_OCCUPIED;
			return true;
		}
	}
}
