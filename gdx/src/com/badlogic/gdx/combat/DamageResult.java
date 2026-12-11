
package com.badlogic.gdx.combat;

import com.badlogic.gdx.utils.Array;

/** The result of one damage settlement, including the cap that was applied and every intermediate stage. */
public final class DamageResult {
	public enum Status {
		OK, REJECTED
	}

	public enum RejectionCode {
		NONE, NULL_REQUEST, NULL_ATTACKER, NULL_TARGET, INVALID_CURRENT_HEALTH, INVALID_RULES, NON_FINITE_INPUT, OVERFLOW
	}

	public enum Stage {
		ATTACK, OFFENSE_PERCENT, MITIGATION_PERCENT, CAP, FINAL
	}

	public static final class Step {
		private final Stage stage;
		private final long input;
		private final long output;

		Step (Stage stage, long input, long output) {
			this.stage = stage;
			this.input = input;
			this.output = output;
		}

		public Stage getStage () {
			return stage;
		}

		public long getInputFixed () {
			return input;
		}

		public long getOutputFixed () {
			return output;
		}

		public double getInput () {
			return Fixed.toDouble(input);
		}

		public double getOutput () {
			return Fixed.toDouble(output);
		}
	}

	private final Status status;
	private final RejectionCode rejectionCode;
	private final String rejectionMessage;
	private final long baseDamage;
	private final long afterOffense;
	private final long afterMitigation;
	private final long finalDamage;
	private final long cap;
	private final long targetMaxHealth;
	private final long targetRemainingHealth;
	private final boolean capped;
	private final StatSnapshot attacker;
	private final StatSnapshot target;
	private final Array<Step> steps;

	private DamageResult (Status status, RejectionCode rejectionCode, String rejectionMessage, long baseDamage, long afterOffense,
		long afterMitigation, long finalDamage, long cap, long targetMaxHealth, long targetRemainingHealth, boolean capped,
		StatSnapshot attacker, StatSnapshot target, Array<Step> steps) {
		this.status = status;
		this.rejectionCode = rejectionCode;
		this.rejectionMessage = rejectionMessage;
		this.baseDamage = baseDamage;
		this.afterOffense = afterOffense;
		this.afterMitigation = afterMitigation;
		this.finalDamage = finalDamage;
		this.cap = cap;
		this.targetMaxHealth = targetMaxHealth;
		this.targetRemainingHealth = targetRemainingHealth;
		this.capped = capped;
		this.attacker = attacker;
		this.target = target;
		this.steps = steps;
	}

	static DamageResult rejected (RejectionCode code, String message) {
		return new DamageResult(Status.REJECTED, code, message, 0, 0, 0, 0, 0, 0, -1, false, null, null,
			new Array<Step>(false, 0, Step.class));
	}

	static DamageResult settled (long baseDamage, long afterOffense, long afterMitigation, long finalDamage, long cap,
		long targetMaxHealth, long targetRemainingHealth, boolean capped, StatSnapshot attacker, StatSnapshot target,
		Array<Step> steps) {
		return new DamageResult(Status.OK, RejectionCode.NONE, null, baseDamage, afterOffense, afterMitigation, finalDamage, cap,
			targetMaxHealth, targetRemainingHealth, capped, attacker, target, steps);
	}

	public boolean isRejected () {
		return status == Status.REJECTED;
	}

	public Status getStatus () {
		return status;
	}

	public RejectionCode getRejectionCode () {
		return rejectionCode;
	}

	public String getRejectionMessage () {
		return rejectionMessage;
	}

	public long getBaseDamageFixed () {
		return baseDamage;
	}

	public long getAfterOffenseFixed () {
		return afterOffense;
	}

	public long getAfterMitigationFixed () {
		return afterMitigation;
	}

	public long getFinalDamageFixed () {
		return finalDamage;
	}

	public double getBaseDamage () {
		return Fixed.toDouble(baseDamage);
	}

	public double getAfterOffense () {
		return Fixed.toDouble(afterOffense);
	}

	public double getAfterMitigation () {
		return Fixed.toDouble(afterMitigation);
	}

	public double getFinalDamage () {
		return Fixed.toDouble(finalDamage);
	}

	public long getCapFixed () {
		return cap;
	}

	public double getCap () {
		return Fixed.toDouble(cap);
	}

	public long getTargetMaxHealthFixed () {
		return targetMaxHealth;
	}

	public long getTargetRemainingHealthFixed () {
		return targetRemainingHealth;
	}

	public double getTargetMaxHealth () {
		return Fixed.toDouble(targetMaxHealth);
	}

	public double getTargetRemainingHealth () {
		return targetRemainingHealth < 0 ? -1 : Fixed.toDouble(targetRemainingHealth);
	}

	public boolean isCapped () {
		return capped;
	}

	public StatSnapshot getAttackerSnapshot () {
		return attacker;
	}

	public StatSnapshot getTargetSnapshot () {
		return target;
	}

	public int getStepCount () {
		return steps.size;
	}

	public Step getStep (int index) {
		return steps.get(index);
	}

	public Step[] getSteps () {
		return steps.toArray(Step.class);
	}

	public String describe () {
		if (isRejected()) return "rejected: " + rejectionCode + " (" + rejectionMessage + ")";
		return "damage=" + getBaseDamage() + " -> offense " + getAfterOffense() + " -> mitigation " + getAfterMitigation()
			+ " -> cap " + getCap() + " => " + getFinalDamage() + (capped ? " [capped]" : "") + "; target="
			+ getTargetRemainingHealth() + "/" + getTargetMaxHealth();
	}
}
