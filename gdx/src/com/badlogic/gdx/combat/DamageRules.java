
package com.badlogic.gdx.combat;

/** Bounds applied to one damage settlement.
 * <p>
 * Even when a corrupt or unintended combination drives the raw damage above the target's health, the result is clamped to the
 * configured single-hit cap and to the available health. With {@code allowLethal == false} a hit can leave at least one
 * fixed-point unit of health, which is useful in modes where a one-shot is never acceptable. */
public final class DamageRules {
	public static final long DEFAULT_MAX_SINGLE_HIT = 1_000_000_000L * Fixed.SCALE;
	public static final long DEFAULT_MAX_HEALTH_FRACTION_BP = 10_000L;

	private static final DamageRules STANDARD = new Builder().build();

	private final long maxSingleHitDamage;
	private final long maxHealthFractionBp;
	private final boolean allowLethal;
	private final boolean clampToCurrentHealth;

	private DamageRules (Builder builder) {
		this.maxSingleHitDamage = builder.maxSingleHitDamage;
		this.maxHealthFractionBp = builder.maxHealthFractionBp;
		this.allowLethal = builder.allowLethal;
		this.clampToCurrentHealth = builder.clampToCurrentHealth;
	}

	public static DamageRules standard () {
		return STANDARD;
	}

	public static Builder builder () {
		return new Builder();
	}

	public long getMaxSingleHitDamage () {
		return maxSingleHitDamage;
	}

	public double getMaxSingleHitDamageAsDouble () {
		return Fixed.toDouble(maxSingleHitDamage);
	}

	public long getMaxHealthFractionBp () {
		return maxHealthFractionBp;
	}

	public boolean isAllowLethal () {
		return allowLethal;
	}

	public boolean isClampToCurrentHealth () {
		return clampToCurrentHealth;
	}

	public static final class Builder {
		private long maxSingleHitDamage = DEFAULT_MAX_SINGLE_HIT;
		private long maxHealthFractionBp = DEFAULT_MAX_HEALTH_FRACTION_BP;
		private boolean allowLethal = true;
		private boolean clampToCurrentHealth = true;

		private Builder () {
		}

		public Builder maxSingleHitDamage (double value) {
			long fixed = Fixed.fromDouble("damage.maxSingleHitDamage", value);
			if (fixed < 0)
				throw StatConfigException.outOfRange("damage.maxSingleHitDamage", value, 0, Fixed.ABSOLUTE_MAX / Fixed.SCALE);
			this.maxSingleHitDamage = fixed;
			return this;
		}

		public Builder maxSingleHitDamageFixed (long value) {
			if (value < 0 || value > Fixed.ABSOLUTE_MAX) {
				throw StatConfigException.outOfRange("damage.maxSingleHitDamage", value, 0, Fixed.ABSOLUTE_MAX);
			}
			this.maxSingleHitDamage = value;
			return this;
		}

		public Builder maxHealthFraction (double fraction) {
			if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
				throw StatConfigException.nonFinite("damage.maxHealthFraction", fraction);
			}
			long bp = Math.round(fraction * Fixed.PERCENT_SCALE);
			if (bp < 0 || bp > Fixed.PERCENT_SCALE) {
				throw StatConfigException.outOfRange("damage.maxHealthFraction", fraction, 0, 1);
			}
			this.maxHealthFractionBp = bp;
			return this;
		}

		public Builder allowLethal (boolean value) {
			this.allowLethal = value;
			return this;
		}

		public Builder clampToCurrentHealth (boolean value) {
			this.clampToCurrentHealth = value;
			return this;
		}

		public DamageRules build () {
			return new DamageRules(this);
		}
	}
}
