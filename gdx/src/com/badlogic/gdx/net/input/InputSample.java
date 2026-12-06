package com.badlogic.gdx.net.input;

/** A single sampled input state for one frame. Samples are mutable and reused to stay allocation free while batching.
 * @see InputFrameBatcher */
public class InputSample {
	/** bitmask of pressed keys/buttons */
	public int keys;
	/** primary pointer/axis position */
	public float x;
	public float y;

	public InputSample () {
	}

	public InputSample (int keys, float x, float y) {
		set(keys, x, y);
	}

	public InputSample set (int keys, float x, float y) {
		this.keys = keys;
		this.x = x;
		this.y = y;
		return this;
	}

	public InputSample set (InputSample other) {
		return set(other.keys, other.x, other.y);
	}

	public void clear () {
		set(0, 0f, 0f);
	}

	@Override
	public boolean equals (Object obj) {
		if (this == obj) return true;
		if (!(obj instanceof InputSample)) return false;
		InputSample other = (InputSample)obj;
		return keys == other.keys && Float.floatToIntBits(x) == Float.floatToIntBits(other.x)
			&& Float.floatToIntBits(y) == Float.floatToIntBits(other.y);
	}

	@Override
	public int hashCode () {
		int result = keys;
		result = 31 * result + Float.floatToIntBits(x);
		result = 31 * result + Float.floatToIntBits(y);
		return result;
	}

	@Override
	public String toString () {
		return "InputSample[keys=" + keys + ", x=" + x + ", y=" + y + "]";
	}
}
