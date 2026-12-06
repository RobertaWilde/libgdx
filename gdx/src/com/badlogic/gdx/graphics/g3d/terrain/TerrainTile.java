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

import com.badlogic.gdx.utils.Array;

/** A terrain tile and the splat layers authored on it. A tile owns an ordered list of {@link TerrainTextureLayer}
 * entries; the order is stable and is preserved during normalization so the editor and the runtime agree on which
 * layer fills which packed channel. */
public class TerrainTile {
	private final int tileId;
	private final Array<TerrainTextureLayer> layers = new Array<TerrainTextureLayer>(true, 4, TerrainTextureLayer.class);

	public TerrainTile (int tileId) {
		this.tileId = tileId;
	}

	public int getTileId () {
		return tileId;
	}

	public Array<TerrainTextureLayer> getLayers () {
		return layers;
	}

	public int getLayerCount () {
		return layers.size;
	}

	public TerrainTextureLayer getLayer (int index) {
		return layers.get(index);
	}

	public TerrainTile addLayer (int textureIndex, float weight) {
		layers.add(new TerrainTextureLayer(textureIndex, weight));
		return this;
	}

	public TerrainTile addLayer (TerrainTextureLayer layer) {
		if (layer == null) throw new IllegalArgumentException("layer cannot be null");
		layers.add(layer);
		return this;
	}

	public void removeLayer (int index) {
		layers.removeIndex(index);
	}

	public void clearLayers () {
		layers.clear();
	}

	@Override
	public String toString () {
		return "TerrainTile{tileId=" + tileId + ", layers=" + layers.size + '}';
	}
}
