
package com.badlogic.gdx.combat;

/** Inclusive fixed-point bounds for one stat. The bounds are validated when the containing {@link StatRules} is built, and every
 * cached result is clamped to them before it becomes visible. */
public final class StatBounds {
	private final long min;
	private final long max;

	public StatBounds (double min, double max) {
		this(Fixed.fromDouble("stat.min", min), Fixed.fromDouble("stat.max", max));
	}

	public StatBounds (long min, long max) {
		if (min < Fixed.ABSOLUTE_MIN || min > Fixed.ABSOLUTE_MAX) {
			throw StatConfigException.outOfRange("stat.min", min, Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
		}
		if (max < Fixed.ABSOLUTE_MIN || max > Fixed.ABSOLUTE_MAX) {
			throw StatConfigException.outOfRange("stat.max", max, Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
		}
		if (max < min) throw StatConfigException.maxBelowMin("stat", min, max);
		this.min = min;
		this.max = max;
	}

	public long getMin () {
		return min;
	}

	public long getMax () {
		return max;
	}

	public double getMinAsDouble () {
		return Fixed.toDouble(min);
	}

	public double getMaxAsDouble () {
		return Fixed.toDouble(max);
	}

	public long clamp (long value) {
		return Fixed.clamp(value, min, max);
	}

	public boolean contains (long value) {
		return value >= min && value <= max;
	}

	@Override
	public String toString () {
		return "[" + Fixed.toDouble(min) + ", " + Fixed.toDouble(max) + "]";
	}
}
