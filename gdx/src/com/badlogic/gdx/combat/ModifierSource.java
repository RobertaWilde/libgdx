
package com.badlogic.gdx.combat;

/** Where a stat modifier came from. The declaration order is a deterministic tie-breaker for diagnostics and for the settlement
 * order output. It does not change the arithmetic result: flat and percentage modifiers are grouped before they are applied. */
public enum ModifierSource {
	BASE(0), EQUIPMENT(1), RUNE(2), BUFF(3), SET_BONUS(4), TALENT(5), SCRIPT(6), EXTERNAL(7);

	private final int priority;

	ModifierSource (int priority) {
		this.priority = priority;
	}

	public int getPriority () {
		return priority;
	}
}
