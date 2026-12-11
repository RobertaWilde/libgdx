
package com.badlogic.gdx.combat;

import com.badlogic.gdx.utils.Array;

/** Deterministic damage settlement for one attacker/target pair.
 * <p>
 * The engine takes a stable snapshot of both sides, applies the fixed order
 * {@code attack/defence -> offence percent -> mitigation percent -> cap}, and returns a non-negative result no larger than the
 * configured single-hit cap or the target's available health. It holds no mutable state and does not lock, so many units can
 * settle at the same time. */
public final class DamageSettlement {
	private DamageSettlement () {
	}

	public static DamageResult resolve (StatBlock attacker, StatBlock target) {
		return resolveFixed(attacker, target, -1L, DamageRules.standard());
	}

	public static DamageResult resolve (StatBlock attacker, StatBlock target, DamageRules rules) {
		return resolveFixed(attacker, target, -1L, rules);
	}

	public static DamageResult resolve (StatBlock attacker, StatBlock target, double targetCurrentHealth) {
		return resolveWithHealth(attacker, target, targetCurrentHealth, DamageRules.standard());
	}

	public static DamageResult resolve (StatBlock attacker, StatBlock target, double targetCurrentHealth, DamageRules rules) {
		return resolveWithHealth(attacker, target, targetCurrentHealth, rules);
	}

	public static DamageResult resolve (StatSnapshot attacker, StatSnapshot target) {
		return resolveFixed(attacker, target, -1L, DamageRules.standard());
	}

	public static DamageResult resolve (StatSnapshot attacker, StatSnapshot target, DamageRules rules) {
		return resolveFixed(attacker, target, -1L, rules);
	}

	public static DamageResult resolve (StatSnapshot attacker, StatSnapshot target, double targetCurrentHealth) {
		return resolveWithHealth(attacker, target, targetCurrentHealth, DamageRules.standard());
	}

	public static DamageResult resolve (StatSnapshot attacker, StatSnapshot target, double targetCurrentHealth,
		DamageRules rules) {
		return resolveWithHealth(attacker, target, targetCurrentHealth, rules);
	}

	private static DamageResult resolveFixed (StatBlock attacker, StatBlock target, long targetCurrentHealthFixed,
		DamageRules rules) {
		if (attacker == null) return DamageResult.rejected(DamageResult.RejectionCode.NULL_ATTACKER, "attacker is null");
		if (target == null) return DamageResult.rejected(DamageResult.RejectionCode.NULL_TARGET, "target is null");
		return resolveFixed(attacker.snapshot(), target.snapshot(), targetCurrentHealthFixed, rules);
	}

	private static long toFixedHealth (double health) {
		return health < 0 ? -1L : Fixed.fromDouble("targetCurrentHealth", health);
	}

	private static DamageResult resolveWithHealth (StatBlock attacker, StatBlock target, double health, DamageRules rules) {
		long fixedHealth;
		try {
			fixedHealth = toFixedHealth(health);
		} catch (StatConfigException invalid) {
			return DamageResult.rejected(DamageResult.RejectionCode.INVALID_CURRENT_HEALTH, invalid.getMessage());
		}
		return resolveFixed(attacker, target, fixedHealth, rules);
	}

	private static DamageResult resolveWithHealth (StatSnapshot attacker, StatSnapshot target, double health, DamageRules rules) {
		long fixedHealth;
		try {
			fixedHealth = toFixedHealth(health);
		} catch (StatConfigException invalid) {
			return DamageResult.rejected(DamageResult.RejectionCode.INVALID_CURRENT_HEALTH, invalid.getMessage());
		}
		return resolveFixed(attacker, target, fixedHealth, rules);
	}

