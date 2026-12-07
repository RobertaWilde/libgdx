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

/** Identifies the kind of misalignment or binding problem reported for a {@link BoneSocket}. */
public enum SocketIssueKind {
	/** The socket references a parent bone id that cannot be resolved in the {@link com.badlogic.gdx.graphics.g3d.ModelInstance}. */
	MISSING_BONE,

	/** Two or more table rows use the same socket id (duplicate registration). */
	DUPLICATE_SOCKET_ID,

	/** The same socket id was bound more than once (re-binding, e.g. while switching weapons). The table keeps one row
	 * and increments {@link BoneSocket#getBindCount()}, but the repetition is surfaced for diagnostics. */
	REPEATED_BIND,

	/** A local, bind or world matrix contains NaN or infinite values. */
	NON_FINITE_TRANSFORM,

	/** The parent bone has a zero (or near-zero) scale component, which makes matrix decomposition and scale
	 * compensation undefined. */
	INVALID_BONE_SCALE,

	/** The parent bone carries a noticeably non-uniform scale; offsets and rotations can shear when combined with
	 * such a bone. */
	NON_UNIFORM_BONE_SCALE,

	/** The bone's cached {@link com.badlogic.gdx.graphics.g3d.model.Node#globalTransform} does not match the transform
	 * recomputed from the node chain, i.e. transforms were modified without calling
	 * {@link com.badlogic.gdx.graphics.g3d.ModelInstance#calculateTransforms()} (or the animation update). */
	STALE_BONE_TRANSFORM,

	/** The computed socket world transform deviates from an expected/authoritative pose supplied by the caller
	 * (editor ghost, known-good weapon placement, ...). */
	ALIGNMENT_MISMATCH,

	/** The table's cached {@link BoneSocket#worldTransform} disagrees with an independent recomputation from the
	 * bone chain and local offset. */
	TABLE_TRANSFORM_MISMATCH
}
