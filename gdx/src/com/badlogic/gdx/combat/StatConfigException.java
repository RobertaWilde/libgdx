
package com.badlogic.gdx.combat;

/** Raised when a stat or damage configuration is outside the limits accepted by the settlement engine. The exception carries a
 * stable machine-readable {@link Code}, the offending field and the rejected value so callers can log or display an actionable
 * error instead of silently accepting corrupt data. */
public class StatConfigException extends IllegalArgumentException {
	public enum Code {
		NULL_VALUE, NON_FINITE, OUT_OF_RANGE, MAX_BELOW_MIN, CAPACITY_EXCEEDED, DUPLICATE_MODIFIER, INVALID_DURATION, INVALID_TICK, UNKNOWN_STAT
	}

	private final Code code;
	private final String field;
	private final Object value;

	public StatConfigException (Code code, String field, Object value, String message) {
		super(message);
		this.code = code;
		this.field = field;
		this.value = value;
	}

	public StatConfigException (Code code, String field, Object value, String message, Throwable cause) {
		super(message, cause);
		this.code = code;
		this.field = field;
		this.value = value;
	}

	public Code getCode () {
		return code;
	}

	public String getField () {
		return field;
	}

	public Object getValue () {
		return value;
	}

	public static StatConfigException nullValue (String field) {
		return new StatConfigException(Code.NULL_VALUE, field, null, field + " must not be null");
	}

	public static StatConfigException nonFinite (String field, double value) {
		return new StatConfigException(Code.NON_FINITE, field, value, field + " must be finite: " + value);
	}

	public static StatConfigException outOfRange (String field, Object value, Object min, Object max) {
		return new StatConfigException(Code.OUT_OF_RANGE, field, value, field + " must be in [" + min + ", " + max + "]: " + value);
	}

	public static StatConfigException maxBelowMin (String field, Object min, Object max) {
		return new StatConfigException(Code.MAX_BELOW_MIN, field, max, field + " max " + max + " is below min " + min);
	}

	public static StatConfigException capacityExceeded (String field, Object value, Object max) {
		return new StatConfigException(Code.CAPACITY_EXCEEDED, field, value,
			field + " exceeds the configured hard limit " + max + ": " + value);
	}

	public static StatConfigException duplicateModifier (StatType stat, long id) {
		return new StatConfigException(Code.DUPLICATE_MODIFIER, "modifier.id", id,
			"modifier " + id + " already exists for " + stat.getId() + " with a different definition");
	}

	public static StatConfigException invalidDuration (long duration) {
		return new StatConfigException(Code.INVALID_DURATION, "modifier.durationTicks", duration,
			"durationTicks must be -1 (permanent) or >= 0: " + duration);
	}

	public static StatConfigException invalidTick (long tick, long lastTick) {
		return new StatConfigException(Code.INVALID_TICK, "tick", tick,
			"tick must be monotonic; received " + tick + " after " + lastTick);
	}
}
