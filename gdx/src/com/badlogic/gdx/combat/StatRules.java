
package com.badlogic.gdx.combat;

/** Immutable validation and capacity limits for a stat block.
 * <p>
 * The defaults are deliberately bounded: a single value may not exceed one billion points, a single percentage modifier may not
 * exceed 1000 percentage points, a stat may hold at most 256 modifiers, and a unit may hold at most 4096. All of these can be
 * tightened by callers; values are checked when modifiers are added and rejected with a {@link StatConfigException} rather than
 * being allowed to overflow a cached result. */
public final class StatRules {
	public static final long DEFAULT_MAX_TICK = Long.MAX_VALUE / 4L;
	public static final int DEFAULT_MAX_MODIFIERS_PER_STAT = 256;
	public static final int DEFAULT_MAX_MODIFIERS_PER_UNIT = 4096;
	public static final long DEFAULT_MAX_PERCENT = 1_000L * Fixed.SCALE;
	public static final long DEFAULT_MAX_AGGREGATE_PERCENT = 100_000L * Fixed.SCALE;

	private static final StatRules STANDARD = new Builder().build();

	private final StatBounds[] bounds;
	private final int maxModifiersPerStat;
	private final int maxModifiersPerUnit;
	private final long maxPercent;
	private final long maxAggregatePercent;
	private final long maxDurationTicks;
	private final long maxTick;

	private StatRules (Builder builder) {
		this.bounds = builder.bounds.clone();
		this.maxModifiersPerStat = builder.maxModifiersPerStat;
		this.maxModifiersPerUnit = builder.maxModifiersPerUnit;
		this.maxPercent = builder.maxPercent;
		this.maxAggregatePercent = builder.maxAggregatePercent;
		this.maxDurationTicks = builder.maxDurationTicks;
		this.maxTick = builder.maxTick;
	}

	public static StatRules standard () {
		return STANDARD;
	}

	public static Builder builder () {
		return new Builder();
	}

	public StatBounds getBounds (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		return bounds[stat.ordinal()];
	}

	public int getMaxModifiersPerStat () {
		return maxModifiersPerStat;
	}

	public int getMaxModifiersPerUnit () {
		return maxModifiersPerUnit;
	}

	public long getMaxPercent () {
		return maxPercent;
	}

	public long getMaxAggregatePercent () {
		return maxAggregatePercent;
	}

	public long getMaxDurationTicks () {
		return maxDurationTicks;
	}

	public long getMaxTick () {
		return maxTick;
	}

	void validateBase (StatType stat, long value) {
		StatBounds bound = getBounds(stat);
		if (!bound.contains(value)) {
			throw StatConfigException.outOfRange(stat.getId() + ".base", Fixed.toDouble(value), bound.getMinAsDouble(),
				bound.getMaxAsDouble());
		}
	}

	void validateModifier (StatType stat, ModifierType type, long value) {
		if (type == null) throw StatConfigException.nullValue("modifier.type");
		if (type == ModifierType.PERCENT) {
			if (value < -maxPercent || value > maxPercent) {
				throw StatConfigException.outOfRange("modifier.percent", Fixed.toDouble(value), -Fixed.toDouble(maxPercent),
					Fixed.toDouble(maxPercent));
			}
			return;
		}
		if (value < Fixed.ABSOLUTE_MIN || value > Fixed.ABSOLUTE_MAX) {
			throw StatConfigException.outOfRange("modifier.value", Fixed.toDouble(value), Fixed.ABSOLUTE_MIN / Fixed.SCALE,
				Fixed.ABSOLUTE_MAX / Fixed.SCALE);
		}
	}

	void validateTick (long tick) {
		if (tick < 0 || tick > maxTick) throw StatConfigException.outOfRange("tick", tick, 0, maxTick);
	}

	void validateDuration (long durationTicks) {
		if (durationTicks < -1 || durationTicks > maxDurationTicks) {
			throw StatConfigException.invalidDuration(durationTicks);
		}
	}

	public static final class Builder {
		private final StatBounds[] bounds = new StatBounds[StatType.COUNT];
		private int maxModifiersPerStat = DEFAULT_MAX_MODIFIERS_PER_STAT;
		private int maxModifiersPerUnit = DEFAULT_MAX_MODIFIERS_PER_UNIT;
		private long maxPercent = DEFAULT_MAX_PERCENT;
		private long maxAggregatePercent = DEFAULT_MAX_AGGREGATE_PERCENT;
		private boolean aggregatePercentExplicit;
		private long maxDurationTicks = DEFAULT_MAX_TICK;
		private long maxTick = DEFAULT_MAX_TICK;

		private Builder () {
			for (StatType stat : StatType.values()) {
				bounds[stat.ordinal()] = new StatBounds(stat.getDefaultMin(), stat.getDefaultMax());
			}
		}

		public Builder bounds (StatType stat, double min, double max) {
			if (stat == null) throw StatConfigException.nullValue("stat");
			bounds[stat.ordinal()] = new StatBounds(min, max);
			return this;
		}

		public Builder maxModifiersPerStat (int value) {
			if (value < 1) throw StatConfigException.outOfRange("maxModifiersPerStat", value, 1, Integer.MAX_VALUE);
			this.maxModifiersPerStat = value;
			return this;
		}

		public Builder maxModifiersPerUnit (int value) {
			if (value < 1) throw StatConfigException.outOfRange("maxModifiersPerUnit", value, 1, Integer.MAX_VALUE);
			this.maxModifiersPerUnit = value;
			return this;
		}

		public Builder maxPercent (double value) {
			long fixed = Fixed.fromDouble("maxPercent", value);
			if (fixed < 0) throw StatConfigException.outOfRange("maxPercent", value, 0, Fixed.ABSOLUTE_MAX / Fixed.SCALE);
			this.maxPercent = fixed;
			return this;
		}

		public Builder maxAggregatePercent (double value) {
			long fixed = Fixed.fromDouble("maxAggregatePercent", value);
			if (fixed < 0) throw StatConfigException.outOfRange("maxAggregatePercent", value, 0, Fixed.ABSOLUTE_MAX / Fixed.SCALE);
			this.maxAggregatePercent = fixed;
			this.aggregatePercentExplicit = true;
			return this;
		}

		public Builder maxDurationTicks (long value) {
			if (value < 0) throw StatConfigException.outOfRange("maxDurationTicks", value, 0, Long.MAX_VALUE);
			this.maxDurationTicks = value;
			return this;
		}

		public Builder maxTick (long value) {
			if (value < 1) throw StatConfigException.outOfRange("maxTick", value, 1, Long.MAX_VALUE);
			this.maxTick = value;
			return this;
		}

		public StatRules build () {
			if (maxModifiersPerStat > maxModifiersPerUnit) {
				throw StatConfigException.outOfRange("maxModifiersPerStat", maxModifiersPerStat, 1, maxModifiersPerUnit);
			}
			if (aggregatePercentExplicit && maxAggregatePercent < maxPercent) {
				throw StatConfigException.outOfRange("maxAggregatePercent", maxAggregatePercent, maxPercent, Fixed.ABSOLUTE_MAX);
			}
			if (maxAggregatePercent < maxPercent) maxAggregatePercent = maxPercent;
			return new StatRules(this);
		}
	}
}
