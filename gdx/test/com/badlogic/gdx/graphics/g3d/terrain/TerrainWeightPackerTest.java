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

public class TerrainWeightPackerTest {

	@Test
	public void packsRowsIntoFixedSizedBufferSlots () {
		TerrainBlendConfig config = new TerrainBlendConfig();
		TerrainTile tile = new TerrainTile(0).addLayer(3, 0.7f).addLayer(7, 0.3f);
		TerrainBlendTable table = new TerrainBlendTable();
		new TerrainWeightNormalizer(config).normalize(tile, table);

		FloatBuffer weights = BufferUtils.newFloatBuffer(config.getMaxLayers());
		FloatBuffer textures = BufferUtils.newFloatBuffer(config.getMaxLayers());
		new TerrainWeightPacker(config).pack(table, new int[] {0}, weights, textures);

		assertArrayEquals(new float[] {0.7f, 0.3f, 0f, 0f},
			new float[] {weights.get(0), weights.get(1), weights.get(2), weights.get(3)}, 1e-6f);
		assertArrayEquals(new float[] {3f, 7f, 0f, 0f},
			new float[] {textures.get(0), textures.get(1), textures.get(2), textures.get(3)}, 0f);
	}

	@Test
	public void packLayoutMatchesBulkNormalizerOutput () {
		TerrainBlendConfig config = new TerrainBlendConfig();
		TerrainTile tile = new TerrainTile(0).addLayer(2, 0.6f).addLayer(4, 0.4f);

		FloatBuffer bulkWeights = BufferUtils.newFloatBuffer(4);
		FloatBuffer bulkTextures = BufferUtils.newFloatBuffer(4);
		TerrainBlendTable table = new TerrainBlendTable();
		new TerrainWeightNormalizer(config).normalizeAll(new TerrainTile[] {tile}, 0, 1, table, bulkWeights,
			bulkTextures, null);

		FloatBuffer packedWeights = BufferUtils.newFloatBuffer(4);
		FloatBuffer packedTextures = BufferUtils.newFloatBuffer(4);
		new TerrainWeightPacker(config).pack(table, new int[] {0}, packedWeights, packedTextures);

		for (int i = 0; i < 4; i++) {
			assertEquals(bulkWeights.get(i), packedWeights.get(i), 0f);
			assertEquals(bulkTextures.get(i), packedTextures.get(i), 0f);
		}
	}

	@Test
	public void supportsFlatFloatArrays () {
		TerrainBlendConfig config = new TerrainBlendConfig();
		TerrainBlendTable table = new TerrainBlendTable();
		new TerrainWeightNormalizer(config).normalize(new TerrainTile(5).addLayer(1, 1f), table);

		float[] weights = new float[4];
		float[] textures = new float[4];
		new TerrainWeightPacker(config).pack(table, new int[] {5}, weights, textures);

		assertArrayEquals(new float[] {1f, 0f, 0f, 0f}, weights, 0f);
		assertArrayEquals(new float[] {1f, 0f, 0f, 0f}, textures, 0f);
	}

	@Test
	public void reportsChannelPackDimensions () {
		TerrainWeightPacker packer = new TerrainWeightPacker(new TerrainBlendConfig().setMaxLayers(8));
		assertEquals(8, packer.getFloatsPerTile());
		assertEquals(2, packer.getPackCount());
	}
}
