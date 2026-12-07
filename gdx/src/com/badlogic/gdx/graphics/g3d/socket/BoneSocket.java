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

import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;

/** One row of the socket table: a named attachment point (the "socket" / 挂点) bound to a parent bone, carrying a
 * local offset in the bone's coordinate frame and the world transform recomputed every frame.
 * <p>
 * The four structural columns required by the socket table are directly available:
 * <ol>
 * <li>{@link #id} - the socket (attachment point) id, e.g. {@code "weapon_right_hand"};</li>
 * <li>{@link #bone} / {@link #boneId} - the parent bone ({@link Node});</li>
 * <li>{@link #localTransform} - the offset relative to the bone, expressed in <b>bone local coordinates</b>;</li>
 * <li>{@link #worldTransform} - the resulting world transform, refreshed by {@link BoneSocketTable#update()}.</li>
 * </ol>
 *
 * <h2>Transform inheritance</h2>
 * The per-frame result follows the same convention as {@link Node#calculateWorldTransform()} and
 * {@link com.badlogic.gdx.graphics.g3d.ModelInstance#getRenderable}:
 * <pre>world = modelInstance.transform * bone.globalTransform * localTransform</pre>
 * so the full bone hierarchy (parent bones, animations, root placement) is inherited. Using the bone's
 * {@link Node#localTransform} directly - the usual cause of a weapon ending up on the back or at the origin - is
 * never done.
 *
 * <h2>Bind pose and scale compensation</h2>
 * When the socket is bound, {@link #captureBindPose()} snapshots the bone's current world matrix into
 * {@link #bindBoneGlobal}, i.e. the pose the offset was authored against. An offset given as a bind-time world
 * placement can be converted into bone-local coordinates with {@link #setOffsetFromBindWorld(Matrix4)}; the
 * inverse bind matrix removes the bone's bind scale from the stored local offset. With
 * {@link SocketScaleMode#COMPENSATE_BIND_SCALE} the offset translation is additionally rescaled by the
 * bind-to-current scale ratio every frame, so scaling the bone after binding does not move the attachment. */
public class BoneSocket {
	/** Deterministic identity used as the world value of an unresolved (missing bone) socket. */
	static final Matrix4 IDENTITY = new Matrix4();

	/** The socket id; unique within a {@link BoneSocketTable}. */
	public final String id;

	/** Id of the parent bone this socket is bound to. Kept even when {@link #bone} could not be resolved so that
	 * {@link BoneSocketTable#resolveBones()} can retry. */
	public String boneId;

	/** The resolved parent bone, or null when {@link #boneId} is missing from the model instance. */
	public Node bone;

	/** The socket's offset relative to {@link #bone}, expressed in the bone's local coordinate system. Never null. */
	public final Matrix4 localTransform = new Matrix4();

	/** The socket's world transform (including the owning {@link com.badlogic.gdx.graphics.g3d.ModelInstance}
	 * transform). Refreshed on every {@link BoneSocketTable#update()}. */
	public final Matrix4 worldTransform = new Matrix4();

	/** Snapshot of the parent bone's world transform at binding time (the bind/rest pose). */
	public final Matrix4 bindBoneGlobal = new Matrix4();

	/** Scale compensation mode for this socket. */
	public SocketScaleMode scaleMode = SocketScaleMode.INHERIT;

	/** Number of times this socket id has been bound (1 for the initial binding, &gt;1 for repeated binding). */
	public int bindCount = 1;

	/** True when the parent bone is resolved; numeric validity is checked by {@link SocketAlignmentDetector}. */
	public boolean valid;

	private boolean hasBindPose;
	private final Vector3 tmpTranslation = new Vector3();
	private final Vector3 tmpBindScale = new Vector3();
	private final Vector3 tmpCurrentScale = new Vector3();
	private final Matrix4 compensatedLocal = new Matrix4();

	/** Creates a socket row.
	 * @param id the unique socket id
	 * @param boneId the parent bone id (may be null when {@code bone} is provided)
	 * @param bone the resolved parent bone, or null if missing
	 * @param localTransform the bone-local offset matrix, or null for identity
	 * @param scaleMode the scale mode to use (null defaults to {@link SocketScaleMode#INHERIT}) */
	public BoneSocket (String id, String boneId, Node bone, Matrix4 localTransform, SocketScaleMode scaleMode) {
		if (id == null || id.length() == 0) throw new IllegalArgumentException("BoneSocket id must not be null or empty");
		this.id = id;
		this.boneId = boneId;
		this.bone = bone;
		if (this.boneId == null && bone != null) this.boneId = bone.id;
		if (localTransform != null) this.localTransform.set(localTransform);
		this.scaleMode = scaleMode == null ? SocketScaleMode.INHERIT : scaleMode;
		this.valid = bone != null;
	}

	/** @return true after {@link #captureBindPose()} recorded the parent bone's bind pose. */
	public boolean hasBindPose () {
		return hasBindPose;
	}

