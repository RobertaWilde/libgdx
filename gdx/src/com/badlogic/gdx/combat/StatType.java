
package com.badlogic.gdx.combat;

/** The combat stats understood by the settlement engine.
 * <p>
 * Values are expressed in the stat's natural unit: points for {@link #MAX_HEALTH}, {@link #ATTACK} and {@link #DEFENSE},
 * percentage points for the other entries (25 means 25%). The engine stores every value as a fixed-point number, so callers may
 * use the double based convenience methods without introducing accumulated floating point drift. */
public enum StatType {
	MAX_HEALTH("maxHealth", 0, 1_000_000_000), ATTACK("attack", 0, 1_000_000_000), DEFENSE("defense", 0,
		1_000_000_000), DAMAGE_DEALT_PERCENT("damageDealtPercent", -100, 1_000), DAMAGE_TAKEN_PERCENT("damageTakenPercent", -100,
			1_000), CRIT_CHANCE_PERCENT("critChancePercent", 0, 100), CRIT_DAMAGE_PERCENT("critDamagePercent", 0, 1_000);

	public static final int COUNT = values().length;

	private final String id;
	private final double defaultMin;
	private final double defaultMax;

	StatType (String id, double defaultMin, double defaultMax) {
		this.id = id;
		this.defaultMin = defaultMin;
		this.defaultMax = defaultMax;
	}

	public String getId () {
		return id;
	}

	public double getDefaultMin () {
		return defaultMin;
	}

	public double getDefaultMax () {
		return defaultMax;
	}
}
