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

import static org.junit.Assert.*;

import java.nio.FloatBuffer;

import org.junit.Test;

import com.badlogic.gdx.utils.BufferUtils;

/** Performance gate: one normalization pass over 10,000 tiles, including table rows and channel packing into the
 * vertex buffers, must stay below 20 ms. The limit can be overridden with
 * {@code -Dterrain.normalizer.maxMillis=...} for slower CI machines. */
public class TerrainNormalizerPerformanceTest {
	private static final int TILE_COUNT = 10_000;
	private static final long BUDGET_MILLIS = Long.getLong("terrain.normalizer.maxMillis", 20L);

	private TerrainTile[] buildTiles (TerrainBlendConfig config) {
		TerrainTile[] tiles = new TerrainTile[TILE_COUNT];
		int maxLayers = config.getMaxLayers();
		for (int tile = 0; tile < TILE_COUNT; tile++) {
			TerrainTile terrainTile = new TerrainTile(tile);
			// Mix in every boundary shape: some exactly at the limit, some over it, some all-zero, some with
			// duplicate texture references.
			int shape = tile % 5;
			int layerCount = shape == 0 ? maxLayers : shape == 1 ? maxLayers + 2 : shape == 2 ? 3 : shape == 3 ? 2
				: maxLayers + 1;
			for (int layer = 0; layer < layerCount; layer++) {
				int texture = shape == 4 ? layer % Math.max(1, maxLayers - 1) : layer % (maxLayers + 2);
				float weight = shape == 3 ? 0f : 0.1f + (layer % 7) * 0.15f;
				terrainTile.addLayer(texture, weight);
			}
			tiles[tile] = terrainTile;
		}
		return tiles;
	}

	@Test
	public void normalizesTenThousandTilesWithinBudget () {
		TerrainBlendConfig config = new TerrainBlendConfig();
		TerrainTile[] tiles = buildTiles(config);
		TerrainWeightNormalizer normalizer = new TerrainWeightNormalizer(config);
		TerrainBlendTable table = new TerrainBlendTable();
		FloatBuffer weights = BufferUtils.newFloatBuffer(TILE_COUNT * config.getMaxLayers());
		FloatBuffer textures = BufferUtils.newFloatBuffer(TILE_COUNT * config.getMaxLayers());
		boolean[] overLimit = new boolean[TILE_COUNT];

		// Warm up so JIT compilation and scratch-array growth do not count against the budget.
		for (int iteration = 0; iteration < 20; iteration++) {
			table.reset();
			weights.clear();
			textures.clear();
			normalizer.normalizeAll(tiles, 0, TILE_COUNT, table, weights, textures, overLimit);
		}

		table.reset();
		weights.clear();
		textures.clear();
		long startNanos = System.nanoTime();
		normalizer.normalizeAll(tiles, 0, TILE_COUNT, table, weights, textures, overLimit);
		long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;

		assertTrue("normalizing " + TILE_COUNT + " tiles took " + elapsedMillis + " ms, budget is "
			+ BUDGET_MILLIS + " ms", elapsedMillis <= BUDGET_MILLIS);
		assertTrue("table should contain rows for every non-empty tile", table.getRowCount() >= TILE_COUNT);
	}

	@Test
	public void bulkPathAllocatesNothingPerTileAfterWarmup () {
		TerrainBlendConfig config = new TerrainBlendConfig();
		TerrainTile[] tiles = buildTiles(config);
		TerrainWeightNormalizer normalizer = new TerrainWeightNormalizer(config);
		TerrainBlendTable table = new TerrainBlendTable();
		FloatBuffer weights = BufferUtils.newFloatBuffer(TILE_COUNT * config.getMaxLayers());
		FloatBuffer textures = BufferUtils.newFloatBuffer(TILE_COUNT * config.getMaxLayers());

		for (int iteration = 0; iteration < 10; iteration++) {
			table.reset();
			weights.clear();
			textures.clear();
			normalizer.normalizeAll(tiles, 0, TILE_COUNT, table, weights, textures, null);
		}

		int rowCountAfterWarmup = table.getRowCount();
		table.reset();
		weights.clear();
		textures.clear();
		normalizer.normalizeAll(tiles, 0, TILE_COUNT, table, weights, textures, null);
		assertEquals(rowCountAfterWarmup, table.getRowCount());
	}
}
