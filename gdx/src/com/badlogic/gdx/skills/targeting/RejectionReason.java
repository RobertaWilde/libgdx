
package com.badlogic.gdx.skills.targeting;

/** Observable reason why a candidate was not allowed to participate in a selection. */
public enum RejectionReason {
	NULL_TARGET("null_target"), UNREADABLE_TARGET("unreadable_target"), DEAD_TARGET("dead_target"), INVALID_POSITION(
		"invalid_position"), OUT_OF_BOUNDS(
			"out_of_bounds"), DUPLICATE_TARGET("duplicate_target"), CANDIDATE_LIMIT_EXCEEDED("candidate_limit_exceeded");

	private final String code;

	RejectionReason (String code) {
		this.code = code;
	}

	public String code () {
		return code;
	}
}
