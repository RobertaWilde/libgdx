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

/** Packs normalized {@link TerrainBlendTable} rows into the flat float layout expected by the terrain vertex
 * attributes: per tile one slot of {@link TerrainBlendConfig#getMaxLayers()} weights followed (in a second buffer)
 * by the matching texture indices. Each group of {@link TerrainBlendConfig#getChannelsPerPack()} entries is one
 * vec4 channel pack. Unused channels are zero, so the shader multiplies them against nothing.
 * <p>
 * The normalizer can already emit this layout directly while normalizing; this class is the alternative entry point
 * when a table already exists or weights are produced by another tool. */
public class TerrainWeightPacker {
	private final TerrainBlendConfig config;

	public TerrainWeightPacker (TerrainBlendConfig config) {
		if (config == null) throw new IllegalArgumentException("config cannot be null");
		this.config = config;
	}
	public TerrainBlendConfig getConfig () {
		return config;
	}

	/** Number of floats per tile in each packed buffer. */
	public int getFloatsPerTile () {
		return config.getMaxLayers();
	}

	/** Number of vec4 (or channel-pack) attributes consumed per tile. */
	public int getPackCount () {
		return config.getMaxWeightPacks();
	}

	/** Packs every row of {@code table} for the tiles in {@code tileIds}. Each tile gets a fixed
	 * {@code maxLayers} float slot; missing rows are padded with zero weight / zero texture index. */
	public void pack (TerrainBlendTable table, int[] tileIds, FloatBuffer weightBuffer, FloatBuffer textureBuffer) {
		if (table == null || tileIds == null || weightBuffer == null) {
			throw new IllegalArgumentException("table, tileIds and weightBuffer cannot be null");
		}
		int maxLayers = config.getMaxLayers();
		if (weightBuffer.remaining() < (long)tileIds.length * maxLayers) {
			throw new GdxRuntimeException("weightBuffer too small for " + tileIds.length + " tiles");
		}
		if (textureBuffer != null && textureBuffer.remaining() < (long)tileIds.length * maxLayers) {
			throw new GdxRuntimeException("textureBuffer too small for " + tileIds.length + " tiles");
		}
		for (int tile = 0; tile < tileIds.length; tile++) {
			packOneTile(table, tileIds[tile], maxLayers, weightBuffer, textureBuffer);
		}
	}

	private void packOneTile (TerrainBlendTable table, int tileId, int maxLayers, FloatBuffer weightBuffer,
		FloatBuffer textureBuffer) {
		int written = 0;
		for (int row = 0; row < table.getRowCount() && written < maxLayers; row++) {
			TerrainBlendEntry entry = table.getRow(row);
			if (entry.getTileId() != tileId || entry.getNormalizedWeight() <= 0f) continue;
			weightBuffer.put(entry.getNormalizedWeight());
			if (textureBuffer != null) textureBuffer.put((float)entry.getTextureIndex());
			written++;
		}
		for (int padding = written; padding < maxLayers; padding++) {
			weightBuffer.put(0f);
			if (textureBuffer != null) textureBuffer.put(0f);
		}
	}

	/** Flat-array variant for callers that keep mesh data in {@code float[]} instead of NIO buffers. */
	public void pack (TerrainBlendTable table, int[] tileIds, float[] weights, float[] textureIndices) {
		if (weights == null) throw new IllegalArgumentException("weights cannot be null");
		int maxLayers = config.getMaxLayers();
		if (weights.length < tileIds.length * maxLayers) {
			throw new GdxRuntimeException("weights array too small for " + tileIds.length + " tiles");
		}
		if (textureIndices != null && textureIndices.length < tileIds.length * maxLayers) {
			throw new GdxRuntimeException("textureIndices array too small for " + tileIds.length + " tiles");
		}
		for (int tile = 0; tile < tileIds.length; tile++) {
			int base = tile * maxLayers;
			int written = 0;
			for (int row = 0; row < table.getRowCount() && written < maxLayers; row++) {
				TerrainBlendEntry entry = table.getRow(row);
				if (entry.getTileId() != tileIds[tile] || entry.getNormalizedWeight() <= 0f) continue;
				weights[base + written] = entry.getNormalizedWeight();
				if (textureIndices != null) textureIndices[base + written] = entry.getTextureIndex();
				written++;
			}
			for (int padding = written; padding < maxLayers; padding++) {
				weights[base + padding] = 0f;
				if (textureIndices != null) textureIndices[base + padding] = 0f;
			}
		}
	}
}
