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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

/** Shared fixtures and numeric assertions for the socket package tests. */
final class SocketTestSupport {
	static final float EPS = 1e-5f;

	private SocketTestSupport () {
	}

	/** Builds a small character skeleton: root -> spine (0,1,0) -> right_hand (0.5,0.2,0 relative). All nodes start
	 * at unit scale and identity rotation; transforms are already calculated by the ModelInstance constructor. */
	static ModelInstance character () {
		Model model = new Model();

		Node root = new Node();
		root.id = "root";

		Node spine = new Node();
		spine.id = "spine";
		spine.translation.set(0f, 1f, 0f);

		Node hand = new Node();
		hand.id = "right_hand";
		hand.translation.set(0.5f, 0.2f, 0f);

		spine.addChild(hand);
		root.addChild(spine);
		model.nodes.add(root);

		return new ModelInstance(model);
	}

	/** A skeleton with {@code boneCount} named bones {@code bone_0 .. bone_N-1} directly under the root, each with a
	 * deterministic translation/rotation/scale so the 1000-socket benchmark exercises real matrix chains. */
	static ModelInstance wideCharacter (int boneCount) {
		Model model = new Model();
		Node root = new Node();
		root.id = "root";
		for (int i = 0; i < boneCount; i++) {
			Node bone = new Node();
			bone.id = "bone_" + i;
			bone.translation.set((i % 7) * 0.25f, (i % 5) * 0.1f, (i % 3) * 0.2f);
			bone.rotation.setFromAxisRad(0f, 1f, 0f, (i % 13) * 0.17f);
			float s = 1f + (i % 4) * 0.05f;
			bone.scale.set(s, s, s);
			root.addChild(bone);
		}
		model.nodes.add(root);
		ModelInstance instance = new ModelInstance(model);
		instance.calculateTransforms();
		return instance;
	}

	static void assertPosition (Matrix4 matrix, float x, float y, float z) {
		assertPosition(matrix, x, y, z, EPS);
	}

	static void assertPosition (Matrix4 matrix, float x, float y, float z, float epsilon) {
		Vector3 position = matrix.getTranslation(new Vector3());
		if (Math.abs(position.x - x) > epsilon || Math.abs(position.y - y) > epsilon
			|| Math.abs(position.z - z) > epsilon) {
			fail("expected position (" + x + ", " + y + ", " + z + ") +/- " + epsilon + " but was (" + position.x
				+ ", " + position.y + ", " + position.z + ")");
		}
	}

	static void assertVector (Vector3 expected, Vector3 actual, float epsilon) {
		if (!expected.epsilonEquals(actual, epsilon))
			fail("expected vector " + expected + " but was " + actual + " (epsilon " + epsilon + ")");
	}

	static void assertIssueCount (SocketAlignmentReport report, SocketIssueKind kind, int expected) {
		int actual = report.getIssues(kind).size;
		assertEquals("issue count for " + kind + " in report:\n" + report, expected, actual);
	}
}
