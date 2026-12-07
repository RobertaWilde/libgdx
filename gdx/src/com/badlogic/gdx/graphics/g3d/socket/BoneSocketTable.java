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

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.GdxRuntimeException;

import java.util.Iterator;

/** The per-frame socket table: an ordered collection of {@link BoneSocket} rows, each recording the
 * <b>socket - parent bone - local transform - world transform</b> quadruple required for weapon/attachment
 * placement.
 * <p>
 * Typical per-frame usage:
 * <pre>
 * // setup once (e.g. after loading the character and its weapon sockets)
 * BoneSocketTable sockets = new BoneSocketTable(characterInstance);
 * sockets.bind("sword_hand", "RightHand", handOffset);
 *
 * // every frame, after the animation controller / ModelInstance has updated node transforms
 * animationController.update(delta);
 * character.calculateTransforms(); // usually already done by the animation controller
 * sockets.update();
 * SocketAttachment.attach(sockets, "sword_hand", swordInstance);
 * </pre>
 *
 * <h2>Performance</h2>
 * {@link #update()} is a tight, allocation-free loop over the rows: each row performs at most two matrix
 * multiplications (three for scale-compensated rows using a per-row scratch matrix). A table with 1000 sockets
 * updates in well under 0.5 ms on desktop JVMs (see {@code BoneSocketTablePerformanceTest}). Diagnostic passes
 * ({@link SocketAlignmentDetector}) are deliberately separate and may allocate; run them on binding/weapon-switch
 * or when debugging, not in the hot frame loop.
 *
 * <h2>Boundaries</h2>
 * <ul>
 * <li>A socket bound to the root bone works because root world transform equals its local transform.</li>
 * <li>An unknown bone id produces an unresolved row ({@link BoneSocket#bone} == null); {@link #update()} skips the
 * math for it instead of throwing, and {@link SocketAlignmentDetector} reports {@link SocketIssueKind#MISSING_BONE}.</li>
 * <li>Binding the same socket id again rebinds the existing row (no duplicate rows) and increments
 * {@link BoneSocket#getBindCount()}; the detector reports {@link SocketIssueKind#REPEATED_BIND}.</li>
 * </ul> */
public class BoneSocketTable implements Iterable<BoneSocket> {
	private final Array<BoneSocket> sockets = new Array<BoneSocket>(true, 32);
	private ModelInstance instance;
	private SocketScaleMode defaultScaleMode = SocketScaleMode.INHERIT;

	/** Creates an empty table without an owning model instance; bind with explicit {@link Node} references and call
	 * {@link #update(Matrix4)}. */
	public BoneSocketTable () {
	}

	/** Creates a table backed by the given model instance; binding by bone id resolves nodes through
	 * {@link ModelInstance#getNode(String)} and {@link #update()} includes {@link ModelInstance#transform}. */
	public BoneSocketTable (ModelInstance instance) {
		this.instance = instance;
	}

	/** @return the owning model instance, or null when the table is used with explicit nodes. */
	public ModelInstance getInstance () {
		return instance;
	}

	/** Sets the owning model instance. May be changed at runtime (e.g. when re-parenting the character). */
	public BoneSocketTable setInstance (ModelInstance instance) {
		this.instance = instance;
		return this;
	}

	/** @return the scale mode applied to newly bound sockets. */
	public SocketScaleMode getDefaultScaleMode () {
		return defaultScaleMode;
	}

	/** Sets the scale mode applied to sockets bound afterwards (existing rows keep their mode). */
	public BoneSocketTable setDefaultScaleMode (SocketScaleMode scaleMode) {
		this.defaultScaleMode = scaleMode == null ? SocketScaleMode.INHERIT : scaleMode;
		return this;
	}

	/** Binds a socket to a bone id, with identity local offset. The bone is resolved against the owning
	 * {@link ModelInstance}; an unknown id is kept as an unresolved row instead of throwing.
	 * @return the table row (existing row when the id was already bound) */
	public BoneSocket bind (String socketId, String boneId) {
		return bind(socketId, boneId, (Matrix4)null);
	}

	/** Binds a socket to a bone id with the given bone-local offset matrix (copied). */
	public BoneSocket bind (String socketId, String boneId, Matrix4 localTransform) {
		Node bone = instance == null || boneId == null ? null : instance.getNode(boneId);
		return bind(socketId, boneId, bone, localTransform);
	}

	/** Binds a socket directly to a resolved {@link Node} (bone id taken from {@link Node#id}), identity offset. */
	public BoneSocket bind (String socketId, Node bone) {
		return bind(socketId, bone, (Matrix4)null);
	}

	/** Binds a socket directly to a resolved {@link Node} with the given bone-local offset matrix (copied). */
	public BoneSocket bind (String socketId, Node bone, Matrix4 localTransform) {
		return bind(socketId, bone == null ? null : bone.id, bone, localTransform);
	}

