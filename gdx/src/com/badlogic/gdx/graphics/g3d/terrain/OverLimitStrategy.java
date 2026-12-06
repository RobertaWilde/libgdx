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

/** How {@link TerrainWeightNormalizer} reduces a tile that keeps more distinct texture layers than the packed
 * channel budget allows. The chosen result is always normalized to sum 1 afterwards, so the shader never receives
 * weights whose sum exceeds 1 (the situation that makes the blend wash out to grey). */
public enum OverLimitStrategy {
	/** Drop the lowest-weight layers until only the channel-budget number remains, then redistribute their weight
	 * proportionally over the survivors. Matches "only keep the strongest splats" editor behaviour and is the
	 * default. */
	DROP_LOWEST,
	/** Keep every distinct layer but scale all weights down by {@code maxLayers / layerCount}, then normalize. No
	 * texture disappears completely; each contribution is simply attenuated. */
	SCALE_ALL
}
