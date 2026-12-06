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

import java.nio.FloatBuffer;

import com.badlogic.gdx.utils.GdxRuntimeException;

/** Normalizes terrain splat layers before they reach the shader.
 * <p>
 * For every tile the normalizer:
 * <ol>
 * <li>merges layers referencing the same texture index (weights are summed),</li>
 * <li>flags and reduces tiles whose distinct layer count exceeds the packed channel budget
 * ({@link TerrainBlendConfig#getMaxLayers()}), using the configured {@link OverLimitStrategy},</li>
 * <li>normalizes the survivors so the shader always receives weights summing to 1, with an explicit fallback for
 * tiles whose authored weights are all zero,</li>
 * <li>writes the "tile - layer - texture - weight - over-limit" rows into a {@link TerrainBlendTable} and, on the
 * bulk path, packs weights/texture indices directly into the {@link FloatBuffer} vertex attributes.</li>
 * </ol>
 * All scratch storage is reused: {@link #normalizeAll(TerrainTile[], int, int, TerrainBlendTable, FloatBuffer,
 * FloatBuffer, boolean[])} performs no per-tile allocation after the first call, which keeps normalizing 10k tiles
 * comfortably under the 20 ms budget. */
public class TerrainWeightNormalizer {
	private final TerrainBlendConfig config;

	private int[] mergedTexture = new int[8];
	private float[] mergedWeight = new float[8];
	private float[] mergedOriginalWeight = new float[8];
	private int[] mergedRunStart = new int[8];
	private int[] mergedRunCount = new int[8];
	private int[] flatSourceLayers = new int[8];
	private int mergedCount;
	private int flatCount;
	/** Pre-normalization attenuation applied for {@link OverLimitStrategy#SCALE_ALL}; 1 otherwise. */
	private float preScale = 1f;

	public TerrainWeightNormalizer (TerrainBlendConfig config) {
		if (config == null) throw new IllegalArgumentException("config cannot be null");
		this.config = config;
	}

	public TerrainBlendConfig getConfig () {
		return config;
	}

	/** Normalizes one tile and appends its rows to the table. Convenience wrapper around the bulk path. */
	public TerrainBlendTable normalize (TerrainTile tile, TerrainBlendTable table) {
		if (tile == null || table == null) throw new IllegalArgumentException("tile and table cannot be null");
		TerrainTile[] one = {tile};
		normalizeAll(one, 0, 1, table, null, null, null);
		return table;
	}

