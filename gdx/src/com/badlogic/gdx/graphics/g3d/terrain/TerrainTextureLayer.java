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

/** One splat layer of a terrain tile: a texture reference (identified by a texture array / atlas index) and the
 * blend weight assigned to it before normalization. Layers are authored data; {@link TerrainWeightNormalizer} turns
 * them into the normalized weights consumed by the shader.
 * <p>
 * The same texture may be referenced by more than one layer. The normalizer treats repeated
 * {@link #getTextureIndex() texture indices} as one logical layer and adds their weights together, otherwise the
 * packed channel limit is wasted on duplicate texture fetches. */
public class TerrainTextureLayer {
	private int textureIndex;
	private float weight;

	public TerrainTextureLayer () {
	}

	public TerrainTextureLayer (int textureIndex, float weight) {
		if (textureIndex < 0) throw new IllegalArgumentException("textureIndex must be >= 0");
		if (weight < 0f || Float.isNaN(weight)) throw new IllegalArgumentException("weight must be a finite number >= 0");
		this.textureIndex = textureIndex;
		this.weight = weight;
	}

	public int getTextureIndex () {
		return textureIndex;
	}

	public void setTextureIndex (int textureIndex) {
		if (textureIndex < 0) throw new IllegalArgumentException("textureIndex must be >= 0");
		this.textureIndex = textureIndex;
	}

	public float getWeight () {
		return weight;
	}

	public void setWeight (float weight) {
		if (weight < 0f || Float.isNaN(weight)) throw new IllegalArgumentException("weight must be a finite number >= 0");
		this.weight = weight;
	}

	@Override
	public String toString () {
		return "TerrainTextureLayer{texture=" + textureIndex + ", weight=" + weight + '}';
	}
}
