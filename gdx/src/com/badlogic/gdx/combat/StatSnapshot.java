
package com.badlogic.gdx.combat;

/** An immutable, consistent view of all cached stat values for one unit.
 * <p>
 * Damage settlement takes one snapshot per side, so a concurrent buff refresh can never make an attack read the new value while
 * the defence reads the old one. Reads do not lock and do not allocate. */
public final class StatSnapshot {
	private final long ownerId;
	private final long version;
	private final long[] base;
	private final long[] raw;
	private final long[] value;
	private final boolean[] clamped;

	StatSnapshot (long ownerId, long version, long[] base, long[] raw, long[] value, boolean[] clamped) {
		this.ownerId = ownerId;
		this.version = version;
		this.base = base;
		this.raw = raw;
		this.value = value;
		this.clamped = clamped;
	}

	public long getOwnerId () {
		return ownerId;
	}

	public long getVersion () {
		return version;
	}

	public double get (StatType stat) {
		return Fixed.toDouble(getFixed(stat));
	}

	public long getFixed (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		return value[stat.ordinal()];
	}

	public double getDouble (StatType stat) {
		return get(stat);
	}

	public long getRaw (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		return raw[stat.ordinal()];
	}

	public double getRawDouble (StatType stat) {
		return Fixed.toDouble(getRaw(stat));
	}

	public long getBase (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		return base[stat.ordinal()];
	}

	public double getBaseDouble (StatType stat) {
		return Fixed.toDouble(getBase(stat));
	}

	public boolean isClamped (StatType stat) {
		if (stat == null) throw StatConfigException.nullValue("stat");
		return clamped[stat.ordinal()];
	}

	public long[] copyValues () {
		return value.clone();
	}
}
