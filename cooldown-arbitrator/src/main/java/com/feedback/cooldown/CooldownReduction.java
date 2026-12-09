package com.feedback.cooldown;

/**
 * One cooldown-reduction modifier.
 *
 * <p>{@code percent(20.0)} means a 20% reduction. Values outside {@code [0,100]} are sanitized
 * by the arbitrator rather than causing negative or overflowing cooldowns.
 */
public final class CooldownReduction {
    private final double percent;

    private CooldownReduction(double percent) {
        this.percent = percent;
    }

    public static CooldownReduction percent(double percent) {
        return new CooldownReduction(percent);
    }

    public static CooldownReduction fraction(double fraction) {
        return new CooldownReduction(fraction * 100.0d);
    }

    public double getPercent() {
        return percent;
    }
}
