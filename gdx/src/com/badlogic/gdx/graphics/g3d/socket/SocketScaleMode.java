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

package com.badlogic.gdx.graphics.g3d.socket;

/** Controls how a {@link BoneSocket} treats the scale of its parent bone when computing the per-frame world
 * transform.
 * <p>
 * The socket offset is always authored in the parent bone's <b>local coordinate frame</b> and the world transform
 * is built by multiplying the model instance transform, the bone's current world transform and the socket's local
 * transform. The two modes differ only in whether scale changes of the bone after the bind pose are propagated to
 * the authored offset. */
public enum SocketScaleMode {
	/** Plain hierarchy inheritance: {@code world = instance * bone.global * local}. The bone's scale (including
	 * animated or character scale) propagates to the socket exactly like it propagates to child nodes. This is the
	 * standard node-graph behavior and the default. */
	INHERIT,

	/** Scale compensation: the offset translation is rescaled by the ratio between the bone's effective scale at
	 * binding time (captured in {@link BoneSocket#getBindBoneGlobal()}) and its current scale, so an offset authored
	 * in the bind pose keeps its bind-time displacement even when the bone is scaled at runtime. Rotation and the
	 * socket's own scale are untouched. Bones with a zero/non-finite current scale fall back to plain inheritance and
	 * are reported by {@link SocketAlignmentDetector}. */
	COMPENSATE_BIND_SCALE
}
