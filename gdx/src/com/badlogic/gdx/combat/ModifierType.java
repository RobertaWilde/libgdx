
package com.badlogic.gdx.combat;

/** The arithmetic group of a modifier.
 * <p>
 * All flat modifiers are added to the base value first. All percentage modifiers are then added together and applied once.
 * Grouping and the single application point make the result independent of the order in which runes, equipment or buffs are
 * added. Percentages are additive percentage points: 10 and 25 produce a 35% modifier, not 1.10 * 1.25. */
public enum ModifierType {
	FLAT, PERCENT
}
