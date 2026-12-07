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
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;

/** Detects socket misalignment and binding problems in a {@link BoneSocketTable}.
 * <p>
 * The detector is intentionally separate from the per-frame {@link BoneSocketTable#update()} hot path: run it when
 * sockets are bound, when a weapon/attachment is switched, or from a debug/editor overlay. It never throws on bad
 * data; every problem is collected into a {@link SocketAlignmentReport} with a kind and severity.
 * <p>
 * Covered checks:
 * <ul>
 * <li>bone missing ({@link SocketIssueKind#MISSING_BONE});</li>
 * <li>duplicate socket ids and repeated binding ({@link SocketIssueKind#DUPLICATE_SOCKET_ID},
 * {@link SocketIssueKind#REPEATED_BIND});</li>
 * <li>NaN/infinite transforms ({@link SocketIssueKind#NON_FINITE_TRANSFORM});</li>
 * <li>zero or non-uniform bone scale ({@link SocketIssueKind#INVALID_BONE_SCALE},
 * {@link SocketIssueKind#NON_UNIFORM_BONE_SCALE});</li>
 * <li>stale bone world transforms compared against an independent chain recomputation
 * ({@link SocketIssueKind#STALE_BONE_TRANSFORM});</li>
 * <li>deviation from an authoritative expected pose ({@link SocketIssueKind#ALIGNMENT_MISMATCH});</li>
 * <li>table world transforms disagreeing with an independent recomputation
 * ({@link SocketIssueKind#TABLE_TRANSFORM_MISMATCH}).</li>
 * </ul> */
public final class SocketAlignmentDetector {
	/** Scale component below this magnitude is treated as a zero/invalid scale. */
	public static final float ZERO_SCALE_EPSILON = 1e-6f;
	/** Relative difference between the largest and smallest bone scale component above which scale is flagged non-uniform. */
	public static final float NON_UNIFORM_SCALE_RATIO = 0.01f;
	/** Translation distance (world units) used by the stale-transform and matrix comparisons. */
	public static final float TRANSFORM_EPSILON = 1e-3f;
	/** Default position tolerance for {@link #checkExpected}. */
	public static final float DEFAULT_POSITION_EPSILON = 1e-3f;
	/** Default rotation tolerance in degrees for {@link #checkExpected}. */
	public static final float DEFAULT_ROTATION_EPSILON_DEGREES = 0.5f;

	private SocketAlignmentDetector () {
	}

