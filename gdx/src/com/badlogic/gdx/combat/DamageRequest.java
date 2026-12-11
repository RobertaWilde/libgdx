
package com.badlogic.gdx.combat;

/** One damage settlement request. A negative {@code targetCurrentHealth} means "health unknown"; otherwise the value must be
 * within the target's configured maximum health. */
public final class DamageRequest {
	private final StatBlock attacker;
	private final StatBlock target;
	private final long targetCurrentHealth;

	public DamageRequest (StatBlock attacker, StatBlock target) {
		this(attacker, target, -1L);
	}

	public DamageRequest (StatBlock attacker, StatBlock target, double targetCurrentHealth) {
		this(attacker, target, targetCurrentHealth < 0 ? -1L : Fixed.fromDouble("targetCurrentHealth", targetCurrentHealth));
	}

	private DamageRequest (StatBlock attacker, StatBlock target, long targetCurrentHealthFixed) {
		if (attacker == null) throw StatConfigException.nullValue("attacker");
		if (target == null) throw StatConfigException.nullValue("target");
		if (targetCurrentHealthFixed < -1) {
			throw StatConfigException.outOfRange("targetCurrentHealth", targetCurrentHealthFixed, -1, Long.MAX_VALUE);
		}
		if (targetCurrentHealthFixed >= 0 && targetCurrentHealthFixed > target.getFixed(StatType.MAX_HEALTH)) {
			throw StatConfigException.outOfRange("targetCurrentHealth", Fixed.toDouble(targetCurrentHealthFixed), 0,
				target.get(StatType.MAX_HEALTH));
		}
		this.attacker = attacker;
		this.target = target;
		this.targetCurrentHealth = targetCurrentHealthFixed;
	}

	public StatBlock getAttacker () {
		return attacker;
	}

	public StatBlock getTarget () {
		return target;
	}

	public double getTargetCurrentHealth () {
		return targetCurrentHealth < 0 ? -1 : Fixed.toDouble(targetCurrentHealth);
	}

	public long getTargetCurrentHealthFixed () {
		return targetCurrentHealth;
	}
}
