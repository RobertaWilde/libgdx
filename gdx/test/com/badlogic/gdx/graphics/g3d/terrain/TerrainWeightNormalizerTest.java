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

public class TerrainWeightNormalizerTest {

	private TerrainBlendConfig defaultConfig () {
		return new TerrainBlendConfig();
	}

	private TerrainBlendTable normalize (TerrainBlendConfig config, TerrainTile tile) {
		TerrainBlendTable table = new TerrainBlendTable();
		new TerrainWeightNormalizer(config).normalize(tile, table);
		return table;
	}

	private float normalizedSum (TerrainBlendTable table, int tileId) {
		float sum = 0f;
		for (TerrainBlendEntry row : table.getRows(tileId)) {
			sum += row.getNormalizedWeight();
		}
		return sum;
	}

	@Test
	public void normalizesWeightsSummingToOne () {
		TerrainTile tile = new TerrainTile(1).addLayer(0, 0.5f).addLayer(1, 0.25f).addLayer(2, 0.25f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(3, table.getRowCount());
		assertEquals(1f, normalizedSum(table, 1), 1e-6f);
		assertEquals(0.5f, table.getRow(0).getNormalizedWeight(), 1e-6f);
		assertEquals(0.25f, table.getRow(1).getNormalizedWeight(), 1e-6f);
		assertFalse(table.isTileOverLimit(1));
	}

	@Test
	public void allZeroWeightsFallBackToUniform () {
		TerrainTile tile = new TerrainTile(7).addLayer(0, 0f).addLayer(1, 0f).addLayer(2, 0f).addLayer(3, 0f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(4, table.getRowCount());
		for (TerrainBlendEntry row : table.getRows()) {
			assertEquals(0.25f, row.getNormalizedWeight(), 1e-6f);
			assertEquals(0f, row.getOriginalWeight(), 0f);
		}
		assertEquals(1f, normalizedSum(table, 7), 1e-6f);
		assertFalse(table.isTileOverLimit(7));
	}

	@Test
	public void singleZeroWeightTileGetsFullWeight () {
		TerrainTile tile = new TerrainTile(2).addLayer(5, 0f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(1f, table.getRow(0).getNormalizedWeight(), 1e-6f);
	}

	@Test
	public void weightsSummingAboveOneAreScaledDown () {
		TerrainTile tile = new TerrainTile(3).addLayer(0, 1.5f).addLayer(1, 0.5f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(0.75f, table.getRow(0).getNormalizedWeight(), 1e-6f);
		assertEquals(0.25f, table.getRow(1).getNormalizedWeight(), 1e-6f);
		assertEquals(1f, normalizedSum(table, 3), 1e-6f);
		assertEquals(1.5f, table.getRow(0).getOriginalWeight(), 0f);
	}

	@Test
	public void weightsSummingBelowOneAreRenormalizedByDefault () {
		TerrainTile tile = new TerrainTile(4).addLayer(0, 0.3f).addLayer(1, 0.1f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(0.75f, table.getRow(0).getNormalizedWeight(), 1e-6f);
		assertEquals(0.25f, table.getRow(1).getNormalizedWeight(), 1e-6f);
	}

	@Test
	public void partialWeightsCanBeKeptUntouched () {
		TerrainBlendConfig config = defaultConfig().setRenormalizePartialWeights(false);
		TerrainTile tile = new TerrainTile(5).addLayer(0, 0.3f).addLayer(1, 0.1f);
		TerrainBlendTable table = normalize(config, tile);

	assertEquals(0.3f, table.getRow(0).getNormalizedWeight(), 1e-6f);
		assertEquals(0.1f, table.getRow(1).getNormalizedWeight(), 1e-6f);
	}

	@Test
	public void layerCountExactlyAtLimitIsNotOverLimit () {
		TerrainTile tile = new TerrainTile(6).addLayer(0, 0.4f).addLayer(1, 0.3f).addLayer(2, 0.2f)
			.addLayer(3, 0.1f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(4, table.getRowCount());
		assertFalse(table.isTileOverLimit(6));
		for (TerrainBlendEntry row : table.getRows()) {
			assertFalse(row.isOverLimit());
		}
		assertEquals(1f, normalizedSum(table, 6), 1e-6f);
	}

	@Test
	public void overLimitDropsLowestLayersAndRedistributes () {
		TerrainTile tile = new TerrainTile(8).addLayer(0, 0.50f).addLayer(1, 0.30f).addLayer(2, 0.15f)
			.addLayer(3, 0.04f).addLayer(4, 0.01f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertTrue(table.isTileOverLimit(8));
		assertEquals(5, table.getRowCount());

		TerrainBlendEntry dropped = table.getRow(4);
		assertTrue(dropped.isOverLimit());
		assertEquals(0f, dropped.getNormalizedWeight(), 0f);

		float[] active = new float[4];
		for (int i = 0; i < 4; i++) {
			TerrainBlendEntry row = table.getRow(i);
			assertFalse("surviving rows are not individually over-limit", row.isOverLimit());
			active[i] = row.getNormalizedWeight();
		}
		// The dropped 0.01 layer is redistributed: survivors sum to 0.99, then normalize back to 1.
		assertArrayEquals(new float[] {0.5f / 0.99f, 0.3f / 0.99f, 0.15f / 0.99f, 0.04f / 0.99f}, active, 1e-6f);
		assertEquals(1f, active[0] + active[1] + active[2] + active[3], 1e-6f);
	}

	@Test
	public void overLimitWithZeroWeightRowsDropsOnlyContributingLayers () {
		TerrainTile tile = new TerrainTile(15).addLayer(0, 0.5f).addLayer(1, 0.3f).addLayer(2, 0.2f)
			.addLayer(3, 0f).addLayer(4, 0f).addLayer(5, 0f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertTrue(table.isTileOverLimit(15));
		assertEquals(6, table.getRowCount());
		int droppedContributors = 0;
		int zeroRows = 0;
		for (TerrainBlendEntry row : table.getRows()) {
			if (row.getOriginalWeight() == 0f) {
				zeroRows++;
				assertFalse(row.isOverLimit());
				assertEquals(0f, row.getNormalizedWeight(), 0f);
			} else if (row.getNormalizedWeight() == 0f) {
				droppedContributors++;
				assertTrue(row.isOverLimit());
			}
		}
		assertEquals(3, zeroRows);
		assertEquals(0, droppedContributors);
	}

	@Test
	public void overLimitScaleAllKeepsEveryLayer () {
		TerrainBlendConfig config = defaultConfig().setOverLimitStrategy(OverLimitStrategy.SCALE_ALL);
		TerrainTile tile = new TerrainTile(9).addLayer(0, 0.5f).addLayer(1, 0.3f).addLayer(2, 0.15f)
			.addLayer(3, 0.04f).addLayer(4, 0.01f);
		TerrainBlendTable table = normalize(config, tile);

	assertTrue(table.isTileOverLimit(9));
		assertEquals(5, table.getRowCount());
		assertArrayEquals(new float[] {0.5f, 0.3f, 0.15f, 0.04f, 0.01f},
			new float[] {table.getRow(0).getNormalizedWeight(), table.getRow(1).getNormalizedWeight(),
				table.getRow(2).getNormalizedWeight(), table.getRow(3).getNormalizedWeight(),
				table.getRow(4).getNormalizedWeight()},
			1e-6f);
		assertEquals(1f, normalizedSum(table, 9), 1e-6f);
	}

	@Test
	public void duplicateTextureReferencesAreMerged () {
		TerrainTile tile = new TerrainTile(10).addLayer(0, 0.2f).addLayer(0, 0.3f).addLayer(1, 0.5f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(2, table.getRowCount());
		TerrainBlendEntry merged = table.getRow(0);
		assertEquals(0, merged.getTextureIndex());
		assertEquals(0.5f, merged.getOriginalWeight(), 1e-6f);
		assertEquals(0.5f, merged.getNormalizedWeight(), 1e-6f);
		assertArrayEquals(new int[] {0, 1}, merged.getMergedSourceLayers());
		assertEquals(-1, merged.getSourceLayer());
	}

	@Test
	public void threeReferencesToSameTextureMergeInLayerOrder () {
		TerrainTile tile = new TerrainTile(16).addLayer(2, 0.1f).addLayer(0, 0.2f).addLayer(2, 0.3f)
			.addLayer(1, 0.4f).addLayer(2, 0.5f);
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(3, table.getRowCount());
		TerrainBlendEntry first = table.getRow(0);
		assertEquals(2, first.getTextureIndex());
		assertEquals(0.9f, first.getOriginalWeight(), 1e-6f);
		assertArrayEquals(new int[] {0, 2, 4}, first.getMergedSourceLayers());

		assertEquals(0, table.getRow(1).getTextureIndex());
		assertEquals(1, table.getRow(2).getTextureIndex());
		assertEquals(1f, normalizedSum(table, 16), 1e-6f);
	}

	@Test
	public void mergingDuplicatesCanBringATileBackUnderTheLimit () {
		TerrainTile tile = new TerrainTile(11);
		for (int layer = 0; layer < 6; layer++) {
			tile.addLayer(layer % 3, 0.1f);
		}
		TerrainBlendTable table = normalize(defaultConfig(), tile);

	assertEquals(3, table.getRowCount());
		assertFalse(table.isTileOverLimit(11));
	}

	@Test
	public void mergingCanBeDisabled () {
		TerrainBlendConfig config = defaultConfig().setMergeDuplicateTextures(false);
		TerrainTile tile = new TerrainTile(12).addLayer(0, 0.2f).addLayer(0, 0.3f).addLayer(1, 0.5f);
		TerrainBlendTable table = normalize(config, tile);

	assertEquals(3, table.getRowCount());
	}

	@Test
	public void emptyTilePadsZerosAndDoesNotThrow () {
		TerrainBlendConfig config = defaultConfig();
		TerrainTile tile = new TerrainTile(13);
		FloatBuffer weights = BufferUtils.newFloatBuffer(config.getMaxLayers());
		FloatBuffer textures = BufferUtils.newFloatBuffer(config.getMaxLayers());
		TerrainBlendTable table = new TerrainBlendTable();

		new TerrainWeightNormalizer(config).normalizeAll(new TerrainTile[] {tile}, 0, 1, table, weights, textures,
			new boolean[1]);

	assertEquals(0, table.getRowCount());
		for (int i = 0; i < config.getMaxLayers(); i++) {
			assertEquals(0f, weights.get(i), 0f);
			assertEquals(0f, textures.get(i), 0f);
		}
	}

	@Test
	public void bulkPathPacksFixedSizedSlots () {
		TerrainBlendConfig config = defaultConfig();
		TerrainTile[] tiles = {
			new TerrainTile(0).addLayer(0, 0.7f).addLayer(1, 0.3f),
			new TerrainTile(1).addLayer(2, 1f)};
		FloatBuffer weights = BufferUtils.newFloatBuffer(2 * config.getMaxLayers());
		FloatBuffer textures = BufferUtils.newFloatBuffer(2 * config.getMaxLayers());
		boolean[] overLimit = new boolean[2];
		TerrainBlendTable table = new TerrainBlendTable();

		new TerrainWeightNormalizer(config).normalizeAll(tiles, 0, 2, table, weights, textures, overLimit);

		assertArrayEquals(new float[] {0.7f, 0.3f, 0f, 0f, 1f, 0f, 0f, 0f},
			new float[] {weights.get(0), weights.get(1), weights.get(2), weights.get(3), weights.get(4),
				weights.get(5), weights.get(6), weights.get(7)},
			1e-6f);
		assertArrayEquals(new float[] {0f, 1f, 0f, 0f, 2f, 0f, 0f, 0f},
			new float[] {textures.get(0), textures.get(1), textures.get(2), textures.get(3), textures.get(4),
				textures.get(5), textures.get(6), textures.get(7)},
			0f);
		assertFalse(overLimit[0]);
		assertFalse(overLimit[1]);
	}

	@Test
	public void eightLayerConfigUsesTwoChannelPacks () {
		TerrainBlendConfig config = new TerrainBlendConfig().setMaxLayers(8);
		assertEquals(8, config.getMaxLayers());
		assertEquals(2, config.getMaxWeightPacks());

		TerrainTile tile = new TerrainTile(14);
		for (int layer = 0; layer < 8; layer++) {
			tile.addLayer(layer, 1f);
		}
		TerrainBlendTable table = normalize(config, tile);

	assertEquals(8, table.getRowCount());
		assertFalse(table.isTileOverLimit(14));
		assertEquals(1f, normalizedSum(table, 14), 1e-6f);
	}

	@Test
	public void tableCanBeResetAndReusedWithoutGrowing () {
		TerrainBlendConfig config = defaultConfig();
		TerrainWeightNormalizer normalizer = new TerrainWeightNormalizer(config);
		TerrainBlendTable table = new TerrainBlendTable();

		normalizer.normalize(new TerrainTile(0).addLayer(0, 1f).addLayer(1, 1f), table);
		assertEquals(2, table.getRowCount());

		table.reset();
		assertEquals(0, table.getRowCount());
		assertEquals(0, table.getOverLimitTileIds().size());

		normalizer.normalize(new TerrainTile(1).addLayer(0, 1f), table);
		assertEquals(1, table.getRowCount());
		assertEquals(1, table.getRow(0).getTileId());
	}
}
