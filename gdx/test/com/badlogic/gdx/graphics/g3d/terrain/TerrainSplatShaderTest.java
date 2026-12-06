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

import org.junit.Test;

public class TerrainSplatShaderTest {

	@Test
	public void defaultConfigGeneratesOneVec4Pack () {
		TerrainBlendConfig config = new TerrainBlendConfig();
		String vertex = TerrainSplatShader.vertexShader(config.getMaxWeightPacks());
		String fragment = TerrainSplatShader.fragmentShader(config.getMaxWeightPacks(), config.getMaxLayers());

		assertTrue(vertex.contains("attribute vec4 " + TerrainSplatShader.WEIGHT_ATTRIBUTE_PREFIX + "0;"));
		assertTrue(vertex.contains("attribute vec4 " + TerrainSplatShader.TEXTURE_ATTRIBUTE_PREFIX + "0;"));
		assertFalse(vertex.contains(TerrainSplatShader.WEIGHT_ATTRIBUTE_PREFIX + "1"));

		assertTrue(fragment.contains("uniform sampler2D " + TerrainSplatShader.SPLAT_TEXTURE_UNIFORM + "[4];"));
		assertEquals(4, countOccurrences(fragment, "texture2D(" + TerrainSplatShader.SPLAT_TEXTURE_UNIFORM));
		assertTrue(fragment.contains("v_splatWeight0.x"));
		assertTrue(fragment.contains("v_splatWeight0.w"));
	}

	@Test
	public void eightLayerConfigGeneratesTwoPacks () {
		TerrainBlendConfig config = new TerrainBlendConfig().setMaxLayers(8);
		String vertex = TerrainSplatShader.vertexShader(config.getMaxWeightPacks());
		String fragment = TerrainSplatShader.fragmentShader(config.getMaxWeightPacks(), config.getMaxLayers());

		assertTrue(vertex.contains(TerrainSplatShader.WEIGHT_ATTRIBUTE_PREFIX + "0;"));
		assertTrue(vertex.contains(TerrainSplatShader.WEIGHT_ATTRIBUTE_PREFIX + "1;"));
		assertTrue(fragment.contains(TerrainSplatShader.SPLAT_TEXTURE_UNIFORM + "[8]"));
		assertTrue(fragment.contains("v_splatWeight1.x"));
		assertEquals(8, countOccurrences(fragment, "texture2D(" + TerrainSplatShader.SPLAT_TEXTURE_UNIFORM));
	}

	@Test
	public void threeChannelPackUsesWholeChannels () {
		TerrainBlendConfig config = new TerrainBlendConfig().setChannelsPerPack(3).setMaxWeightPacks(2);
		assertEquals(6, config.getMaxLayers());
		String fragment = TerrainSplatShader.fragmentShader(config.getMaxWeightPacks(), config.getMaxLayers());
		assertEquals(6, countOccurrences(fragment, "texture2D(" + TerrainSplatShader.SPLAT_TEXTURE_UNIFORM));
	}

	private int countOccurrences (String text, String token) {
		int count = 0;
		int index = 0;
		while ((index = text.indexOf(token, index)) >= 0) {
			count++;
			index += token.length();
		}
		return count;
	}
}
