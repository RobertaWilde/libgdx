
package com.badlogic.gdx.combat;

import com.badlogic.gdx.utils.Array;

/** The authoritative "stat - modifier list - priority - cached result" table for one unit.
 * <p>
 * Every mutation validates its input, keeps the modifier list in canonical order and publishes a new immutable
 * {@link StatSnapshot}. Readers take one snapshot and never observe a partially recomputed stat. Instances contain no static
 * mutable state, so different units settle concurrently without sharing a lock.
 * <p>
 * Settlement is exact integer arithmetic and always starts from the base value and the current modifier set. There is no per-tick
 * accumulation, which is what keeps a two hour fight bit-for-bit identical to a freshly built block. */
public class StatBlock {
	private static final StatModifier[] EMPTY = new StatModifier[0];

	private final long ownerId;
	private final StatRules rules;
	private final long[] base;
	private final long[] raw;
	private final long[] value;
	private final boolean[] clamped;
	private final Array<StatModifier>[] modifiers;
	private final Object writeLock = new Object();
	private volatile StatSnapshot snapshot;

	private int totalModifiers;
	private long version;
	private long lastUpdateTick = Long.MIN_VALUE;

	public StatBlock () {
		this(0, StatRules.standard());
	}

	public StatBlock (long ownerId) {
		this(ownerId, StatRules.standard());
	}

	public StatBlock (StatRules rules) {
		this(0, rules);
	}

	@SuppressWarnings("unchecked")
	public StatBlock (long ownerId, StatRules rules) {
		if (rules == null) throw StatConfigException.nullValue("rules");
		this.ownerId = ownerId;
		this.rules = rules;
		this.base = new long[StatType.COUNT];
		this.raw = new long[StatType.COUNT];
		this.value = new long[StatType.COUNT];
		this.clamped = new boolean[StatType.COUNT];
		this.modifiers = (Array<StatModifier>[])new Array<?>[StatType.COUNT];
		for (int i = 0; i < StatType.COUNT; i++) {
			this.modifiers[i] = new Array<StatModifier>(false, 4, StatModifier.class);
		}
		for (StatType stat : StatType.values()) {
			int index = stat.ordinal();
			StatBounds bounds = rules.getBounds(stat);
			base[index] = bounds.clamp(0);
			raw[index] = base[index];
			value[index] = base[index];
		}
		this.snapshot = newSnapshotLocked();
	}

	public long getOwnerId () {
		return ownerId;
	}

	public StatRules getRules () {
		return rules;
	}

	public long getVersion () {
		return snapshot.getVersion();
	}

	public long getLastUpdateTick () {
		synchronized (writeLock) {
			return lastUpdateTick;
		}
	}

	public double get (StatType stat) {
		return Fixed.toDouble(getFixed(stat));
	}

	public long getFixed (StatType stat) {
		return snapshot.getFixed(stat);
	}

	public double getDouble (StatType stat) {
		return get(stat);
	}

	/** Alias for {@link #get(StatType)} used by systems that call the cached result a modified value. */
	public double getModifiedValue (StatType stat) {
		return get(stat);
	}

	public double getRaw (StatType stat) {
		return Fixed.toDouble(getRawFixed(stat));
	}

	public long getRawFixed (StatType stat) {
		return snapshot.getRaw(stat);
	}

	public double getBase (StatType stat) {
		return Fixed.toDouble(getBaseFixed(stat));
	}

	public long getBaseFixed (StatType stat) {
		return snapshot.getBase(stat);
	}

	public boolean isClamped (StatType stat) {
		return snapshot.isClamped(stat);
	}

	/** Returns the current immutable view. The same instance is reused until the next mutation. */
	public StatSnapshot snapshot () {
		return snapshot;
	}

	public StatBlock setBase (StatType stat, double value) {
		return setBaseFixed(stat, Fixed.fromDouble("stat.base", value));
	}

	public StatBlock setBaseValue (StatType stat, double value) {
		return setBase(stat, value);
	}

