
package com.badlogic.gdx.combat;

import static org.junit.Assert.*;

import org.junit.Test;

public class DamageSettlementTest {
	private StatBlock attacker (double attack) {
		StatBlock block = new StatBlock(1);
		block.setBase(StatType.ATTACK, attack);
		return block;
	}

	private StatBlock target (double maxHealth, double defense) {
		StatBlock block = new StatBlock(2);
		block.setBase(StatType.MAX_HEALTH, maxHealth);
		block.setBase(StatType.DEFENSE, defense);
		return block;
	}

	@Test
	public void damageIsNeverNegative () {
		DamageResult result = DamageSettlement.resolve(attacker(10), target(1_000, 100), 1_000);
		assertFalse(result.isRejected());
		assertEquals(0, result.getFinalDamage(), 0);
		assertEquals(1_000, result.getTargetRemainingHealth(), 0);
	}

	@Test
	public void reportedOverflowStackCannotProduceNegativeOrLethalDamage () {
		StatRules capped = StatRules.builder().bounds(StatType.ATTACK, 0, 1_000).bounds(StatType.DAMAGE_DEALT_PERCENT, -100, 1_000)
			.build();
		StatBlock attacker = new StatBlock(1, capped);
		attacker.setBase(StatType.ATTACK, 900);
		attacker.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.RUNE, 1_000));
		attacker.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.EQUIPMENT, 1_000));
		attacker.addModifier(StatModifier.flat(3, StatType.DAMAGE_DEALT_PERCENT, ModifierSource.BUFF, 1_000));

		DamageRules rules = DamageRules.builder().allowLethal(false).build();
		DamageResult result = DamageSettlement.resolve(attacker, target(1_000, 0), 1_000, rules);
		assertFalse(result.isRejected());
		assertTrue(result.getFinalDamage() >= 0);
		assertTrue(result.getFinalDamage() < 1_000);
		assertTrue(result.getTargetRemainingHealth() > 0);
	}

	@Test
	public void damageCannotExceedTargetHealthOrSingleHitCap () {
		DamageResult result = DamageSettlement.resolve(attacker(1_000_000_000), target(1_000, 0), 1_000);
		assertFalse(result.isRejected());
		assertEquals(1_000, result.getFinalDamage(), 0);
		assertEquals(0, result.getTargetRemainingHealth(), 0);
		assertTrue(result.isCapped());
	}

	@Test
	public void configuredSingleHitCapAndHealthFractionAreHonoured () {
		DamageRules rules = DamageRules.builder().maxSingleHitDamage(250).maxHealthFraction(0.5).build();
		DamageResult result = DamageSettlement.resolve(attacker(1_000), target(1_000, 0), 1_000, rules);
		assertEquals(250, result.getFinalDamage(), 0);

		rules = DamageRules.builder().maxHealthFraction(0.5).build();
		result = DamageSettlement.resolve(attacker(1_000), target(1_000, 0), 1_000, rules);
		assertEquals(500, result.getFinalDamage(), 0);
	}

	@Test
	public void percentGroupsApplyInFixedOrder () {
		StatBlock attacker = attacker(100);
		attacker.addModifier(StatModifier.flat(1, StatType.DAMAGE_DEALT_PERCENT, ModifierSource.BUFF, 50));
		StatBlock target = target(1_000, 0);
		target.addModifier(StatModifier.flat(2, StatType.DAMAGE_TAKEN_PERCENT, ModifierSource.BUFF, -50));

		DamageResult result = DamageSettlement.resolve(attacker, target, 1_000);
		assertEquals(100, result.getBaseDamage(), 0);
		assertEquals(150, result.getAfterOffense(), 0);
		assertEquals(75, result.getAfterMitigation(), 0);
		assertEquals(75, result.getFinalDamage(), 0);
		assertEquals(925, result.getTargetRemainingHealth(), 0);
	}

	@Test
	public void damageIsConsistentAcrossModifierInsertionOrder () {
		StatBlock first = attacker(500);
		first.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.RUNE, 100));
		first.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.EQUIPMENT, 25));
		first.addModifier(StatModifier.flat(3, StatType.DAMAGE_DEALT_PERCENT, ModifierSource.BUFF, 10));

		StatBlock second = attacker(500);
		second.addModifier(StatModifier.flat(3, StatType.DAMAGE_DEALT_PERCENT, ModifierSource.BUFF, 10));
		second.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.EQUIPMENT, 25));
		second.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.RUNE, 100));

		StatBlock target = target(2_000, 100);
		DamageResult firstResult = DamageSettlement.resolve(first, target, 2_000);
		DamageResult secondResult = DamageSettlement.resolve(second, target, 2_000);
		assertEquals(firstResult.getFinalDamageFixed(), secondResult.getFinalDamageFixed());
		assertEquals(firstResult.getFinalDamageFixed(), 715_000_000L);
	}

	@Test
	public void nonLethalSettlementLeavesHealth () {
		DamageRules rules = DamageRules.builder().allowLethal(false).build();
		DamageResult result = DamageSettlement.resolve(attacker(10_000), target(1_000, 0), 1_000, rules);
		assertTrue(result.getFinalDamage() < 1_000);
		assertTrue(result.getTargetRemainingHealth() > 0);

		result = DamageSettlement.resolve(attacker(10_000), target(1_000, 0), rules);
		assertTrue(result.getFinalDamage() < 1_000);
	}

	@Test
	public void currentHealthClampAndInvalidRequestsAreObservable () {
		DamageResult result = DamageSettlement.resolve(attacker(10_000), target(1_000, 0), 300);
		assertEquals(300, result.getFinalDamage(), 0);
		assertEquals(0, result.getTargetRemainingHealth(), 0);

		result = DamageSettlement.resolve(attacker(10), target(1_000, 0), 1_001);
		assertTrue(result.isRejected());
		assertEquals(DamageResult.RejectionCode.INVALID_CURRENT_HEALTH, result.getRejectionCode());

		result = DamageSettlement.resolve(null, target(1_000, 0));
		assertTrue(result.isRejected());
		assertEquals(DamageResult.RejectionCode.NULL_ATTACKER, result.getRejectionCode());

		result = DamageSettlement.resolve(attacker(10), target(1_000, 0), Double.NaN);
		assertTrue(result.isRejected());
		assertEquals(DamageResult.RejectionCode.INVALID_CURRENT_HEALTH, result.getRejectionCode());
	}

	@Test
	public void unknownHealthAndFractionalHealthUseTheSameFixedPointBounds () {
		DamageResult result = DamageSettlement.resolve(attacker(1_000), target(1_000, 0), -1);
		assertFalse(result.isRejected());
		assertEquals(1_000, result.getFinalDamage(), 0);
		assertEquals(-1, result.getTargetRemainingHealth(), 0);

		result = DamageSettlement.resolve(attacker(1_000), target(1_000, 0), 333.5);
		assertEquals(333.5, result.getFinalDamage(), 0);
		assertEquals(0, result.getTargetRemainingHealth(), 0);
	}

	@Test
	public void deadTargetCannotTakeDamage () {
		DamageResult result = DamageSettlement.resolve(attacker(1_000), target(0, 0), 0);
		assertFalse(result.isRejected());
		assertEquals(0, result.getFinalDamage(), 0);
		assertEquals(0, result.getTargetRemainingHealth(), 0);
	}

	@Test
	public void damageReductionOfOneHundredPercentClampsToZero () {
		StatBlock attacker = attacker(100);
		StatBlock target = target(1_000, 0);
		target.addModifier(StatModifier.flat(1, StatType.DAMAGE_TAKEN_PERCENT, ModifierSource.BUFF, -100));
		DamageResult result = DamageSettlement.resolve(attacker, target, 1_000);
		assertEquals(0, result.getFinalDamage(), 0);
		assertEquals(1_000, result.getTargetRemainingHealth(), 0);
	}

	@Test
	public void snapshotsUsedForSettlementAreConsistentAcrossMutation () {
		StatBlock attacker = attacker(100);
		StatBlock target = target(1_000, 0);
		StatSnapshot attackerSnapshot = attacker.snapshot();
		StatSnapshot targetSnapshot = target.snapshot();
		attacker.setBase(StatType.ATTACK, 900);

		DamageResult result = DamageSettlement.resolve(attackerSnapshot, targetSnapshot, 1_000);
		assertEquals(100, result.getFinalDamage(), 0);
		result = DamageSettlement.resolve(attacker.snapshot(), target.snapshot(), 1_000);
		assertEquals(900, result.getFinalDamage(), 0);
	}
}
