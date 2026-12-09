
package com.badlogic.gdx.skills.targeting;

/** A bounded diagnostic sample for one rejected candidate. */
public final class RejectedTarget {
	private final RejectionReason reason;
	private final long targetId;
	private final double x;
	private final double y;
	private final String message;

	public RejectedTarget (RejectionReason reason, long targetId, double x, double y, String message) {
		this.reason = reason;
		this.targetId = targetId;
		this.x = x;
		this.y = y;
		this.message = message;
	}

	public RejectionReason reason () {
		return reason;
	}

	public long targetId () {
		return targetId;
	}

	public double x () {
		return x;
	}

	public double y () {
		return y;
	}

	public String message () {
		return message;
	}
}
