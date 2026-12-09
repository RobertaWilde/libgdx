
package com.badlogic.gdx.skills.targeting;

/** Finite rectangular world validity domain. Coordinates outside it are rejected as observable invalid candidates rather than
 * affecting geometry selection. */
public final class WorldBounds {
	private final double minX;
	private final double minY;
	private final double maxX;
	private final double maxY;

	private WorldBounds (double minX, double minY, double maxX, double maxY) {
		this.minX = minX;
		this.minY = minY;
		this.maxX = maxX;
		this.maxY = maxY;
	}

	public static WorldBounds of (double minX, double minY, double maxX, double maxY) {
		if (!isFinite(minX) || !isFinite(minY) || !isFinite(maxX) || !isFinite(maxY)) {
			throw new IllegalArgumentException("world bounds must contain finite coordinates");
		}
		if (minX > maxX || minY > maxY) {
			throw new IllegalArgumentException("world bounds minimum must not exceed maximum");
		}
		return new WorldBounds(minX, minY, maxX, maxY);
	}

	public boolean contains (double x, double y) {
		return x >= minX && x <= maxX && y >= minY && y <= maxY;
	}

	public double minX () {
		return minX;
	}

	public double minY () {
		return minY;
	}

	public double maxX () {
		return maxX;
	}

	public double maxY () {
		return maxY;
	}

	private static boolean isFinite (double value) {
		return !Double.isNaN(value) && !Double.isInfinite(value);
	}
}
