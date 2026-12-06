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

import com.badlogic.gdx.graphics.glutils.ShaderProgram;

/** GLSL for terrain splat blending and the {@link ShaderProgram} factory for it. The shader assumes weights have
 * already been normalized by {@link TerrainWeightNormalizer}: every fragment receives
 * {@link TerrainBlendConfig#getMaxLayers()} weights summing to 1, so the blend is a convex combination of texture
 * samples and cannot wash out to grey (the symptom of weights whose sum exceeded 1).
 * <p>
 * Vertex attributes expected on the terrain mesh:
 * <ul>
 * <li>{@code a_position} (vec3), {@code a_texCoord0} (vec2, shared splat UVs),</li>
 * <li>{@code a_splatWeight0..} vec4 packs, {@code channelsPerPack} channels each,</li>
 * <li>{@code a_splatTexture0..} float texture indices per channel (GLES2 lacks integer vertex attributes).</li>
 * </ul>
 * Textures are bound to the {@code u_splatTextures} sampler2D array. */
public final class TerrainSplatShader {
	public static final String POSITION_ATTRIBUTE = "a_position";
	public static final String UV_ATTRIBUTE = "a_texCoord0";
	public static final String WEIGHT_ATTRIBUTE_PREFIX = "a_splatWeight";
	public static final String TEXTURE_ATTRIBUTE_PREFIX = "a_splatTexture";
	public static final String SPLAT_TEXTURE_UNIFORM = "u_splatTextures";
	public static final String WORLD_TRANSFORM_UNIFORM = "u_worldTrans";
	public static final String VIEW_PROJECTION_UNIFORM = "u_projViewTrans";

	private TerrainSplatShader () {
	}

	/** Builds and compiles a shader for the given blend configuration. The caller owns and must dispose the returned
	 * program. */
	public static ShaderProgram create (TerrainBlendConfig config) {
		if (config == null) throw new IllegalArgumentException("config cannot be null");
		int packs = config.getMaxWeightPacks();
		int maxLayers = config.getMaxLayers();
		ShaderProgram program = new ShaderProgram(vertexShader(packs), fragmentShader(packs, maxLayers));
		if (!program.isCompiled()) {
			throw new com.badlogic.gdx.utils.GdxRuntimeException("Terrain splat shader compilation failed:\n"
				+ program.getLog());
		}
		return program;
	}

	public static String vertexShader (int packs) {
		StringBuilder attributes = new StringBuilder();
		StringBuilder varyings = new StringBuilder();
		for (int pack = 0; pack < packs; pack++) {
			attributes.append("attribute vec4 ").append(WEIGHT_ATTRIBUTE_PREFIX).append(pack).append(";\n");
			attributes.append("attribute vec4 ").append(TEXTURE_ATTRIBUTE_PREFIX).append(pack).append(";\n");
			varyings.append("varying vec4 v_splatWeight").append(pack).append(";\n");
			varyings.append("varying vec4 v_splatTexture").append(pack).append(";\n");
		}
		StringBuilder forwarding = new StringBuilder();
		for (int pack = 0; pack < packs; pack++) {
			forwarding.append("\tv_splatWeight").append(pack).append(" = ").append(WEIGHT_ATTRIBUTE_PREFIX)
				.append(pack).append(";\n");
			forwarding.append("\tv_splatTexture").append(pack).append(" = ").append(TEXTURE_ATTRIBUTE_PREFIX)
				.append(pack).append(";\n");
		}
		return "attribute vec3 " + POSITION_ATTRIBUTE + ";\n" //
			+ "attribute vec2 " + UV_ATTRIBUTE + ";\n" //
			+ attributes //
			+ "uniform mat4 " + VIEW_PROJECTION_UNIFORM + ";\n" //
			+ "uniform mat4 " + WORLD_TRANSFORM_UNIFORM + ";\n" //
			+ "varying vec2 v_texCoord;\n" //
			+ varyings //
			+ "void main() {\n" //
			+ "\tv_texCoord = " + UV_ATTRIBUTE + ";\n" //
			+ forwarding //
			+ "\tgl_Position = " + VIEW_PROJECTION_UNIFORM + " * " + WORLD_TRANSFORM_UNIFORM
			+ " * vec4(" + POSITION_ATTRIBUTE + ", 1.0);\n" //
			+ "}\n";
	}

	public static String fragmentShader (int packs, int maxLayers) {
		StringBuilder varyings = new StringBuilder();
		for (int pack = 0; pack < packs; pack++) {
			varyings.append("varying vec4 v_splatWeight").append(pack).append(";\n");
			varyings.append("varying vec4 v_splatTexture").append(pack).append(";\n");
		}
		StringBuilder loop = new StringBuilder();
		for (int layer = 0; layer < maxLayers; layer++) {
			int pack = layer / 4;
			String channel;
			switch (layer % 4) {
			case 0:
				channel = "x";
				break;
			case 1:
				channel = "y";
				break;
			case 2:
				channel = "z";
				break;
			default:
				channel = "w";
			}
			loop.append("\t{\n") //
				.append("\t\tfloat w = v_splatWeight").append(pack).append('.').append(channel).append(";\n")
				.append("\t\tint textureIndex = int(v_splatTexture").append(pack).append('.').append(channel)
				.append(" + 0.5);\n") //
				.append("\t\tcolor += texture2D(").append(SPLAT_TEXTURE_UNIFORM)
				.append("[textureIndex], v_texCoord).rgb * w;\n") //
				.append("\t}\n");
		}
		// GLSL ES 1.00 only guarantees constant sampler indices; the unrolled loop with a per-fragment integer
		// index works on virtually all GLES2 drivers and on every GLES3 context. For strictly ES 1.00 hardware,
		// bind a TextureArray and use a constant loop with texture array indexing instead.
		return "#ifdef GL_ES\n" //
			+ "precision mediump float;\n" //
			+ "#endif\n" //
			+ "uniform sampler2D " + SPLAT_TEXTURE_UNIFORM + "[" + maxLayers + "];\n" //
			+ "varying vec2 v_texCoord;\n" //
			+ varyings //
			+ "void main() {\n" //
			+ "\tvec3 color = vec3(0.0);\n" //
			+ loop //
			+ "\tgl_FragColor = vec4(color, 1.0);\n" //
			+ "}\n";
	}
}
