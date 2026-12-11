
package com.badlogic.gdx.combat;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Test;

public class StatConcurrencyAndDriftTest {
	@Test
	public void manyUnitsSettleConcurrentlyWithoutSharedState () throws Exception {
		final int units = 128;
		final int iterations = 2_000;
		final StatAggregator aggregator = new StatAggregator();
		final StatBlock[] blocks = new StatBlock[units];
		final long[] expected = new long[units];
		for (int i = 0; i < units; i++) {
			StatBlock block = aggregator.newBlock(i);
			block.setBase(StatType.ATTACK, 100 + i);
			block.setBase(StatType.MAX_HEALTH, 1_000);
			block.setBase(StatType.DEFENSE, i % 30);
			block.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.RUNE, i % 7));
			block.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.BUFF, 10 + i % 11));
			blocks[i] = block;
			expected[i] = DamageSettlement.resolve(block, block).getFinalDamageFixed();
		}

		final ExecutorService executor = Executors.newFixedThreadPool(16);
		final CountDownLatch start = new CountDownLatch(1);
		final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
		List<java.util.concurrent.Future<?>> futures = new ArrayList<java.util.concurrent.Future<?>>();
		for (int i = 0; i < units; i++) {
			final int unit = i;
			futures.add(executor.submit(new Runnable() {
				@Override
				public void run () {
					try {
						start.await();
						for (int n = 0; n < iterations; n++) {
							long actual = DamageSettlement.resolve(blocks[unit], blocks[unit]).getFinalDamageFixed();
							if (actual != expected[unit]) throw new AssertionError("unit " + unit + ": " + actual);
						}
					} catch (Throwable throwable) {
						failure.compareAndSet(null, throwable);
					}
				}
			}));
		}
		start.countDown();
		for (java.util.concurrent.Future<?> future : futures) {
			future.get(30, TimeUnit.SECONDS);
		}
		executor.shutdownNow();
		if (failure.get() != null) throw new AssertionError(failure.get());
	}

	@Test
	public void concurrentMutationsOfOneUnitRemainDeterministic () throws Exception {
		final StatBlock block = new StatBlock(StatRules.builder().maxModifiersPerStat(64).build());
		block.setBase(StatType.ATTACK, 100);
		final int threads = 8;
		final int perThread = 8;
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<java.util.concurrent.Future<?>> futures = new ArrayList<java.util.concurrent.Future<?>>();
		for (int t = 0; t < threads; t++) {
			final int thread = t;
			futures.add(executor.submit(new Runnable() {
				@Override
				public void run () {
					try {
						start.await();
						for (int i = 0; i < perThread; i++) {
							long id = thread * perThread + i;
							block.addModifier(
								StatModifier.flat(id, StatType.ATTACK, i % 2 == 0 ? ModifierSource.RUNE : ModifierSource.BUFF, 1));
						}
					} catch (InterruptedException interrupted) {
						Thread.currentThread().interrupt();
					}
				}
			}));
		}
		start.countDown();
		for (java.util.concurrent.Future<?> future : futures) {
			future.get(30, TimeUnit.SECONDS);
		}
		executor.shutdownNow();
		assertEquals(100 + threads * perThread, block.get(StatType.ATTACK), 0);
		assertEquals(threads * perThread, block.getTotalModifierCount());
	}

	@Test
	public void twoHoursOfTicksDoNotDrift () {
		StatRules rules = StatRules.builder().maxDurationTicks(Long.MAX_VALUE / 8L).build();
		StatBlock live = new StatBlock(1, rules);
		StatBlock reference = new StatBlock(2, rules);
		live.setBase(StatType.ATTACK, 500);
		live.setBase(StatType.MAX_HEALTH, 2_000);
		reference.setBase(StatType.ATTACK, 500);
		reference.setBase(StatType.MAX_HEALTH, 2_000);
		live.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.EQUIPMENT, 100));
		reference.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.EQUIPMENT, 100));
		live.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.RUNE, 25));
		reference.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.RUNE, 25));

		final int ticksPerSecond = 60;
		final int seconds = 2 * 60 * 60;
		long tick = 0;
		long nextBuffId = 1_000;
		for (int second = 0; second < seconds; second++) {
			StatModifier buff = StatModifier.timed(nextBuffId++, StatType.ATTACK, ModifierSource.BUFF, ModifierType.FLAT, 10, tick,
				ticksPerSecond);
			live.addModifier(buff);
			reference.addModifier(buff);
			for (int frame = 0; frame < ticksPerSecond; frame++, tick++) {
				live.update(tick);
				reference.update(tick);
				if (frame == 0) {
					DamageResult actual = DamageSettlement.resolve(live, live, 2_000);
					DamageResult expected = DamageSettlement.resolve(reference, reference, 2_000);
					assertEquals(expected.getFinalDamageFixed(), actual.getFinalDamageFixed());
				}
			}
		}
		live.update(tick);
		reference.update(tick);
		StatBlock fresh = new StatBlock(3, rules);
		fresh.setBase(StatType.ATTACK, 500);
		fresh.setBase(StatType.MAX_HEALTH, 2_000);
		fresh.addModifier(StatModifier.flat(1, StatType.ATTACK, ModifierSource.EQUIPMENT, 100));
		fresh.addModifier(StatModifier.percent(2, StatType.ATTACK, ModifierSource.RUNE, 25));
		for (StatType stat : StatType.values()) {
			assertEquals("drift in " + stat, fresh.getFixed(stat), live.getFixed(stat));
			assertEquals("reference drift in " + stat, fresh.getFixed(stat), reference.getFixed(stat));
		}
	}
}
