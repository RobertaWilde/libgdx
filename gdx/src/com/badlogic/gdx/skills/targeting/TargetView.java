
package com.badlogic.gdx.skills.targeting;

/** Read-only adapter between the selector and an engine-specific target type.
 *
 * @param <T> target entity type */
public interface TargetView<T> {
	long id (T target);

	float x (T target);

	float y (T target);

	boolean alive (T target);

	/** Default adapter for objects implementing {@link SkillTarget}. */
	TargetView<SkillTarget> SKILL_TARGETS = new TargetView<SkillTarget>() {
		@Override
		public long id (SkillTarget target) {
			return target.getTargetId();
		}

		@Override
		public float x (SkillTarget target) {
			return target.getX();
		}

		@Override
		public float y (SkillTarget target) {
			return target.getY();
		}

		@Override
		public boolean alive (SkillTarget target) {
			return target.isTargetAlive();
		}
	};
}