	public StatBlock setBaseFixed (StatType stat, long valueFixed) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		rules.validateBase(stat, valueFixed);
		synchronized (writeLock) {
			base[stat.ordinal()] = valueFixed;
			recomputeLocked(stat);
			publishLocked();
		}
		return this;
	}

	/** Adds a modifier and returns true when the block changed. An identical modifier id/definition is an idempotent no-op; a
	 * conflicting duplicate is rejected. */
	public boolean addModifier (StatModifier modifier) {
		if (modifier == null) throw StatConfigException.nullValue("modifier");
		StatType stat = modifier.getStat();
		rules.validateModifier(stat, modifier.getType(), modifier.getValueFixed());
		rules.validateTick(modifier.getAppliedAtTick());
		rules.validateDuration(modifier.getDurationTicks());

		synchronized (writeLock) {
			Array<StatModifier> list = modifiers[stat.ordinal()];
			for (int i = 0; i < list.size; i++) {
				StatModifier existing = list.get(i);
				if (existing.getId() != modifier.getId()) continue;
				if (existing.hasSameDefinition(modifier)) return false;
				throw StatConfigException.duplicateModifier(stat, modifier.getId());
			}
			if (list.size >= rules.getMaxModifiersPerStat()) {
				throw StatConfigException.capacityExceeded(stat.getId() + ".modifiers", list.size + 1,
					rules.getMaxModifiersPerStat());
			}
			if (totalModifiers >= rules.getMaxModifiersPerUnit()) {
				throw StatConfigException.capacityExceeded("unit.modifiers", totalModifiers + 1, rules.getMaxModifiersPerUnit());
			}
			list.add(modifier);
			list.sort(StatModifier.CANONICAL_ORDER);
			totalModifiers++;
			recomputeLocked(stat);
			publishLocked();
			return true;
		}
	}

	public boolean addModifier (StatType stat, long modifierId, ModifierSource source, ModifierType type, double value,
		long appliedAtTick, long durationTicks) {
		return addModifier(new StatModifier(modifierId, stat, source, type, value, appliedAtTick, durationTicks));
	}

	public boolean addModifier (StatType stat, long modifierId, ModifierSource source, ModifierType type, double value) {
		return addModifier(new StatModifier(modifierId, stat, source, type, value, 0, -1));
	}

	public boolean removeModifier (StatType stat, long modifierId) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		synchronized (writeLock) {
			Array<StatModifier> list = modifiers[stat.ordinal()];
			for (int i = 0; i < list.size; i++) {
				if (list.get(i).getId() != modifierId) continue;
				list.removeIndex(i);
				totalModifiers--;
				recomputeLocked(stat);
				publishLocked();
				return true;
			}
			return false;
		}
	}

	/** Removes every modifier from one source category, for example when a buff expires or equipment is unequipped. */
	public int removeSource (ModifierSource source) {
		if (source == null) throw StatConfigException.nullValue("source");
		synchronized (writeLock) {
			int removed = 0;
			boolean changed = false;
			for (StatType stat : StatType.values()) {
				Array<StatModifier> list = modifiers[stat.ordinal()];
				for (int i = list.size - 1; i >= 0; i--) {
					if (list.get(i).getSource() == source) {
						list.removeIndex(i);
						removed++;
						changed = true;
					}
				}
				if (changed) recomputeLocked(stat);
				changed = false;
			}
			if (removed != 0) {
				totalModifiers -= removed;
				publishLocked();
			}
			return removed;
		}
	}

	/** Removes modifiers whose absolute expiry tick has been reached. The tick must increase monotonically, which keeps expiry
	 * independent of how often this method is called and prevents a clock that moves backwards from resurrecting or duplicating
	 * effects. */
	public int update (long tick) {
		rules.validateTick(tick);
		synchronized (writeLock) {
			if (lastUpdateTick != Long.MIN_VALUE && tick < lastUpdateTick) {
				throw StatConfigException.invalidTick(tick, lastUpdateTick);
			}
			lastUpdateTick = tick;
			int removed = 0;
			boolean changed = false;
			for (StatType stat : StatType.values()) {
				Array<StatModifier> list = modifiers[stat.ordinal()];
				boolean statChanged = false;
				for (int i = list.size - 1; i >= 0; i--) {
					if (list.get(i).isExpired(tick)) {
						list.removeIndex(i);
						removed++;
						statChanged = true;
					}
				}
				if (statChanged) {
					recomputeLocked(stat);
					changed = true;
				}
			}
			if (removed != 0) {
				totalModifiers -= removed;
				publishLocked();
			}
			return removed;
		}
	}

	public StatModifier[] getModifiers (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		synchronized (writeLock) {
			Array<StatModifier> list = modifiers[stat.ordinal()];
			if (list.size == 0) return EMPTY;
			return list.toArray(StatModifier.class);
		}
	}

	public int getModifierCount (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		synchronized (writeLock) {
			return modifiers[stat.ordinal()].size;
		}
	}

	public int getTotalModifierCount () {
		synchronized (writeLock) {
			return totalModifiers;
		}
	}

	/** Recalculates and returns the explainable settlement chain for one stat. This is a diagnostic/API path; the damage hot path
	 * reads {@link #snapshot()} instead. */
	public StatSettlement getSettlement (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		synchronized (writeLock) {
			Array<StatModifier> list = modifiers[stat.ordinal()];
			StatBounds bounds = rules.getBounds(stat);
			long baseValue = base[stat.ordinal()];
			long flat = 0;
			long percent = 0;
			Array<StatSettlement.Step> steps = new Array<StatSettlement.Step>(true, list.size, StatSettlement.Step.class);
			for (int i = 0; i < list.size; i++) {
				StatModifier modifier = list.get(i);
				if (modifier.getType() == ModifierType.FLAT) {
					flat = Fixed.saturatedAdd(flat, modifier.getValueFixed(), Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
					long running = Fixed.saturatedAdd(baseValue, flat, Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
					steps.add(new StatSettlement.Step(modifier.getId(), modifier.getSource(), modifier.getType(),
						modifier.getValueFixed(), running));
				} else {
					percent = Fixed.saturatedAdd(percent, modifier.getValueFixed(), -rules.getMaxAggregatePercent(),
						rules.getMaxAggregatePercent());
					long runningRaw = Fixed.saturatedAdd(baseValue, flat, Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
					long factor = Fixed.PERCENT_SCALE + Fixed.percentToBasisPoints(percent);
					if (factor < 0) factor = 0;
					long running = Fixed.mulDiv(runningRaw, factor, Fixed.PERCENT_SCALE);
					steps.add(new StatSettlement.Step(modifier.getId(), modifier.getSource(), modifier.getType(),
						modifier.getValueFixed(), running));
				}
			}
			long rawValue = Fixed.saturatedAdd(baseValue, flat, Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
			long factor = Fixed.PERCENT_SCALE + Fixed.percentToBasisPoints(percent);
			if (factor < 0) factor = 0;
			long computed = factor == Fixed.PERCENT_SCALE ? rawValue : Fixed.mulDiv(rawValue, factor, Fixed.PERCENT_SCALE);
			long finalValue = bounds.clamp(computed);
			boolean wasClamped = computed != finalValue || rawValue < bounds.getMin() || rawValue > bounds.getMax();
			return new StatSettlement(stat, baseValue, rawValue, finalValue, bounds.getMin(), bounds.getMax(), wasClamped, steps);
		}
	}

	/** Alias for {@link #getSettlement(StatType)} used by callers that want the settlement order output. */
	public StatSettlement getSettlementOrder (StatType stat) {
		return getSettlement(stat);
	}

	public String describeSettlement (StatType stat) {
		return getSettlement(stat).describe();
	}

	/** Recomputes every cached value from the current source data. Normally this is unnecessary; it is exposed for deterministic
	 * tests, deserialization and tools. */
	public void recalculateAll () {
		synchronized (writeLock) {
			for (StatType stat : StatType.values()) {
				recomputeLocked(stat);
			}
			publishLocked();
		}
	}

	public void clearModifiers () {
		synchronized (writeLock) {
			for (int i = 0; i < StatType.COUNT; i++) {
				modifiers[i].clear();
			}
			totalModifiers = 0;
			for (StatType stat : StatType.values()) {
				recomputeLocked(stat);
			}
			publishLocked();
		}
	}

	public StatBlock copy () {
		StatBlock copy = new StatBlock(ownerId, rules);
		synchronized (writeLock) {
			StatSnapshot current = snapshot;
			for (StatType stat : StatType.values()) {
				copy.base[stat.ordinal()] = current.getBase(stat);
			}
			for (StatType stat : StatType.values()) {
				Array<StatModifier> list = modifiers[stat.ordinal()];
				for (int i = 0; i < list.size; i++) {
					copy.addModifier(list.get(i));
				}
			}
			copy.lastUpdateTick = lastUpdateTick;
		}
		copy.recalculateAll();
		return copy;
	}

	private void recomputeLocked (StatType stat) {
		int index = stat.ordinal();
		Array<StatModifier> list = modifiers[index];
		long flat = 0;
		long percent = 0;
		for (int i = 0; i < list.size; i++) {
			StatModifier modifier = list.get(i);
			if (modifier.getType() == ModifierType.FLAT) {
				flat = Fixed.saturatedAdd(flat, modifier.getValueFixed(), Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
			} else {
				percent = Fixed.saturatedAdd(percent, modifier.getValueFixed(), -rules.getMaxAggregatePercent(),
					rules.getMaxAggregatePercent());
			}
		}
		long rawValue = Fixed.saturatedAdd(base[index], flat, Fixed.ABSOLUTE_MIN, Fixed.ABSOLUTE_MAX);
		long factor = Fixed.PERCENT_SCALE + Fixed.percentToBasisPoints(percent);
		if (factor < 0) factor = 0;
		long computed = factor == Fixed.PERCENT_SCALE ? rawValue : Fixed.mulDiv(rawValue, factor, Fixed.PERCENT_SCALE);
		long finalValue = rules.getBounds(stat).clamp(computed);
		raw[index] = rawValue;
		value[index] = finalValue;
		clamped[index] = computed != finalValue || rawValue < rules.getBounds(stat).getMin()
			|| rawValue > rules.getBounds(stat).getMax();
	}

	private StatSnapshot newSnapshotLocked () {
		return new StatSnapshot(ownerId, version, base.clone(), raw.clone(), value.clone(), clamped.clone());
	}

	private void publishLocked () {
		version++;
		snapshot = newSnapshotLocked();
	}
}