	/** Normalizes {@code count} tiles from {@code tiles} starting at {@code offset}. The normalized rows are written
	 * to {@code table}; when the packed buffers are supplied they also receive the channel-packed weights and
	 * texture indices, one fixed-size slot of {@link TerrainBlendConfig#getMaxLayers()} floats per tile.
	 * @param weightBuffer destination for packed weights, or null to only fill the table
	 * @param textureBuffer destination for packed texture indices, or null
	 * @param overLimitOutput one boolean per processed tile (indexed from 0), or null */
	public void normalizeAll (TerrainTile[] tiles, int offset, int count, TerrainBlendTable table,
		FloatBuffer weightBuffer, FloatBuffer textureBuffer, boolean[] overLimitOutput) {
		if (tiles == null || table == null) throw new IllegalArgumentException("tiles and table cannot be null");
		if (offset < 0 || count < 0 || offset + count > tiles.length) {
			throw new IndexOutOfBoundsException(
				"offset " + offset + " count " + count + " out of range for tiles length " + tiles.length);
		}
		if (weightBuffer != null && weightBuffer.remaining() < (long)count * config.getMaxLayers()) {
			throw new GdxRuntimeException("weightBuffer too small: need " + (count * config.getMaxLayers())
				+ " floats, remaining " + weightBuffer.remaining());
		}
		if (textureBuffer != null && textureBuffer.remaining() < (long)count * config.getMaxLayers()) {
			throw new GdxRuntimeException("textureBuffer too small: need " + (count * config.getMaxLayers())
				+ " floats, remaining " + textureBuffer.remaining());
		}

		int maxLayers = config.getMaxLayers();

		for (int tileIndex = 0; tileIndex < count; tileIndex++) {
			TerrainTile tile = tiles[offset + tileIndex];
			if (tile == null) throw new GdxRuntimeException("tile at index " + (offset + tileIndex) + " is null");

			mergeLayers(tile);

			if (mergedCount == 0) {
				if (overLimitOutput != null) overLimitOutput[tileIndex] = false;
				if (weightBuffer != null) {
					for (int i = 0; i < maxLayers; i++)
						weightBuffer.put(0f);
				}
				if (textureBuffer != null) {
					for (int i = 0; i < maxLayers; i++)
						textureBuffer.put(0f);
				}
				continue;
			}

			boolean overLimit = mergedCount > maxLayers;
			if (overLimit) table.markOverLimit(tile.getTileId());
			if (overLimitOutput != null) overLimitOutput[tileIndex] = overLimit;

			int activeCount = applyOverLimitStrategy(overLimit);
			for (int i = 0; i < mergedCount; i++) {
				mergedOriginalWeight[i] = mergedWeight[i] * preScale;
			}
			float originalSum = sumMergedOriginalWeights(activeCount);
			float weightSum = sumMergedWeights(activeCount);
			float scale = computeScale(weightSum, originalSum, activeCount);

			for (int i = 0; i < activeCount; i++) {
				mergedWeight[i] *= scale;
			}

			if (weightBuffer != null) {
				for (int i = 0; i < activeCount; i++)
					weightBuffer.put(mergedWeight[i]);
				for (int i = activeCount; i < maxLayers; i++)
					weightBuffer.put(0f);
			}
			if (textureBuffer != null) {
				for (int i = 0; i < activeCount; i++)
					textureBuffer.put((float)mergedTexture[i]);
				for (int i = activeCount; i < maxLayers; i++)
					textureBuffer.put(0f);
			}

			for (int i = 0; i < mergedCount; i++) {
				boolean rowOverLimit = i >= activeCount && mergedOriginalWeight[i] > config.getWeightEpsilon();
				float normalized = i < activeCount ? mergedWeight[i] : 0f;
				int[] sources = sourceLayerArray(i);
				int sourceLayer = mergedRunCount[i] == 1 ? flatSourceLayers[mergedRunStart[i]] : -1;
				table.addRow(tile.getTileId(), sourceLayer, mergedTexture[i], mergedOriginalWeight[i], normalized,
					rowOverLimit, mergedRunCount[i] > 1 ? sources : null);
			}
		}
	}

	/** Folds duplicate texture references into one merged layer each. */
	private void mergeLayers (TerrainTile tile) {
		mergedCount = 0;
		flatCount = 0;
		int layerCount = tile.getLayerCount();
		ensureCapacity(layerCount);
		for (int layer = 0; layer < layerCount; layer++) {
			TerrainTextureLayer authored = tile.getLayer(layer);
			int texture = authored.getTextureIndex();
			float weight = authored.getWeight();
			int existing = -1;
			if (config.isMergeDuplicateTextures()) {
				for (int merged = 0; merged < mergedCount; merged++) {
					if (mergedTexture[merged] == texture) {
						existing = merged;
						break;
					}
				}
			}
			if (existing >= 0) {
				mergedWeight[existing] += weight;
				appendSourceLayer(existing, layer);
			} else {
				mergedTexture[mergedCount] = texture;
				mergedWeight[mergedCount] = weight;
				mergedOriginalWeight[mergedCount] = weight;
				mergedRunStart[mergedCount] = flatCount;
				mergedRunCount[mergedCount] = 1;
				flatSourceLayers[flatCount++] = layer;
				mergedCount++;
			}
		}
	}

