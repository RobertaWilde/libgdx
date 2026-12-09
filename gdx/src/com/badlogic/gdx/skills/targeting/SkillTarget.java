
package com.badlogic.gdx.skills.targeting;

/** Minimal target contract for skill entities.
 *
 * <p>
 * Game entities that already expose different methods can use {@link TargetView} with a method-reference or adapter instead of
 * implementing this interface. */
public interface SkillTarget {
	long getTargetId ();

	float getX ();

	float getY ();

	boolean isTargetAlive ();
}
