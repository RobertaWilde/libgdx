
package com.badlogic.gdx.combat;

/** Integer fixed-point arithmetic used by the settlement engine.
 * <p>
 * Stat values use six decimal places. Percentages are converted to basis points (four decimal places) with exact integer
 * rounding. Recomputing a value always starts from the base and the current modifier set, so rounding never accumulates across
 * ticks. */
final class Fixed {
	static final long SCALE = 1_000_000L;
	static final long PERCENT_SCALE = 10_000L;
	static final long FIXED_PER_BASIS_POINT = SCALE / PERCENT_SCALE;
	static final long ABSOLUTE_MAX = 1_000_000_000L * SCALE;
	static final long ABSOLUTE_MIN = -ABSOLUTE_MAX;

	private Fixed () {
	}

	static long fromDouble (String field, double value) {
		if (Double.isNaN(value) || Double.isInfinite(value)) throw StatConfigException.nonFinite(field, value);
		double scaled = value * SCALE;
		if (scaled > ABSOLUTE_MAX || scaled < ABSOLUTE_MIN) {
			throw StatConfigException.outOfRange(field, value, (double)ABSOLUTE_MIN / SCALE, (double)ABSOLUTE_MAX / SCALE);
		}
		return Math.round(scaled);
	}

	static double toDouble (long value) {
		return value / (double)SCALE;
	}

	static long clamp (long value, long min, long max) {
		if (value < min) return min;
		if (value > max) return max;
		return value;
	}

	static long saturatedAdd (long a, long b, long min, long max) {
		if (b > 0 && a > max - b) return max;
		if (b < 0 && a < min - b) return min;
		return a + b;
	}

	/** Returns {@code value * numerator / denominator}, rounded half away from zero. Callers keep the intermediate quotient in
	 * range by the configured stat limits; the checked multiply here is the last line of defence against a corrupt value rather
	 * than an expected path. */
	static long mulDiv (long value, long numerator, long denominator) {
		if (denominator <= 0) throw new IllegalArgumentException("denominator must be positive: " + denominator);
		if (value == 0 || numerator == 0) return 0;
		boolean negative = (value < 0) ^ (numerator < 0);
		long absValue = value == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(value);
		long absNumerator = numerator == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(numerator);
		long quotient = absValue / denominator;
		long remainder = absValue % denominator;
		long whole;
		long part;
		try {
			whole = Math.multiplyExact(quotient, absNumerator);
			part = Math.multiplyExact(remainder, absNumerator);
		} catch (ArithmeticException overflow) {
			return negative ? Long.MIN_VALUE : Long.MAX_VALUE;
		}
		long result = whole + part / denominator;
		long fraction = part % denominator;
		if (fraction != 0 && fraction >= (denominator + 1) / 2) {
			if (result == Long.MAX_VALUE) return negative ? Long.MIN_VALUE : Long.MAX_VALUE;
			result++;
		}
		return negative ? -result : result;
	}

	static long percentToBasisPoints (long fixedPercent) {
		return fixedPercent / PERCENT_SCALE;
	}
}
