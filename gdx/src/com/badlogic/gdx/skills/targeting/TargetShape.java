
package com.badlogic.gdx.skills.targeting;

/** Supported target filter shapes. */
public enum TargetShape {
	/** Selects the nearest valid target within a circular range. */
	SINGLE,

	/** Selects every valid target inside a circular area. */
	AREA,

	/** Selects every valid target inside a range and an angular sector. */
	SECTOR,

	/** Selects a deterministic nearest-target chain starting from a seed or anchor. */
	CHAIN
}
