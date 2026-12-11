
package com.badlogic.gdx.combat;

import com.badlogic.gdx.utils.Array;

/** The explainable settlement result for one stat: the base, the canonical order of contributions, the raw value and the final
 * value after the stat cap was applied. */
public final class StatSettlement {
	public static final class Step {
		private final long modifierId;
		private final ModifierSource source;
		private final ModifierType type;
		private final long value;
		private final long runningValue;

		Step (long modifierId, ModifierSource source, ModifierType type, long value, long runningValue) {
			this.modifierId = modifierId;
			this.source = source;
			this.type = type;
			this.value = value;
			this.runningValue = runningValue;
		}

		public long getModifierId () {
			return modifierId;
		}

		public ModifierSource getSource () {
			return source;
		}

		public ModifierType getType () {
			return type;
		}

		public long getValueFixed () {
			return value;
		}

		public double getValue () {
			return Fixed.toDouble(value);
		}

		public long getRunningValueFixed () {
			return runningValue;
		}

		public double getRunningValue () {
			return Fixed.toDouble(runningValue);
		}
	}

	private final StatType stat;
	private final long base;
	private final long raw;
	private final long value;
	private final long min;
	private final long max;
	private final boolean clamped;
	private final Array<Step> steps;

	StatSettlement (StatType stat, long base, long raw, long value, long min, long max, boolean clamped, Array<Step> steps) {
		this.stat = stat;
		this.base = base;
		this.raw = raw;
		this.value = value;
		this.min = min;
		this.max = max;
		this.clamped = clamped;
		this.steps = steps;
	}

	public StatType getStat () {
		return stat;
	}

	public long getBaseFixed () {
		return base;
	}

	public long getRawFixed () {
		return raw;
	}

	public long getValueFixed () {
		return value;
	}

	public double getBase () {
		return Fixed.toDouble(base);
	}

	public double getRaw () {
		return Fixed.toDouble(raw);
	}

	public double getValue () {
		return Fixed.toDouble(value);
	}

	public long getMinFixed () {
		return min;
	}

	public long getMaxFixed () {
		return max;
	}

	public boolean isClamped () {
		return clamped;
	}

	public int getStepCount () {
		return steps.size;
	}

	public Step getStep (int index) {
		return steps.get(index);
	}

	/** The modifier steps in canonical order. The returned array is a copy and may be modified by the caller. */
	public Step[] getSteps () {
		return steps.toArray(Step.class);
	}

	public String describe () {
		StringBuilder builder = new StringBuilder(128);
		builder.append(stat.getId()).append(": base=").append(getBase());
		for (Step step : steps) {
			builder.append(" -> [").append(step.getSource()).append(' ').append(step.getType()).append(' ').append(step.getValue());
			if (step.getType() == ModifierType.PERCENT) builder.append('%');
			builder.append(" #").append(step.getModifierId()).append("]=").append(step.getRunningValue());
		}
		builder.append(" => ").append(getValue()).append(" (cap ").append(Fixed.toDouble(min)).append("..")
			.append(Fixed.toDouble(max)).append(')');
		if (clamped) builder.append(" [clamped]");
		return builder.toString();
	}
}
