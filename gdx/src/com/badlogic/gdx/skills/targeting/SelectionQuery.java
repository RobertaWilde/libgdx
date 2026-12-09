
package com.badlogic.gdx.skills.targeting;

/** Immutable selection request for one cast.
 *
 * <p>
 * Distance and angle boundaries are inclusive. Angles use degrees and describe the full sector angle around {@code direction}; a
 * 90-degree sector has a 45-degree half-angle on each side. */
public final class SelectionQuery {
	private final TargetShape shape;
	private final double originX;
	private final double originY;
	private final double directionX;
	private final double directionY;
	private final double range;
	private final double sectorAngleDegrees;
	private final int maxTargets;
	private final boolean seedSpecified;
	private final long seedId;
	private final boolean includeSeed;
	private final int maxChainHops;
	private final WorldBounds worldBounds;

	private SelectionQuery (Builder builder) {
		this.shape = builder.shape;
		this.originX = builder.originX;
		this.originY = builder.originY;
		this.directionX = builder.directionX;
		this.directionY = builder.directionY;
		this.range = builder.range;
		this.sectorAngleDegrees = builder.sectorAngleDegrees;
		this.maxTargets = builder.maxTargets;
		this.seedSpecified = builder.seedSpecified;
		this.seedId = builder.seedId;
		this.includeSeed = builder.includeSeed;
		this.maxChainHops = builder.maxChainHops;
		this.worldBounds = builder.worldBounds;
	}

	public static Builder builder (TargetShape shape) {
		return new Builder(shape);
	}

	public static SelectionQuery single (double originX, double originY, double range) {
		return builder(TargetShape.SINGLE).origin(originX, originY).range(range).maxTargets(1).build();
	}

	public static SelectionQuery area (double originX, double originY, double range) {
		return builder(TargetShape.AREA).origin(originX, originY).range(range).build();
	}

	public static SelectionQuery area (double originX, double originY, double range, int maxTargets) {
		return builder(TargetShape.AREA).origin(originX, originY).range(range).maxTargets(maxTargets).build();
	}

	public static SelectionQuery sector (double originX, double originY, double directionX, double directionY, double range,
		double sectorAngleDegrees) {
		return builder(TargetShape.SECTOR).origin(originX, originY).direction(directionX, directionY).range(range)
			.sectorAngle(sectorAngleDegrees).build();
	}

	public static SelectionQuery sector (double originX, double originY, double directionX, double directionY, double range,
		double sectorAngleDegrees, int maxTargets) {
		return builder(TargetShape.SECTOR).origin(originX, originY).direction(directionX, directionY).range(range)
			.sectorAngle(sectorAngleDegrees).maxTargets(maxTargets).build();
	}

	public static SelectionQuery chain (long seedId, double hopRange, int maxChainHops) {
		return builder(TargetShape.CHAIN).range(hopRange).seed(seedId).includeSeed(true).maxChainHops(maxChainHops).build();
	}

	public static SelectionQuery chainFromOrigin (double originX, double originY, double hopRange, int maxChainHops) {
		return builder(TargetShape.CHAIN).origin(originX, originY).range(hopRange).includeSeed(false).maxChainHops(maxChainHops)
			.build();
	}

	public String validationError () {
		if (shape == null) {
			return "shape is required";
		}
		if (!isFinite(originX) || !isFinite(originY)) {
			return "origin coordinates must be finite";
		}
		if (!isFinite(range) || range < 0.0) {
			return "range must be finite and non-negative";
		}
		if (maxTargets < 0) {
			return "maxTargets must be non-negative";
		}
		if (shape == TargetShape.SECTOR) {
			if (!isFinite(directionX) || !isFinite(directionY)) {
				return "sector direction must be finite";
			}
			if (directionX == 0.0 && directionY == 0.0) {
				return "sector direction must be non-zero";
			}
			if (!isFinite(sectorAngleDegrees) || sectorAngleDegrees <= 0.0 || sectorAngleDegrees > 360.0) {
				return "sector angle must be finite and within (0, 360] degrees";
			}
		}
		if (shape == TargetShape.CHAIN && maxChainHops < 1) {
			return "chain hop count must be at least one";
		}
		return null;
	}

	public TargetShape shape () {
		return shape;
	}

	public double originX () {
		return originX;
	}

	public double originY () {
		return originY;
	}

	public double directionX () {
		return directionX;
	}

	public double directionY () {
		return directionY;
	}

	public double range () {
		return range;
	}

	public double sectorAngleDegrees () {
		return sectorAngleDegrees;
	}

	public int maxTargets () {
		return maxTargets;
	}

	public boolean seedSpecified () {
		return seedSpecified;
	}

	public long seedId () {
		return seedId;
	}

	public boolean includeSeed () {
		return includeSeed;
	}

	public int maxChainHops () {
		return maxChainHops;
	}

	public WorldBounds worldBounds () {
		return worldBounds;
	}

	private static boolean isFinite (double value) {
		return !Double.isNaN(value) && !Double.isInfinite(value);
	}

	/** Fluent builder for requests that need world bounds or explicit caps. */
	public static final class Builder {
		private final TargetShape shape;
		private double originX;
		private double originY;
		private double directionX = 1.0;
		private double directionY;
		private double range;
		private double sectorAngleDegrees = 90.0;
		private int maxTargets;
		private boolean seedSpecified;
		private long seedId;
		private boolean includeSeed = true;
		private int maxChainHops = 8;
		private WorldBounds worldBounds;

		private Builder (TargetShape shape) {
			this.shape = shape;
		}

		public Builder origin (double originX, double originY) {
			this.originX = originX;
			this.originY = originY;
			return this;
		}

		public Builder direction (double directionX, double directionY) {
			this.directionX = directionX;
			this.directionY = directionY;
			return this;
		}

		public Builder range (double range) {
			this.range = range;
			return this;
		}

		public Builder sectorAngle (double sectorAngleDegrees) {
			this.sectorAngleDegrees = sectorAngleDegrees;
			return this;
		}

		public Builder maxTargets (int maxTargets) {
			this.maxTargets = maxTargets;
			return this;
		}

		public Builder seed (long seedId) {
			this.seedId = seedId;
			this.seedSpecified = true;
			return this;
		}

		public Builder includeSeed (boolean includeSeed) {
			this.includeSeed = includeSeed;
			return this;
		}

		public Builder maxChainHops (int maxChainHops) {
			this.maxChainHops = maxChainHops;
			return this;
		}

		public Builder worldBounds (WorldBounds worldBounds) {
			this.worldBounds = worldBounds;
			return this;
		}

		public SelectionQuery build () {
			SelectionQuery query = new SelectionQuery(this);
			String error = query.validationError();
			if (error != null) {
				throw new IllegalArgumentException(error);
			}
			return query;
		}
	}
}
