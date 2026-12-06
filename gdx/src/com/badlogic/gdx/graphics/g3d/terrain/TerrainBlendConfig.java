/*******************************************************************************
 * Copyright 2026 See AUTHORS file.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 ******************************************************************************/

package com.badlogic.gdx.graphics.g3d.terrain;

/** Limits and policies used by {@link TerrainWeightNormalizer}.
 * <p>
 * The number of textures that can influence a single tile is bounded by the vertex attribute budget: each packed
 * weight vector holds {@link #channelsPerPack} channels (typically 4, an rgba vec4) and there are at most
 * {@link #maxWeightPacks} such vectors, so {@code maxLayers = channelsPerPack * maxWeightPacks}. With the defaults a
 * tile can blend at most 4 textures in one vec4; exceeding that is the classic cause of the 5th layer greying out
 * because the extra weights never reach the shader. */
public class TerrainBlendConfig {
	/** Channels available in one packed weight vector. A vec4 splat attribute gives 4 channels. */
	public static final int DEFAULT_CHANNELS_PER_PACK = 4;
	/** Number of packed weight vectors supported per tile by the shader/vertex format. */
	public static final int DEFAULT_MAX_WEIGHT_PACKS = 1;
	/** Epsilon used when deciding whether a weight is effectively zero. */
	public static final float DEFAULT_WEIGHT_EPSILON = 1e-7f;

	private int channelsPerPack = DEFAULT_CHANNELS_PER_PACK;
	private int maxWeightPacks = DEFAULT_MAX_WEIGHT_PACKS;
	private OverLimitStrategy overLimitStrategy = OverLimitStrategy.DROP_LOWEST;
	private boolean mergeDuplicateTextures = true;
	private boolean renormalizePartialWeights = true;
	private float weightEpsilon = DEFAULT_WEIGHT_EPSILON;

	/** Maximum number of distinct texture layers one tile may keep after merging duplicate texture references. */
	public int getMaxLayers () {
		return channelsPerPack * maxWeightPacks;
	}

	public int getChannelsPerPack () {
		return channelsPerPack;
	}

	public TerrainBlendConfig setChannelsPerPack (int channelsPerPack) {
		if (channelsPerPack <= 0) throw new IllegalArgumentException("channelsPerPack must be > 0");
		this.channelsPerPack = channelsPerPack;
		return this;
	}

	public int getMaxWeightPacks () {
		return maxWeightPacks;
	}

	public TerrainBlendConfig setMaxWeightPacks (int maxWeightPacks) {
		if (maxWeightPacks <= 0) throw new IllegalArgumentException("maxWeightPacks must be > 0");
		this.maxWeightPacks = maxWeightPacks;
		return this;
	}

	/** Convenience setter: one vec4 of channels and {@code maxLayers / channelsPerPack} packs. Throws if
	 * {@code maxLayers} is not a whole multiple of {@link #getChannelsPerPack()}. */
	public TerrainBlendConfig setMaxLayers (int maxLayers) {
		if (maxLayers <= 0) throw new IllegalArgumentException("maxLayers must be > 0");
		if (maxLayers % channelsPerPack != 0) {
			throw new IllegalArgumentException("maxLayers (" + maxLayers + ") must be a multiple of channelsPerPack ("
				+ channelsPerPack + ")");
		}
		this.maxWeightPacks = maxLayers / channelsPerPack;
		return this;
	}

	public OverLimitStrategy getOverLimitStrategy () {
		return overLimitStrategy;
	}

	public TerrainBlendConfig setOverLimitStrategy (OverLimitStrategy overLimitStrategy) {
		if (overLimitStrategy == null) throw new IllegalArgumentException("overLimitStrategy cannot be null");
		this.overLimitStrategy = overLimitStrategy;
		return this;
	}

	/** When true (default), layers referencing the same texture index are merged into one layer and their weights are
	 * summed before the layer limit is applied. */
	public boolean isMergeDuplicateTextures () {
		return mergeDuplicateTextures;
	}

	public TerrainBlendConfig setMergeDuplicateTextures (boolean mergeDuplicateTextures) {
		this.mergeDuplicateTextures = mergeDuplicateTextures;
		return this;
	}

	/** When true (default), a tile whose positive weights sum to something other than 1 is rescaled so the shader
	 * receives weights summing to 1. Disable to leave sub-1 weights untouched (the missing mass then mixes against
	 * whatever the shader does with the remainder, e.g. a base texture). */
	public boolean isRenormalizePartialWeights () {
		return renormalizePartialWeights;
	}

	public TerrainBlendConfig setRenormalizePartialWeights (boolean renormalizePartialWeights) {
		this.renormalizePartialWeights = renormalizePartialWeights;
		return this;
	}

	public float getWeightEpsilon () {
		return weightEpsilon;
	}

	public TerrainBlendConfig setWeightEpsilon (float weightEpsilon) {
		if (weightEpsilon < 0f || Float.isNaN(weightEpsilon)) {
			throw new IllegalArgumentException("weightEpsilon must be a finite number >= 0");
		}
		this.weightEpsilon = weightEpsilon;
		return this;
	}
}