	private static DamageResult resolveFixed (StatSnapshot attacker, StatSnapshot target, long targetCurrentHealthFixed,
		DamageRules rules) {
		if (attacker == null) return DamageResult.rejected(DamageResult.RejectionCode.NULL_ATTACKER, "attacker is null");
		if (target == null) return DamageResult.rejected(DamageResult.RejectionCode.NULL_TARGET, "target is null");
		if (rules == null) return DamageResult.rejected(DamageResult.RejectionCode.INVALID_RULES, "rules are null");
		if (targetCurrentHealthFixed < -1) {
			return DamageResult.rejected(DamageResult.RejectionCode.INVALID_CURRENT_HEALTH,
				"targetCurrentHealth must be -1 or >= 0: " + targetCurrentHealthFixed);
		}

		long targetMaxHealth = target.getFixed(StatType.MAX_HEALTH);
		if (targetCurrentHealthFixed >= 0 && targetCurrentHealthFixed > targetMaxHealth) {
			return DamageResult.rejected(DamageResult.RejectionCode.INVALID_CURRENT_HEALTH, "targetCurrentHealth "
				+ Fixed.toDouble(targetCurrentHealthFixed) + " exceeds max health " + Fixed.toDouble(targetMaxHealth));
		}

		long attack = attacker.getFixed(StatType.ATTACK);
		long defense = target.getFixed(StatType.DEFENSE);
		long base = attack > defense ? attack - defense : 0;
		Array<DamageResult.Step> steps = new Array<DamageResult.Step>(true, 5, DamageResult.Step.class);
		steps.add(new DamageResult.Step(DamageResult.Stage.ATTACK, attack, base));

		long dealtBp = Fixed.percentToBasisPoints(attacker.getFixed(StatType.DAMAGE_DEALT_PERCENT));
		long offenseFactor = Fixed.PERCENT_SCALE + dealtBp;
		if (offenseFactor < 0) offenseFactor = 0;
		long afterOffense = Fixed.mulDiv(base, offenseFactor, Fixed.PERCENT_SCALE);
		steps.add(new DamageResult.Step(DamageResult.Stage.OFFENSE_PERCENT, base, afterOffense));

		long takenBp = Fixed.percentToBasisPoints(target.getFixed(StatType.DAMAGE_TAKEN_PERCENT));
		long mitigationFactor = Fixed.PERCENT_SCALE + takenBp;
		if (mitigationFactor < 0) mitigationFactor = 0;
		long afterMitigation = Fixed.mulDiv(afterOffense, mitigationFactor, Fixed.PERCENT_SCALE);
		steps.add(new DamageResult.Step(DamageResult.Stage.MITIGATION_PERCENT, afterOffense, afterMitigation));

		long healthCap = targetMaxHealth > 0 ? Fixed.mulDiv(targetMaxHealth, rules.getMaxHealthFractionBp(), Fixed.PERCENT_SCALE)
			: 0;
		if (!rules.isAllowLethal()) {
			long available = targetCurrentHealthFixed >= 0 ? targetCurrentHealthFixed : targetMaxHealth;
			if (available > 0) healthCap = Math.min(healthCap, available - 1);
		}
		long cap = Math.min(rules.getMaxSingleHitDamage(), healthCap);
		if (targetCurrentHealthFixed >= 0 && rules.isClampToCurrentHealth()) {
			cap = Math.min(cap, targetCurrentHealthFixed);
		}
		cap = Math.max(0, cap);
		long finalDamage = Fixed.clamp(afterMitigation, 0, cap);
		boolean capped = afterMitigation != finalDamage;
		steps.add(new DamageResult.Step(DamageResult.Stage.CAP, afterMitigation, finalDamage));
		steps.add(new DamageResult.Step(DamageResult.Stage.FINAL, finalDamage, finalDamage));

		long remaining = targetCurrentHealthFixed < 0 ? -1 : Math.max(0, targetCurrentHealthFixed - finalDamage);
		return DamageResult.settled(base, afterOffense, afterMitigation, finalDamage, cap, targetMaxHealth, remaining, capped,
			attacker, target, steps);
	}
}
