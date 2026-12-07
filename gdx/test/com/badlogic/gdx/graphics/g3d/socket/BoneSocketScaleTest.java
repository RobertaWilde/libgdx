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

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

/** Boundary coverage for scaled bones and bind-pose handling: plain inheritance, bind-scale compensation
 * (uniform and non-uniform), inverse-bind conversion of an authored world placement, and zero-scale safety. */
public class BoneSocketScaleTest {
	@Test
	public void uniformBoneScalePropagatesInInheritMode () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		root.scale.set(2f, 2f, 2f);
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket socket = table.bind("socket", "root", new Matrix4().setToTranslation(1f, 0f, 0f));
		table.update();

		// INHERIT: the bone scale multiplies the bone-local offset, so offset x=1 lands at world x=2.
		SocketTestSupport.assertPosition(socket.worldTransform, 2f, 0f, 0f);
	}

	@Test
	public void compensateModeKeepsBindOffsetWhenBoneScalesUniformly () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		table.setDefaultScaleMode(SocketScaleMode.COMPENSATE_BIND_SCALE);
		BoneSocket socket = table.bind("socket", "root", new Matrix4().setToTranslation(1f, 0f, 0f));
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 1f, 0f, 0f);
		assertTrue(socket.hasBindPose());

		// Bone doubles in scale after binding; compensation rescales the offset translation by bind/current = 1/2.
		root.scale.set(2f, 2f, 2f);
		character.calculateTransforms();
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 1f, 0f, 0f, 1e-4f);
	}

	@Test
	public void compensateModeHandlesNonUniformScaleAxisWise () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		root.scale.set(2f, 1f, 1f);
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		table.setDefaultScaleMode(SocketScaleMode.COMPENSATE_BIND_SCALE);
		BoneSocket socket = table.bind("socket", "root", new Matrix4().setToTranslation(1f, 1f, 0f));
		table.update();
		// At bind: scale (2,1,1) * offset (1,1,0) = (2,1,0).
		SocketTestSupport.assertPosition(socket.worldTransform, 2f, 1f, 0f);

		// Runtime scale (4,2,2); ratios (0.5,0.5,0.5) shrink the stored translation to (0.5,0.5,0), reproducing
		// the bind displacement (4*0.5, 2*0.5, 2*0) = (2,1,0).
		root.scale.set(4f, 2f, 2f);
		character.calculateTransforms();
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 2f, 1f, 0f, 1e-4f);
	}

	@Test
	public void offsetFromBindWorldConvertsThroughInverseBindScale () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		root.scale.set(2f, 2f, 2f);
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket socket = table.bind("socket", "root", null);

		// The weapon/socket was authored at bind world position (4,0,0); with bone scale 2 that is a bone-local
		// offset of (2,0,0). The inverse bind matrix must remove the bind scale.
		Matrix4 bindWorldPlacement = new Matrix4().setToTranslation(4f, 0f, 0f);
		socket.setOffsetFromBindWorld(bindWorldPlacement);
		Vector3 localTranslation = socket.localTransform.getTranslation(new Vector3());
		SocketTestSupport.assertVector(new Vector3(2f, 0f, 0f), localTranslation, 1e-5f);

		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 4f, 0f, 0f);

		// With plain inheritance the converted local offset follows a later scale change (scale 3 -> x=6).
		root.scale.set(3f, 3f, 3f);
		character.calculateTransforms();
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 6f, 0f, 0f);
	}

	@Test
	public void zeroBoneScaleIsReportedAndUpdateStaysFiniteInCompensateMode () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		root.scale.set(0f, 1f, 1f);
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		table.setDefaultScaleMode(SocketScaleMode.COMPENSATE_BIND_SCALE);
		BoneSocket socket = table.bind("socket", "root", new Matrix4().setToTranslation(1f, 0f, 0f));
		table.update();

		// Compensation must not divide by zero or produce NaN; the zero bone scale collapses the position to x=0.
		SocketTestSupport.assertPosition(socket.worldTransform, 0f, 0f, 0f);
		org.junit.Assert.assertTrue(SocketAlignmentDetector.isFinite(socket.worldTransform));

		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.INVALID_BONE_SCALE, 1);
	}

	@Test
	public void nonUniformBoneScaleRaisesWarning () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		root.scale.set(1f, 2f, 3f);
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("socket", "root", new Matrix4());
		table.update();

		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.NON_UNIFORM_BONE_SCALE, 1);
	}
}