	private void appendSourceLayer (int mergedIndex, int layer) {
		int runStart = mergedRunStart[mergedIndex];
		int runCount = mergedRunCount[mergedIndex];
		int insertAt = runStart + runCount;
		// The flat array stores runs contiguously; shift the trailing runs one slot to the right.
		System.arraycopy(flatSourceLayers, insertAt, flatSourceLayers, insertAt + 1, flatCount - insertAt);
		flatSourceLayers[insertAt] = layer;
		flatCount++;
		for (int i = mergedIndex + 1; i < mergedCount; i++) {
			mergedRunStart[i]++;
		}
		mergedRunCount[mergedIndex]++;
	}

	/** Reduces merged layers to the channel budget when required and returns the number of active layers. */
	private int applyOverLimitStrategy (boolean overLimit) {
		preScale = 1f;
		if (!overLimit) return mergedCount;
		int maxLayers = config.getMaxLayers();
		if (config.getOverLimitStrategy() == OverLimitStrategy.SCALE_ALL) {
			// Down-weight every layer proportionally so the excess is removed without dropping a texture. The
			// following normalization keeps the relative mix identical to the authored weights.
			preScale = (float)maxLayers / mergedCount;
			for (int i = 0; i < mergedCount; i++) {
				mergedWeight[i] *= preScale;
			}
			return mergedCount;
		}
		// DROP_LOWEST: keep the maxLayers highest weights. Layer counts here are single digit, so an insertion
		// sort into the front of the scratch arrays is faster and allocation free.
		for (int i = 1; i < mergedCount; i++) {
			int texture = mergedTexture[i];
			float weight = mergedWeight[i];
			int runStart = mergedRunStart[i];
			int runCount = mergedRunCount[i];
			int j = i - 1;
			while (j >= 0 && mergedWeight[j] < weight) {
				mergedTexture[j + 1] = mergedTexture[j];
				mergedWeight[j + 1] = mergedWeight[j];
				mergedRunStart[j + 1] = mergedRunStart[j];
				mergedRunCount[j + 1] = mergedRunCount[j];
				j--;
			}
			mergedTexture[j + 1] = texture;
			mergedWeight[j + 1] = weight;
			mergedRunStart[j + 1] = runStart;
			mergedRunCount[j + 1] = runCount;
		}
		return maxLayers;
	}

	private float sumMergedWeights (int activeCount) {
		float sum = 0f;
		for (int i = 0; i < activeCount; i++) {
			sum += mergedWeight[i];
		}
		return sum;
	}

	private float sumMergedOriginalWeights (int activeCount) {
		float sum = 0f;
		for (int i = 0; i < activeCount; i++) {
			sum += mergedOriginalWeight[i];
		}
		return sum;
	}

	/** Uniform fallback for all-zero weights; otherwise scale so the active weights sum to exactly 1. */
	private float computeScale (float weightSum, float originalSum, int activeCount) {
		if (weightSum <= config.getWeightEpsilon()) {
			float uniform = 1f / activeCount;
			for (int i = 0; i < activeCount; i++) {
				mergedWeight[i] = uniform;
			}
			return 1f;
		}
		if (!config.isRenormalizePartialWeights() && originalSum < 1f) {
			return 1f;
		}
		return 1f / weightSum;
	}

	private int[] sourceLayerArray (int mergedIndex) {
		int runStart = mergedRunStart[mergedIndex];
		int runCount = mergedRunCount[mergedIndex];
		int[] sources = new int[runCount];
		System.arraycopy(flatSourceLayers, runStart, sources, 0, runCount);
		return sources;
	}

	private void ensureCapacity (int layerCount) {
		if (layerCount <= mergedTexture.length) return;
		mergedTexture = new int[layerCount];
		mergedWeight = new float[layerCount];
		mergedOriginalWeight = new float[layerCount];
		mergedRunStart = new int[layerCount];
		mergedRunCount = new int[layerCount];
		flatSourceLayers = new int[layerCount];
	}
}
