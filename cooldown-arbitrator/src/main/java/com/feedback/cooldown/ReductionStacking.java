package com.feedback.cooldown;

/** Stacking rule for multiple cooldown-reduction modifiers. */
public enum ReductionStacking {
    /** Percentages are summed and clamped to 100%. */
    ADDITIVE_PERCENT,
    /** Remaining factors are multiplied, e.g. 10% and 20% => 0.9 * 0.8. */
    MULTIPLICATIVE_PERCENT
}
