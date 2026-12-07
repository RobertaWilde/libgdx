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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ObjectMap;

/** Tests for the misalignment detector: clean table, stale transforms, expected-pose drift (position and
 * rotation), table recomputation verification, and report rendering. */
public class SocketAlignmentDetectorTest {
	@Test
	public void cleanUpdatedTableProducesNoIssues () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("sword", "right_hand", new Matrix4().setToTranslation(0.1f, 0f, 0f));
		table.bind("back", "root", new Matrix4().setToTranslation(0f, 0.5f, -0.2f));
		table.update();

		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		assertFalse("expected clean table but got:\n" + report, report.hasIssues());
		assertTrue(report.toString().contains("no alignment issues"));
		assertFalse(SocketAlignmentDetector.verifyTableTransforms(table).hasErrors());
	}

	@Test
	public void detectsStaleBoneTransformWhenNodeChangedWithoutRecalculation () {
		ModelInstance character = SocketTestSupport.character();
		Node hand = character.getNode("right_hand");
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("sword", "right_hand", new Matrix4());
		table.update();

		// Mutate the local translation but skip ModelInstance.calculateTransforms(), exactly the frame-order bug
		// that leaves the socket following an old bone pose.
		hand.translation.x += 2f;

		SocketAlignmentReport stale = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(stale, SocketIssueKind.STALE_BONE_TRANSFORM, 1);
		assertTrue(stale.getIssues(SocketIssueKind.STALE_BONE_TRANSFORM).get(0).message.contains("stale"));

		character.calculateTransforms();
		table.update();
		SocketAlignmentReport fresh = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(fresh, SocketIssueKind.STALE_BONE_TRANSFORM, 0);
	}

	@Test
	public void checkExpectedAcceptsMatchingPoseAndReportsPositionAndRotationDrift () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("sword", "right_hand", new Matrix4().setToTranslation(0.1f, 0.2f, 0.3f));
		table.update();

		Matrix4 actual = table.get("sword").worldTransform.cpy();
		ObjectMap<String, Matrix4> expected = new ObjectMap<String, Matrix4>();
		expected.put("sword", actual);

		SocketAlignmentReport exact = SocketAlignmentDetector.checkExpected(table, expected);
		SocketTestSupport.assertIssueCount(exact, SocketIssueKind.ALIGNMENT_MISMATCH, 0);

		Matrix4 shifted = new Matrix4().set(actual).translate(0.01f, 0f, 0f);
		expected.put("sword", shifted);
		SocketAlignmentReport shiftedReport = SocketAlignmentDetector.checkExpected(table, expected, 1e-3f, 0.5f);
		SocketTestSupport.assertIssueCount(shiftedReport, SocketIssueKind.ALIGNMENT_MISMATCH, 1);
		assertTrue(shiftedReport.getIssues().get(0).message.contains("position="));

		Matrix4 rotated = new Matrix4().set(actual).rotate(new Vector3(0f, 1f, 0f), 5f);
		expected.put("sword", rotated);
		SocketAlignmentReport rotatedReport = SocketAlignmentDetector.checkExpected(table, expected, 1e-3f, 0.5f);
		SocketTestSupport.assertIssueCount(rotatedReport, SocketIssueKind.ALIGNMENT_MISMATCH, 1);
		assertTrue(rotatedReport.getIssues().get(0).message.contains("rotation="));

		// A sub-tolerance rotation (0.1 degree) passes.
		Matrix4 barelyRotated = new Matrix4().set(actual).rotate(new Vector3(0f, 1f, 0f), 0.1f);
		expected.put("sword", barelyRotated);
		SocketAlignmentReport tight = SocketAlignmentDetector.checkExpected(table, expected, 1e-3f, 0.5f);
		SocketTestSupport.assertIssueCount(tight, SocketIssueKind.ALIGNMENT_MISMATCH, 0);

		expected.put("unbound_socket", new Matrix4());
		SocketAlignmentReport missing = SocketAlignmentDetector.checkExpected(table, expected);
		SocketTestSupport.assertIssueCount(missing, SocketIssueKind.ALIGNMENT_MISMATCH, 1);
	}

	@Test
	public void verifyTableTransformsFindsCorruptedWorldAndRecoversAfterUpdate () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("a", "root", new Matrix4().setToTranslation(1f, 0f, 0f));
		table.bind("b", "right_hand", new Matrix4());
		table.update();

		assertFalse(SocketAlignmentDetector.verifyTableTransforms(table).hasErrors());

		table.get("a").worldTransform.translate(5f, 0f, 0f);
		SocketAlignmentReport corrupted = SocketAlignmentDetector.verifyTableTransforms(table);
		SocketTestSupport.assertIssueCount(corrupted, SocketIssueKind.TABLE_TRANSFORM_MISMATCH, 1);

		table.update();
		SocketAlignmentReport restored = SocketAlignmentDetector.verifyTableTransforms(table);
		SocketTestSupport.assertIssueCount(restored, SocketIssueKind.TABLE_TRANSFORM_MISMATCH, 0);
	}

	@Test
	public void diagnoseReportsMissingBoneAlongsideOtherRows () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("good", "root", new Matrix4());
		table.bind("bad", "missing_bone", new Matrix4());
		table.update();

		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.MISSING_BONE, 1);
		assertTrue(report.hasErrors());
		assertTrue(report.toString().contains("MISSING_BONE"));
	}

	@Test
	public void matrixFiniteAndApproxComparisonsWork () {
		assertTrue(SocketAlignmentDetector.isFinite(new Matrix4()));
		Matrix4 nan = new Matrix4();
		nan.val[0] = Float.NaN;
		assertFalse(SocketAlignmentDetector.isFinite(nan));
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(new Matrix4(), new Matrix4(), 0f));
		Matrix4 moved = new Matrix4().setToTranslation(0.0001f, 0f, 0f);
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(new Matrix4(), moved, 1e-3f));
		assertFalse(SocketAlignmentDetector.matricesApproximatelyEqual(new Matrix4(), moved, 1e-6f));
	}
}