	/** Binds (or re-binds) a socket row. If a row with {@code socketId} already exists it is updated in place - the
	 * table never contains duplicate ids through the bind API - and its bind counter is incremented. The bone's
	 * current world transform is captured as the bind pose. */
	public BoneSocket bind (String socketId, String boneId, Node bone, Matrix4 localTransform) {
		if (socketId == null || socketId.length() == 0)
			throw new GdxRuntimeException("BoneSocket id must not be null or empty");
		BoneSocket socket = get(socketId);
		if (socket == null) {
			socket = new BoneSocket(socketId, boneId, bone, localTransform, defaultScaleMode);
			sockets.add(socket);
		} else {
			socket.boneId = boneId;
			socket.bone = bone;
			if (socket.boneId == null && bone != null) socket.boneId = bone.id;
			if (localTransform != null) socket.localTransform.set(localTransform);
			socket.scaleMode = defaultScaleMode;
			socket.bindCount++;
		}
		socket.captureBindPose();
		return socket;
	}

	/** Adds a fully constructed row directly to the table. Unlike {@link #bind(String, String)}, this does not
	 * de-duplicate ids; duplicate rows are reported by {@link SocketAlignmentDetector} as
	 * {@link SocketIssueKind#DUPLICATE_SOCKET_ID}. Intended for loaders/editors that build the table from data. */
	public BoneSocketTable add (BoneSocket socket) {
		if (socket == null) throw new GdxRuntimeException("BoneSocket must not be null");
		sockets.add(socket);
		return this;
	}

	/** Retries resolving every unresolved row's {@link BoneSocket#boneId} against the owning model instance (e.g.
	 * after the model was reloaded). Newly resolved bones get their bind pose captured.
	 * @return the number of rows newly resolved */
	public int resolveBones () {
		if (instance == null) return 0;
		int resolved = 0;
		for (int i = 0, n = sockets.size; i < n; i++) {
			BoneSocket socket = sockets.get(i);
			if (socket.bone == null && socket.boneId != null) {
				Node node = instance.getNode(socket.boneId);
				if (node != null) {
					socket.resolveBone(node);
					resolved++;
				}
			}
		}
		return resolved;
	}

	/** Updates every row's {@link BoneSocket#worldTransform} for the current frame, using the owning instance's
	 * {@link ModelInstance#transform}. Call after the skeleton node transforms have been updated (animation update
	 * and/or {@link ModelInstance#calculateTransforms()}). */
	public void update () {
		update(instance == null ? null : instance.transform);
	}

	/** Updates every row with an explicit instance/world root transform (null = identity). This is the hot path:
	 * no collection allocation and no logging. */
	public void update (Matrix4 instanceTransform) {
		for (int i = 0, n = sockets.size; i < n; i++)
			sockets.get(i).update(instanceTransform);
	}

	/** @return the row with the given socket id (case sensitive), or null if not bound. */
	public BoneSocket get (String socketId) {
		for (int i = 0, n = sockets.size; i < n; i++) {
			BoneSocket socket = sockets.get(i);
			if (socket.id.equals(socketId)) return socket;
		}
		return null;
	}

	/** @return the row at the given index. */
	public BoneSocket get (int index) {
		return sockets.get(index);
	}

	/** @return the number of socket rows. */
	public int size () {
		return sockets.size;
	}

	/** The backing row array; iterate or index it directly on the hot path. */
	public Array<BoneSocket> getSockets () {
		return sockets;
	}

	/** Removes the row with the given id.
	 * @return true when a row was removed */
	public boolean remove (String socketId) {
		BoneSocket socket = get(socketId);
		return socket != null && sockets.removeValue(socket, true);
	}

	/** Removes the given row.
	 * @return true when the row was present */
	public boolean remove (BoneSocket socket) {
		return sockets.removeValue(socket, true);
	}

	/** Removes all rows. */
	public void clear () {
		sockets.clear();
	}

	/** @return an iterator over the rows (also implements {@link Iterable} for for-each loops). */
	@Override
	public Iterator<BoneSocket> iterator () {
		return sockets.iterator();
	}

	/** @return a readable rendering of the table columns (socket, parent bone, valid flag, world position). */
	public String toTableString () {
		StringBuilder builder = new StringBuilder();
		builder.append("socket - parentBone - valid - worldPosition(x, y, z)\n");
		Vector3 position = new Vector3();
		for (int i = 0, n = sockets.size; i < n; i++) {
			BoneSocket socket = sockets.get(i);
			socket.worldTransform.getTranslation(position);
			builder.append(socket.id).append(" - ").append(socket.boneId).append(" - ").append(socket.valid)
				.append(" - (").append(format(position.x)).append(", ").append(format(position.y)).append(", ")
				.append(format(position.z)).append(")\n");
		}
		return builder.toString();
	}

	private static String format (float value) {
		return Float.toString(Math.round(value * 1000f) / 1000f);
	}

	@Override
	public String toString () {
		return "BoneSocketTable[rows=" + sockets.size + ", instance=" + (instance == null ? "none" : "yes") + "]";
	}
}