	/** Replaces the bone-local offset with a copy of the given matrix. */
	public BoneSocket setLocalTransform (Matrix4 localTransform) {
		if (localTransform != null) this.localTransform.set(localTransform);
		return this;
	}

	/** Sets the bone-local offset from translation, rotation and scale (the offset is expressed in bone local
	 * coordinates). */
	public BoneSocket setLocalOffset (Vector3 translation, Quaternion rotation, Vector3 scale) {
		this.localTransform.set(translation, rotation, scale);
		return this;
	}

	/** Sets only the translation part of the bone-local offset, preserving its rotation and scale. */
	public BoneSocket setLocalTranslation (float x, float y, float z) {
		this.localTransform.getTranslation(tmpTranslation);
		this.localTransform.setTranslation(x, y, z);
		return this;
	}

	/** Sets only the rotation part of the bone-local offset, preserving its translation and scale. */
	public BoneSocket setLocalRotation (Quaternion rotation) {
		Vector3 translation = this.localTransform.getTranslation(new Vector3());
		Vector3 scale = this.localTransform.getScale(new Vector3());
		this.localTransform.set(translation, rotation, scale);
		return this;
	}

	/** Snapshots the current {@link Node#getGlobalTransform() global transform} of the parent bone as the bind pose.
	 * Call this while the skeleton is in its rest/bind pose (the table does so automatically on binding). */
	public BoneSocket captureBindPose () {
		if (bone != null) {
			bindBoneGlobal.set(bone.globalTransform);
			hasBindPose = true;
		}
		return this;
	}

	/** Derives the bone-local offset from a socket placement expressed in model/world space at bind time:
	 * {@code local = bindBoneGlobal.inv() * bindSocketWorld}. The inverse bind transform compensates the bone's
	 * bind scale, so the stored offset is a true bone-local transform. The bind pose is captured first when missing. */
	public BoneSocket setOffsetFromBindWorld (Matrix4 bindSocketWorld) {
		if (!hasBindPose) captureBindPose();
		if (hasBindPose && bindSocketWorld != null)
			localTransform.set(bindBoneGlobal).inv().mul(bindSocketWorld);
		return this;
	}

	/** @return the world-space position of the socket (translation column of {@link #worldTransform}). */
	public Vector3 getWorldPosition (Vector3 out) {
		return worldTransform.getTranslation(out);
	}

	/** Re-resolves the parent bone after a missing binding became available (e.g. the model instance was rebuilt). */
	public BoneSocket resolveBone (Node bone) {
		this.bone = bone;
		if (bone != null) {
			if (boneId == null) boneId = bone.id;
			valid = true;
			captureBindPose();
		}
		return this;
	}

	/** Recomputes {@link #worldTransform} for this frame. Package-private: driven by {@link BoneSocketTable#update()}.
	 * @param instanceTransform the owning {@link com.badlogic.gdx.graphics.g3d.ModelInstance#transform}, or null for
	 *            identity */
	void update (Matrix4 instanceTransform) {
		if (bone == null) {
			valid = false;
			worldTransform.set(instanceTransform != null ? instanceTransform : IDENTITY);
			return;
		}
		Matrix4 offset = localTransform;
		if (scaleMode == SocketScaleMode.COMPENSATE_BIND_SCALE && hasBindPose) offset = buildCompensatedOffset();
		if (instanceTransform != null)
			worldTransform.set(instanceTransform).mul(bone.globalTransform).mul(offset);
		else
			worldTransform.set(bone.globalTransform).mul(offset);
		valid = true;
	}

	/** Builds the per-frame compensated local offset: the authored offset translation is multiplied axis-wise by
	 * {@code bindScale / currentScale} (effective bone scale magnitudes from the global matrices). The result is
	 * cached in {@link #compensatedLocal}; no allocation happens on the update path. */
	private Matrix4 buildCompensatedOffset () {
		bindBoneGlobal.getScale(tmpBindScale);
		bone.globalTransform.getScale(tmpCurrentScale);
		localTransform.getTranslation(tmpTranslation);
		float kx = scaleRatio(tmpBindScale.x, tmpCurrentScale.x);
		float ky = scaleRatio(tmpBindScale.y, tmpCurrentScale.y);
		float kz = scaleRatio(tmpBindScale.z, tmpCurrentScale.z);
		compensatedLocal.set(localTransform);
		compensatedLocal.setTranslation(tmpTranslation.x * kx, tmpTranslation.y * ky, tmpTranslation.z * kz);
		return compensatedLocal;
	}

	private static float scaleRatio (float bindScale, float currentScale) {
		if (Float.isNaN(currentScale) || Float.isInfinite(currentScale) || Math.abs(currentScale) < 1e-6f) return 1f;
		if (Float.isNaN(bindScale) || Float.isInfinite(bindScale)) return 1f;
		return bindScale / currentScale;
	}

	@Override
	public String toString () {
		return "BoneSocket[id=" + id + ", bone=" + boneId + ", valid=" + valid + ", mode=" + scaleMode
			+ ", binds=" + bindCount + ", world=" + worldTransform + "]";
	}
}
