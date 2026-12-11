
package com.badlogic.gdx.combat;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class StatBlockTest {
	private StatRules cappedRules () {
		return StatRules.builder().bounds(StatType.ATTACK, 0, 1_000).maxModifiersPerStat(16).build();
	}

	private StatModifier flat (long id, ModifierSource source, double value) {
		return StatModifier.flat(id, StatType.ATTACK, source, value);
	}

	private StatModifier percent (long id, ModifierSource source, double value) {
		return StatModifier.percent(id, StatType.ATTACK, source, value);
	}

	@Test
	public void stackingIsIndependentOfInsertionOrder () {
		List<StatModifier> modifiers = new ArrayList<StatModifier>();
		modifiers.add(flat(1, ModifierSource.RUNE, 100));
		modifiers.add(flat(2, ModifierSource.EQUIPMENT, 25));
		modifiers.add(percent(3, ModifierSource.BUFF, 40));
		modifiers.add(percent(4, ModifierSource.EQUIPMENT, 15));
		modifiers.add(flat(5, ModifierSource.BUFF, -10));
		modifiers.add(percent(6, ModifierSource.RUNE, 5));

		String expectedDescription = null;
		long expected = 0;
		for (List<StatModifier> permutation : permutations(modifiers)) {
			StatBlock block = new StatBlock(cappedRules());
			block.setBase(StatType.ATTACK, 900);
			for (StatModifier modifier : permutation) {
				block.addModifier(modifier);
			}
			String description = block.getSettlement(StatType.ATTACK).describe();
			if (expectedDescription == null) {
				expectedDescription = description;
				expected = block.getFixed(StatType.ATTACK);
			} else {
				assertEquals(expectedDescription, description);
				assertEquals(expected, block.getFixed(StatType.ATTACK));
			}
		}
		assertEquals(1_000L * Fixed.SCALE, expected);
	}

	@Test
	public void flatAndPercentGroupsHaveStableArithmetic () {
		StatBlock block = new StatBlock(cappedRules());
		block.setBase(StatType.ATTACK, 100);
		block.addModifier(percent(1, ModifierSource.BUFF, 10));
		block.addModifier(flat(2, ModifierSource.RUNE, 50));
		block.addModifier(percent(3, ModifierSource.EQUIPMENT, 20));

		assertEquals(195, block.get(StatType.ATTACK), 0);
		assertEquals(150, block.getSettlement(StatType.ATTACK).getRaw(), 0);
		assertEquals(195, block.getSettlement(StatType.ATTACK).getValue(), 0);
		assertFalse(block.isClamped(StatType.ATTACK));
	}

	@Test
	public void capIsAppliedAfterAllGroups () {
		StatBlock block = new StatBlock(cappedRules());
		block.setBase(StatType.ATTACK, 900);
		block.addModifier(flat(1, ModifierSource.RUNE, 200));
		block.addModifier(percent(2, ModifierSource.EQUIPMENT, 100));

		assertEquals(1_000, block.get(StatType.ATTACK), 0);
		assertEquals(1_100, block.getSettlement(StatType.ATTACK).getRaw(), 0);
		assertTrue(block.isClamped(StatType.ATTACK));
		assertEquals(1_000L * Fixed.SCALE, block.snapshot().getFixed(StatType.ATTACK));
	}

	@Test
	public void reductionCannotProduceNegativeStat () {
		StatBlock block = new StatBlock(cappedRules());
		block.setBase(StatType.ATTACK, 100);
		block.addModifier(percent(1, ModifierSource.BUFF, -100));
		assertEquals(0, block.get(StatType.ATTACK), 0);
		assertFalse(block.isClamped(StatType.ATTACK));

		block.addModifier(flat(2, ModifierSource.RUNE, -500));
		assertEquals(0, block.get(StatType.ATTACK), 0);
		assertTrue(block.isClamped(StatType.ATTACK));
	}

	@Test
	public void duplicateDefinitionIsIdempotentAndConflictIsRejected () {
		StatBlock block = new StatBlock(cappedRules());
		StatModifier modifier = flat(7, ModifierSource.BUFF, 10);
		assertTrue(block.addModifier(modifier));
		assertFalse(block.addModifier(flat(7, ModifierSource.BUFF, 10)));
		assertEquals(1, block.getModifierCount(StatType.ATTACK));
		try {
			block.addModifier(flat(7, ModifierSource.BUFF, 11));
			fail("conflicting duplicate must be rejected");
		} catch (StatConfigException expected) {
			assertEquals(StatConfigException.Code.DUPLICATE_MODIFIER, expected.getCode());
		}
	}

	@Test
	public void modifierCapacityIsHard () {
		StatRules rules = StatRules.builder().maxModifiersPerStat(1).maxModifiersPerUnit(1).build();
		StatBlock block = new StatBlock(rules);
		block.addModifier(flat(1, ModifierSource.RUNE, 1));
		try {
			block.addModifier(flat(2, ModifierSource.RUNE, 1));
			fail("capacity must be enforced");
		} catch (StatConfigException expected) {
			assertEquals(StatConfigException.Code.CAPACITY_EXCEEDED, expected.getCode());
		}
	}

	@Test
	public void absoluteTickExpiryIsExactAndMonotonic () {
		StatBlock block = new StatBlock();
		block.setBase(StatType.ATTACK, 100);
		block.addModifier(StatModifier.timed(1, StatType.ATTACK, ModifierSource.BUFF, ModifierType.FLAT, 50, 10, 20));

		block.update(29);
		assertEquals(150, block.get(StatType.ATTACK), 0);
		block.update(30);
		assertEquals(100, block.get(StatType.ATTACK), 0);
		assertEquals(0, block.update(30));
		assertEquals(0, block.update(31));
		assertTrue(block.addModifier(StatModifier.timed(1, StatType.ATTACK, ModifierSource.BUFF, ModifierType.FLAT, 75, 40, 5)));
		assertEquals(175, block.get(StatType.ATTACK), 0);
		try {
			block.update(30);
			fail("time may not move backwards");
		} catch (StatConfigException expected) {
			assertEquals(StatConfigException.Code.INVALID_TICK, expected.getCode());
		}
	}

	@Test
	public void invalidConfigurationIsRejectedWithStableCodes () {
		assertCode(StatConfigException.Code.OUT_OF_RANGE, new Runnable() {
			@Override
			public void run () {
				new StatBlock().setBase(StatType.ATTACK, -1);
			}
		});
		assertCode(StatConfigException.Code.NON_FINITE, new Runnable() {
			@Override
			public void run () {
				new StatBlock().setBase(StatType.ATTACK, Double.NaN);
			}
		});
		assertCode(StatConfigException.Code.MAX_BELOW_MIN, new Runnable() {
			@Override
			public void run () {
				StatRules.builder().bounds(StatType.ATTACK, 100, 0).build();
			}
		});
		assertCode(StatConfigException.Code.OUT_OF_RANGE, new Runnable() {
			@Override
			public void run () {
				StatBlock block = new StatBlock(StatRules.builder().maxPercent(100).build());
				block.addModifier(StatModifier.percent(1, StatType.ATTACK, ModifierSource.BUFF, 101));
			}
		});
		assertCode(StatConfigException.Code.INVALID_DURATION, new Runnable() {
			@Override
			public void run () {
				new StatBlock().addModifier(StatModifier.timed(1, StatType.ATTACK, ModifierSource.BUFF, ModifierType.FLAT, 1, 0, -2));
			}
		});
		assertCode(StatConfigException.Code.NULL_VALUE, new Runnable() {
			@Override
			public void run () {
				new StatBlock().addModifier(null);
			}
		});
	}

	@Test
	public void snapshotIsImmutableUntilMutation () {
		StatBlock block = new StatBlock();
		block.setBase(StatType.ATTACK, 10);
		StatSnapshot before = block.snapshot();
		assertSame(before, block.snapshot());
		block.addModifier(flat(1, ModifierSource.RUNE, 5));
		StatSnapshot after = block.snapshot();
		assertNotSame(before, after);
		assertEquals(10, before.get(StatType.ATTACK), 0);
		assertEquals(15, after.get(StatType.ATTACK), 0);
		assertTrue(after.getVersion() > before.getVersion());
	}

	@Test
	public void removingSourceAndClearingRestoreTheBaseExactly () {
		StatBlock block = new StatBlock(cappedRules());
		block.setBase(StatType.ATTACK, 100);
		block.addModifier(flat(1, ModifierSource.RUNE, 30));
		block.addModifier(percent(2, ModifierSource.RUNE, 20));
		block.addModifier(flat(3, ModifierSource.BUFF, 40));

		assertEquals(204, block.get(StatType.ATTACK), 0);
		assertEquals(2, block.removeSource(ModifierSource.RUNE));
		assertEquals(140, block.get(StatType.ATTACK), 0);
		block.clearModifiers();
		assertEquals(100, block.get(StatType.ATTACK), 0);
		assertEquals(0, block.getTotalModifierCount());

		block.addModifier(flat(4, ModifierSource.EQUIPMENT, 5));
		StatBlock copy = block.copy();
		assertEquals(105, copy.get(StatType.ATTACK), 0);
	}

	private void assertCode (StatConfigException.Code code, Runnable action) {
		try {
			action.run();
			fail("expected " + code);
		} catch (StatConfigException expected) {
			assertEquals(code, expected.getCode());
		}
	}

	private List<List<StatModifier>> permutations (List<StatModifier> input) {
		List<List<StatModifier>> result = new ArrayList<List<StatModifier>>();
		permute(new ArrayList<StatModifier>(input), 0, result);
		return result;
	}

	private void permute (List<StatModifier> values, int index, List<List<StatModifier>> result) {
		if (index == values.size()) {
			result.add(new ArrayList<StatModifier>(values));
			return;
		}
		for (int i = index; i < values.size(); i++) {
			StatModifier swap = values.get(index);
			values.set(index, values.get(i));
			values.set(i, swap);
			permute(values, index + 1, result);
			swap = values.get(index);
			values.set(index, values.get(i));
			values.set(i, swap);
		}
	}
}
