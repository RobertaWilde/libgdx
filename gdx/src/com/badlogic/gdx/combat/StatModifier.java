
package com.badlogic.gdx.combat;

import java.util.Comparator;

/** One immutable contribution from a rune, an equipment piece, a buff or another system.
 * <p>
 * The id is unique within a stat. Re-adding the same id with the same definition is idempotent; re-adding it with a different
 * definition is rejected so a corrupt or duplicated network message cannot silently change a stat. The canonical comparator is
 * also the order used by settlement diagnostics. */
public final class StatModifier {
	/** Canonical order: flat before percent, then source category, application time and id. */
	public static final Comparator<StatModifier> CANONICAL_ORDER = new Comparator<StatModifier>() {
		@Override
		public int compare (StatModifier left, StatModifier right) {
			int byType = left.type.ordinal() - right.type.ordinal();
			if (byType != 0) return byType;
			int bySource = left.source.getPriority() - right.source.getPriority();
			if (bySource != 0) return bySource;
			int byTime = left.appliedAtTick < right.appliedAtTick ? -1 : (left.appliedAtTick > right.appliedAtTick ? 1 : 0);
			if (byTime != 0) return byTime;
			return left.id < right.id ? -1 : (left.id > right.id ? 1 : 0);
		}
	};

	private final long id;
	private final StatType stat;
	private final ModifierSource source;
	private final ModifierType type;
	private final long valueFixed;
	private final long appliedAtTick;
	private final long durationTicks;

	public StatModifier (long id, StatType stat, ModifierSource source, ModifierType type, double value, long appliedAtTick,
		long durationTicks) {
		this(id, stat, source, type, Fixed.fromDouble("modifier.value", value), appliedAtTick, durationTicks);
	}

	StatModifier (long id, StatType stat, ModifierSource source, ModifierType type, long valueFixed, long appliedAtTick,
		long durationTicks) {
		if (stat == null) throw StatConfigException.nullValue("modifier.stat");
		if (source == null) throw StatConfigException.nullValue("modifier.source");
		if (type == null) throw StatConfigException.nullValue("modifier.type");
		this.id = id;
		this.stat = stat;
		this.source = source;
		this.type = type;
		this.valueFixed = valueFixed;
		this.appliedAtTick = appliedAtTick;
		this.durationTicks = durationTicks;
	}

	public static StatModifier flat (long id, StatType stat, ModifierSource source, double value) {
		return new StatModifier(id, stat, source, ModifierType.FLAT, value, 0, -1);
	}

	public static StatModifier percent (long id, StatType stat, ModifierSource source, double value) {
		return new StatModifier(id, stat, source, ModifierType.PERCENT, value, 0, -1);
	}

	public static StatModifier timed (long id, StatType stat, ModifierSource source, ModifierType type, double value,
		long appliedAtTick, long durationTicks) {
		return new StatModifier(id, stat, source, type, value, appliedAtTick, durationTicks);
	}

	/** Creates a modifier whose value is already in the engine's fixed-point representation. */
	public static StatModifier fixed (long id, StatType stat, ModifierSource source, ModifierType type, long valueFixed,
		long appliedAtTick, long durationTicks) {
		return new StatModifier(id, stat, source, type, valueFixed, appliedAtTick, durationTicks);
	}

	public long getId () {
		return id;
	}

	public StatType getStat () {
		return stat;
	}

	public ModifierSource getSource () {
		return source;
	}

	public ModifierType getType () {
		return type;
	}

	public long getValueFixed () {
		return valueFixed;
	}

	public double getValue () {
		return Fixed.toDouble(valueFixed);
	}

	public long getAppliedAtTick () {
		return appliedAtTick;
	}

	public long getDurationTicks () {
		return durationTicks;
	}

	public boolean isPermanent () {
		return durationTicks <= 0;
	}

	public boolean isExpired (long tick) {
		if (isPermanent()) return false;
		long expiry = appliedAtTick + durationTicks;
		if (expiry < appliedAtTick) expiry = Long.MAX_VALUE;
		return tick >= expiry;
	}

	public boolean hasSameDefinition (StatModifier other) {
		long thisDuration = durationTicks <= 0 ? 0 : durationTicks;
		long otherDuration = other == null || other.durationTicks <= 0 ? 0 : other.durationTicks;
		return other != null && id == other.id && stat == other.stat && source == other.source && type == other.type
			&& valueFixed == other.valueFixed && appliedAtTick == other.appliedAtTick && thisDuration == otherDuration;
	}

	public String describe () {
		String suffix = type == ModifierType.PERCENT ? "%" : "";
		String lifetime = isPermanent() ? "permanent" : ("t=" + appliedAtTick + ".." + (appliedAtTick + durationTicks));
		return "#" + id + " " + source + " " + type + " " + getValue() + suffix + " (" + lifetime + ")";
	}

	@Override
	public String toString () {
		return describe();
	}
}