	/** Runs all structural and numeric checks over every row of the table. */
	public static SocketAlignmentReport diagnose (BoneSocketTable table) {
		SocketAlignmentReport report = new SocketAlignmentReport();
		Array<BoneSocket> rows = table.getSockets();
		ObjectMap<String, BoneSocket> firstById = new ObjectMap<String, BoneSocket>();
		Vector3 scale = new Vector3();
		Matrix4 recomputedBoneWorld = new Matrix4();
		Matrix4 expectedLocal = new Matrix4();
		Array<Node> chainScratch = new Array<Node>(true, 8);

		for (int i = 0, n = rows.size; i < n; i++) {
			BoneSocket socket = rows.get(i);
			String id = socket.id;

			BoneSocket first = firstById.get(id);
			if (first != null) {
				report.add(new SocketIssue(SocketIssueKind.DUPLICATE_SOCKET_ID, SocketIssueSeverity.ERROR, id,
					"socket id is registered by more than one row (first row bound to bone '" + first.boneId
						+ "'); duplicate rows can apply the same attachment twice or hide rebinding"));
			} else {
				firstById.put(id, socket);
			}

			if (socket.bindCount > 1) {
				report.add(new SocketIssue(SocketIssueKind.REPEATED_BIND, SocketIssueSeverity.WARNING, id,
					"socket was bound " + socket.bindCount + " times (last parent bone '" + socket.boneId
						+ "'); repeated binding is handled in place, but verify the latest offset is intended"));
			}

			if (socket.bone == null) {
				report.add(new SocketIssue(SocketIssueKind.MISSING_BONE, SocketIssueSeverity.ERROR, id,
					"parent bone '" + socket.boneId + "' does not exist in the model instance; the socket has no "
						+ "world transform and attachments fall back to the root"));
				continue;
			}

			if (!isFinite(socket.localTransform) || !isFinite(socket.worldTransform)
				|| !isFinite(socket.bone.globalTransform) || !isFinite(socket.bindBoneGlobal)) {
				report.add(new SocketIssue(SocketIssueKind.NON_FINITE_TRANSFORM, SocketIssueSeverity.ERROR, id,
					"local/bind/world matrix contains NaN or infinite values; check animation keyframes and scale"));
			}

			socket.bone.globalTransform.getScale(scale);
			if (scale.x <= ZERO_SCALE_EPSILON || scale.y <= ZERO_SCALE_EPSILON || scale.z <= ZERO_SCALE_EPSILON) {
				report.add(new SocketIssue(SocketIssueKind.INVALID_BONE_SCALE, SocketIssueSeverity.ERROR, id,
					"parent bone '" + socket.boneId + "' has a near-zero scale component (" + scale.x + ", " + scale.y
						+ ", " + scale.z + "); scale compensation and matrix decomposition are undefined"));
			} else {
				float max = Math.max(scale.x, Math.max(scale.y, scale.z));
				float min = Math.min(scale.x, Math.min(scale.y, scale.z));
				if (min > 0f && (max / min - 1f) > NON_UNIFORM_SCALE_RATIO) {
					report.add(new SocketIssue(SocketIssueKind.NON_UNIFORM_BONE_SCALE, SocketIssueSeverity.WARNING, id,
						"parent bone '" + socket.boneId + "' has non-uniform scale (" + scale.x + ", " + scale.y
							+ ", " + scale.z + "); the offset may shear, consider COMPENSATE_BIND_SCALE or a uniform rig"));
				}
			}

			Node staleLocalNode = findStaleLocalNode(socket.bone, expectedLocal, chainScratch);
			if (staleLocalNode != null) {
				report.add(new SocketIssue(SocketIssueKind.STALE_BONE_TRANSFORM, SocketIssueSeverity.WARNING, id,
					"stale local transform on node '" + staleLocalNode.id + "': translation/rotation/scale changed "
						+ "but Node.calculateLocalTransform()/ModelInstance.calculateTransforms() was not called; the "
						+ "socket would follow an old pose"));
			}

			recomputeBoneWorld(socket.bone, recomputedBoneWorld);
			if (!matricesApproximatelyEqual(recomputedBoneWorld, socket.bone.globalTransform, TRANSFORM_EPSILON)) {
				report.add(new SocketIssue(SocketIssueKind.STALE_BONE_TRANSFORM, SocketIssueSeverity.WARNING, id,
					"stale world transform on bone '" + socket.boneId
						+ "': the cached global transform disagrees with the parent-chain recomputation; node local "
						+ "transforms changed but ModelInstance.calculateTransforms() was not called before socket update"));
			}
		}
		return report;
	}

	/** Walks the bone's parent chain and returns the first non-animated node whose cached
	 * {@link Node#localTransform} does not match the matrix rebuilt from its translation/rotation/scale. Animated
	 * nodes own their local transform (written by the animation controller) and are skipped. */
	private static Node findStaleLocalNode (Node bone, Matrix4 expectedLocal, Array<Node> chainScratch) {
		chainScratch.clear();
		for (Node current = bone; current != null; current = current.getParent())
			chainScratch.add(current);
		for (int i = chainScratch.size - 1; i >= 0; i--) {
			Node node = chainScratch.get(i);
			if (node.isAnimated) continue;
			expectedLocal.set(node.translation, node.rotation, node.scale);
			if (!matricesApproximatelyEqual(expectedLocal, node.localTransform, TRANSFORM_EPSILON)) return node;
		}
		return null;
	}

	/** Compares every socket's computed world transform against an authoritative expected world matrix (for example
	 * the editor-authored placement of a switched weapon). Entries present in {@code expectedWorld} but missing from
	 * the table are reported as {@link SocketIssueKind#ALIGNMENT_MISMATCH} errors. */
	public static SocketAlignmentReport checkExpected (BoneSocketTable table,
		ObjectMap<String, Matrix4> expectedWorld) {
		return checkExpected(table, expectedWorld, DEFAULT_POSITION_EPSILON, DEFAULT_ROTATION_EPSILON_DEGREES);
	}

