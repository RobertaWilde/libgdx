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

import com.badlogic.gdx.utils.Pool;

/** One row of the "tile - layer - texture - weight - over-limit" table produced by
 * {@link TerrainWeightNormalizer}. Rows are mutable and pooled so normalizing tens of thousands of tiles allocates
 * nothing on the hot path.
 * <ul>
 * <li>{@code sourceLayer} is the authored layer index inside the {@link TerrainTile} (-1 for a merged row that
 * represents several source layers, see {@link #mergedSourceLayers}).</li>
 * <li>{@code textureIndex} is the texture to sample.</li>
 * <li>{@code originalWeight} is what the editor authored, summed across duplicate texture references when
 * merging is enabled.</li>
 * <li>{@code normalizedWeight} is the final, shader-ready weight. All normalized weights of a tile sum to 1 (or are
 * all equal when every authored weight was zero).</li>
 * <li>{@code overLimit} marks rows that had to be removed ({@code normalizedWeight == 0}) and rows of a tile whose
 * distinct layer count exceeded the packed channel budget.</li>
 * </ul> */
public class TerrainBlendEntry implements Pool.Poolable {
	int tileId;
	int sourceLayer;
	int textureIndex;
	float originalWeight;
	float normalizedWeight;
	boolean overLimit;
	/** Distinct source layer indices folded into this row when duplicate textures are merged; null otherwise. */
	int[] mergedSourceLayers;

	/** Called by the pool; application code obtains rows from {@link TerrainBlendTable} instead. */
	public TerrainBlendEntry () {
	}

	void set (int tileId, int sourceLayer, int textureIndex, float originalWeight, float normalizedWeight,
		boolean overLimit, int[] mergedSourceLayers) {
		this.tileId = tileId;
		this.sourceLayer = sourceLayer;
		this.textureIndex = textureIndex;
		this.originalWeight = originalWeight;
		this.normalizedWeight = normalizedWeight;
		this.overLimit = overLimit;
		this.mergedSourceLayers = mergedSourceLayers;
	}

	public int getTileId () {
		return tileId;
	}

	public int getSourceLayer () {
		return sourceLayer;
	}

	public int getTextureIndex () {
		return textureIndex;
	}

	public float getOriginalWeight () {
		return originalWeight;
	}

	public float getNormalizedWeight () {
		return normalizedWeight;
	}

	public boolean isOverLimit () {
		return overLimit;
	}

	public int[] getMergedSourceLayers () {
		return mergedSourceLayers;
	}

	@Override
	public void reset () {
		tileId = 0;
		sourceLayer = 0;
		textureIndex = 0;
		originalWeight = 0f;
		normalizedWeight = 0f;
		overLimit = false;
		mergedSourceLayers = null;
	}

	@Override
	public String toString () {
		return "TerrainBlendEntry{tile=" + tileId + ", layer=" + sourceLayer + ", texture=" + textureIndex
			+ ", original=" + originalWeight + ", normalized=" + normalizedWeight + ", overLimit=" + overLimit + '}';
	}
}
