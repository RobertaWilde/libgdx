
package com.badlogic.gdx.combat;

import static org.junit.Assert.*;

import java.util.Arrays;

import org.junit.Test;

public class StatPerformanceTest {
	@Test
	public void singleSettlementStaysBelowPointTwoMilliseconds () {
		StatBlock attacker = new StatBlock(1);
		attacker.setBase(StatType.ATTACK, 900);
		attacker.setBase(StatType.DAMAGE_DEALT_PERCENT, 25);
		attacker.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.RUNE, 100));
		attacker.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.EQUIPMENT, 30));
		StatBlock target = new StatBlock(2);
		target.setBase(StatType.MAX_HEALTH, 10_000);
		target.setBase(StatType.DEFENSE, 200);
		target.addModifier(StatModifier.percent(1, StatType.DAMAGE_TAKEN_PERCENT, ModifierSource.BUFF, -10));
		StatSnapshot attackerSnapshot = attacker.snapshot();
		StatSnapshot targetSnapshot = target.snapshot();

		for (int i = 0; i < 200_000; i++) {
			DamageSettlement.resolve(attackerSnapshot, targetSnapshot, 10_000);
		}

		long[] batchNanos = new long[40];
		for (int batch = 0; batch < batchNanos.length; batch++) {
			long start = System.nanoTime();
			for (int i = 0; i < 10_000; i++) {
				DamageSettlement.resolve(attackerSnapshot, targetSnapshot, 10_000);
			}
			batchNanos[batch] = System.nanoTime() - start;
		}
		Arrays.sort(batchNanos);
		long medianPerSettlement = batchNanos[batchNanos.length / 2] / 10_000;
		long worstBatchPerSettlement = batchNanos[batchNanos.length - 1] / 10_000;
		assertTrue("median settlement took " + medianPerSettlement + " ns", medianPerSettlement < 200_000);
		assertTrue("worst batch averaged " + worstBatchPerSettlement + " ns per settlement", worstBatchPerSettlement < 200_000);
	}

	@Test
	public void fullStatDiagnosticsStayBelowPointTwoMilliseconds () {
		StatBlock block = new StatBlock(StatRules.builder().maxModifiersPerStat(256).maxModifiersPerUnit(4096).build());
		block.setBase(StatType.ATTACK, 500);
		for (int i = 0; i < 256; i++) {
			block.addModifier(StatModifier.flat(i, StatType.ATTACK, i % 2 == 0 ? ModifierSource.RUNE : ModifierSource.BUFF, 0.1));
		}

		for (int i = 0; i < 20_000; i++) {
			block.getSettlement(StatType.ATTACK);
		}
		long start = System.nanoTime();
		for (int i = 0; i < 10_000; i++) {
			block.getSettlement(StatType.ATTACK);
		}
		long perSettlement = (System.nanoTime() - start) / 10_000;
		assertTrue("diagnostic settlement took " + perSettlement + " ns", perSettlement < 200_000);

		start = System.nanoTime();
		for (int i = 0; i < 10_000; i++) {
			block.recalculateAll();
		}
		long perRecalculation = (System.nanoTime() - start) / 10_000;
		assertTrue("full recalculation took " + perRecalculation + " ns", perRecalculation < 200_000);
	}
}