	/** Same as {@link #checkExpected(BoneSocketTable, ObjectMap)} with explicit tolerances. */
	public static SocketAlignmentReport checkExpected (BoneSocketTable table,
		ObjectMap<String, Matrix4> expectedWorld, float positionEpsilon, float rotationEpsilonDegrees) {
		SocketAlignmentReport report = new SocketAlignmentReport();
		Vector3 actualPosition = new Vector3();
		Vector3 expectedPosition = new Vector3();
		Quaternion actualRotation = new Quaternion();
		Quaternion expectedRotation = new Quaternion();

		for (ObjectMap.Entry<String, Matrix4> entry : expectedWorld.entries()) {
			String id = entry.key;
			Matrix4 expected = entry.value;
			BoneSocket socket = table.get(id);
			if (socket == null) {
				report.add(new SocketIssue(SocketIssueKind.ALIGNMENT_MISMATCH, SocketIssueSeverity.ERROR, id,
					"expected pose exists but the socket is not bound in the table"));
				continue;
			}
			if (socket.bone == null) {
				report.add(new SocketIssue(SocketIssueKind.MISSING_BONE, SocketIssueSeverity.ERROR, id,
					"cannot compare expected pose: parent bone '" + socket.boneId + "' is missing"));
				continue;
			}
			socket.worldTransform.getTranslation(actualPosition);
			expected.getTranslation(expectedPosition);
			float positionError = actualPosition.dst(expectedPosition);
			socket.worldTransform.getRotation(actualRotation);
			expected.getRotation(expectedRotation);
			float dot = Math.min(1f, Math.abs(actualRotation.dot(expectedRotation)));
			float rotationErrorDegrees = (float)Math.toDegrees(2.0 * Math.acos(dot));
			if (positionError > positionEpsilon || rotationErrorDegrees > rotationEpsilonDegrees) {
				report.add(new SocketIssue(SocketIssueKind.ALIGNMENT_MISMATCH, SocketIssueSeverity.ERROR, id,
					"socket world pose deviates from expected by position=" + positionError + " units (tol "
						+ positionEpsilon + ") and rotation=" + rotationErrorDegrees + " deg (tol "
						+ rotationEpsilonDegrees + ")"));
			}
		}
		return report;
	}

	/** Independently recomputes every valid row's world transform from the node chain (not from the cached
	 * {@link Node#globalTransform}) and compares it with {@link BoneSocket#worldTransform}. Mismatches are collected
	 * as {@link SocketIssueKind#TABLE_TRANSFORM_MISMATCH}. Call after {@link BoneSocketTable#update()}. */
	public static SocketAlignmentReport verifyTableTransforms (BoneSocketTable table) {
		return verifyTableTransforms(table, TRANSFORM_EPSILON);
	}

	/** Same as {@link #verifyTableTransforms(BoneSocketTable)} with an explicit matrix element tolerance. */
	public static SocketAlignmentReport verifyTableTransforms (BoneSocketTable table, float epsilon) {
		SocketAlignmentReport report = new SocketAlignmentReport();
		ModelInstance instance = table.getInstance();
		Matrix4 boneWorld = new Matrix4();
		Matrix4 expected = new Matrix4();
		Array<BoneSocket> rows = table.getSockets();
		for (int i = 0, n = rows.size; i < n; i++) {
			BoneSocket socket = rows.get(i);
			if (socket.bone == null) continue;
			recomputeBoneWorld(socket.bone, boneWorld);
			if (instance != null) expected.set(instance.transform).mul(boneWorld).mul(socket.localTransform);
			else expected.set(boneWorld).mul(socket.localTransform);
			if (!matricesApproximatelyEqual(expected, socket.worldTransform, epsilon)) {
				report.add(new SocketIssue(SocketIssueKind.TABLE_TRANSFORM_MISMATCH, SocketIssueSeverity.ERROR,
					socket.id, "cached world transform does not match the chain/local recomputation"));
			}
		}
		return report;
	}

	/** Recomputes a bone's model-space world transform by walking the parent chain and multiplying each node's
	 * local transform root-first, honoring {@link Node#inheritTransform} (a node with inheritance disabled restarts
	 * the chain at its own local transform). */
	public static Matrix4 recomputeBoneWorld (Node bone, Matrix4 out) {
		Array<Node> chain = new Array<Node>(true, 8);
		for (Node current = bone; current != null; current = current.getParent())
			chain.add(current);
		out.idt();
		for (int i = chain.size - 1; i >= 0; i--) {
			Node node = chain.get(i);
			if (!node.inheritTransform) out.idt();
			out.mul(node.localTransform);
		}
		return out;
	}

	/** @return true when every element of the matrix is finite (no NaN/infinity). */
	public static boolean isFinite (Matrix4 matrix) {
		float[] values = matrix.val;
		for (int i = 0; i < values.length; i++) {
			float value = values[i];
			if (Float.isNaN(value) || Float.isInfinite(value)) return false;
		}
		return true;
	}

	/** @return true when the two matrices are equal element-wise within {@code epsilon} (absolute). */
	public static boolean matricesApproximatelyEqual (Matrix4 a, Matrix4 b, float epsilon) {
		float[] av = a.val;
		float[] bv = b.val;
		for (int i = 0; i < av.length; i++)
			if (Math.abs(av[i] - bv[i]) > epsilon) return false;
		return true;
	}
}
