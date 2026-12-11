
package com.badlogic.gdx.combat;

/** Small entry point that binds a {@link StatRules} configuration and a {@link DamageRules} configuration to the stat and damage
 * helpers. It is stateless apart from the immutable rules, so one instance may be shared by every unit. */
public final class StatAggregator {
	private final StatRules statRules;
	private final DamageRules damageRules;

	public StatAggregator () {
		this(StatRules.standard(), DamageRules.standard());
	}

	public StatAggregator (StatRules statRules, DamageRules damageRules) {
		if (statRules == null) throw StatConfigException.nullValue("statRules");
		if (damageRules == null) throw StatConfigException.nullValue("damageRules");
		this.statRules = statRules;
		this.damageRules = damageRules;
	}

	public StatRules getStatRules () {
		return statRules;
	}

	public DamageRules getDamageRules () {
		return damageRules;
	}

	public StatBlock newBlock (long ownerId) {
		return new StatBlock(ownerId, statRules);
	}

	public StatBlock newBlock () {
		return new StatBlock(0, statRules);
	}

	public DamageResult settle (StatBlock attacker, StatBlock target) {
		return DamageSettlement.resolve(attacker, target, damageRules);
	}

	public DamageResult settle (StatBlock attacker, StatBlock target, double targetCurrentHealth) {
		return DamageSettlement.resolve(attacker, target, targetCurrentHealth, damageRules);
	}

	public DamageResult settle (DamageRequest request) {
		if (request == null) return DamageResult.rejected(DamageResult.RejectionCode.NULL_REQUEST, "request is null");
		return DamageSettlement.resolve(request.getAttacker(), request.getTarget(), request.getTargetCurrentHealth(), damageRules);
	}

	public StatSettlement settle (StatBlock block, StatType stat) {
		if (block == null) throw StatConfigException.nullValue("block");
		return block.getSettlement(stat);
	}
}
