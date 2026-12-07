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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ObjectMap;

/** Core behavior of the socket table: the four columns, bone-local offsets, full hierarchy inheritance, per-frame
 * updates, root-bone binding, missing bones, repeated binding, and attachment of weapon instances. */
public class BoneSocketTableTest {
	@Test
	public void bindsSocketToRootBoneAndExposesTableColumns () {
		ModelInstance character = SocketTestSupport.character();
		Node root = character.getNode("root");
		root.translation.set(1f, 2f, 3f);
		character.calculateTransforms();

		BoneSocketTable table = new BoneSocketTable(character);
		Matrix4 offset = new Matrix4().setToTranslation(0f, 0f, 1f);
		BoneSocket socket = table.bind("back_socket", "root", offset);
		table.update();

		assertEquals("back_socket", socket.id);
		assertEquals("root", socket.boneId);
		assertSame(root, socket.bone);
		assertTrue(socket.valid);
		assertEquals(1f, socket.localTransform.getTranslation(new Vector3()).z, SocketTestSupport.EPS);
		SocketTestSupport.assertPosition(socket.worldTransform, 1f, 2f, 4f);
		assertSame(socket, table.get("back_socket"));
		assertEquals(1, table.size());
	}

	@Test
	public void inheritsFullParentChainInsteadOfLocalBoneTransform () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket socket = table.bind("hand_weapon", "right_hand", new Matrix4().setToTranslation(1f, 0f, 0f));
		table.update();

		// right_hand local translation is (0.5, 0.2) and spine adds (0, 1, 0): global hand position is
		// (0.5, 1.2, 0). The offset (1,0,0) is applied in that inherited frame -> (1.5, 1.2, 0).
		SocketTestSupport.assertPosition(socket.worldTransform, 1.5f, 1.2f, 0f);

		// The naive local-only result would be (1.5, 0.2, 0); the y component proves parent inheritance.
		Matrix4 localOnly = new Matrix4().set(character.getNode("right_hand").localTransform)
			.mul(new Matrix4().setToTranslation(1f, 0f, 0f));
		assertEquals(0.2f, localOnly.getTranslation(new Vector3()).y, SocketTestSupport.EPS);
	}

	@Test
	public void worldTransformTracksBoneAnimationEveryFrame () {
		ModelInstance character = SocketTestSupport.character();
		Node hand = character.getNode("right_hand");
		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket socket = table.bind("hand_weapon", "right_hand", new Matrix4());

		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 0.5f, 1.2f, 0f);

		hand.translation.set(0.5f, 1.2f, 0f);
		character.calculateTransforms();
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 0.5f, 2.2f, 0f);

		hand.translation.set(0.5f, 0.2f, 0f);
		character.calculateTransforms();
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 0.5f, 1.2f, 0f);
	}

	@Test
	public void includesModelInstanceTransformAsWorldRoot () {
		ModelInstance character = SocketTestSupport.character();
		character.transform.setToTranslation(100f, 0f, 0f);
		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket socket = table.bind("root_socket", "root", new Matrix4().setToTranslation(0f, 0f, 1f));
		table.update();
		SocketTestSupport.assertPosition(socket.worldTransform, 100f, 0f, 1f);
	}

	@Test
	public void missingBoneStaysUnresolvedAndUpdateDoesNotThrow () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket socket = table.bind("ghost_socket", "bone_that_does_not_exist", new Matrix4());

		assertNull(socket.bone);
		assertFalse(socket.valid);
		assertEquals("bone_that_does_not_exist", socket.boneId);

		table.update();
		table.update(new Matrix4().setToTranslation(1f, 2f, 3f));

		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.MISSING_BONE, 1);
		assertTrue(report.hasErrors());

		assertEquals(0, table.resolveBones());
		assertNull(table.get("ghost_socket").bone);
		assertEquals(1, table.size());
	}

	@Test
	public void duplicateBindOfSameIdRebindsRowAndCounts () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		BoneSocket first = table.bind("weapon", "root", new Matrix4().setToTranslation(1f, 0f, 0f));
		assertEquals(1, table.size());
		assertEquals(1, first.bindCount);

		BoneSocket second = table.bind("weapon", "right_hand", new Matrix4().setToTranslation(0f, 1f, 0f));
		assertEquals("re-binding the same socket id must replace the row, not add a duplicate", 1, table.size());
		assertSame(first, second);
		assertEquals("right_hand", second.boneId);
		assertEquals(2, second.bindCount);

		table.update();
		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.REPEATED_BIND, 1);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.DUPLICATE_SOCKET_ID, 0);
	}

	@Test
	public void rawRowsWithDuplicateIdsAreDetected () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.add(new BoneSocket("dup", "root", character.getNode("root"), null, null));
		table.add(new BoneSocket("dup", "spine", character.getNode("spine"), null, null));
		table.update();

		SocketAlignmentReport report = SocketAlignmentDetector.diagnose(table);
		SocketTestSupport.assertIssueCount(report, SocketIssueKind.DUPLICATE_SOCKET_ID, 1);
	}

	@Test
	public void unbindAndClearManageRows () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("a", "root");
		table.bind("b", "spine");
		assertEquals(2, table.size());
		assertTrue(table.remove("a"));
		assertEquals(1, table.size());
		assertFalse(table.remove("a"));
		assertNotNull(table.get("b"));
		table.clear();
		assertEquals(0, table.size());
	}

	@Test
	public void forEachIteratesRowsAndTableStringListsColumns () {
		BoneSocketTable table = new BoneSocketTable(SocketTestSupport.character());
		table.bind("a", "root");
		table.bind("b", "root");
		int count = 0;
		for (BoneSocket socket : table)
			count++;
		assertEquals(2, count);
		assertTrue(table.toTableString().contains("a - root"));
	}

	@Test
	public void attachmentCopiesSocketWorldOntoWeaponInstance () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("sword", "right_hand", new Matrix4().setToTranslation(0.1f, 0.2f, 0.3f));
		table.update();

		ModelInstance sword = new ModelInstance(new Model());
		sword.transform.setToTranslation(999f, 999f, 999f);
		assertTrue(SocketAttachment.attach(table, "sword", sword));
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(sword.transform, table.get("sword").worldTransform,
			1e-6f));

		ModelInstance missing = new ModelInstance(new Model());
		assertFalse(SocketAttachment.attach(table, "not_bound", missing));
		SocketTestSupport.assertPosition(missing.transform, 0f, 0f, 0f);

		table.bind("broken", "does_not_exist");
		ModelInstance brokenWeapon = new ModelInstance(new Model());
		assertFalse(SocketAttachment.attach(table.get("broken"), brokenWeapon));
		SocketTestSupport.assertPosition(brokenWeapon.transform, 0f, 0f, 0f);
	}

	@Test
	public void attachAllBindsEveryKnownWeaponAndSkipsUnknown () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		table.bind("sword", "right_hand", new Matrix4());
		table.bind("shield", "root", new Matrix4().setToTranslation(0f, 0f, -0.5f));
		table.update();

		ObjectMap<String, ModelInstance> attachments = new ObjectMap<String, ModelInstance>();
		attachments.put("sword", new ModelInstance(new Model()));
		attachments.put("shield", new ModelInstance(new Model()));
		attachments.put("unbound", new ModelInstance(new Model()));

		assertEquals(2, SocketAttachment.attachAll(table, attachments));
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(attachments.get("sword").transform,
			table.get("sword").worldTransform, 1e-6f));
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(attachments.get("shield").transform,
			table.get("shield").worldTransform, 1e-6f));
	}

	@Test
	public void switchingWeaponsReusesHandSocketAndNeverFallsBackToBackOrOrigin () {
		ModelInstance character = SocketTestSupport.character();
		BoneSocketTable table = new BoneSocketTable(character);
		// The mount is authored once in the right-hand bone's local frame; every switched weapon uses it.
		table.bind("weapon_mount", "right_hand", new Matrix4());
		table.update();

		Matrix4 handPose = table.get("weapon_mount").worldTransform.cpy();
		SocketTestSupport.assertPosition(handPose, 0.5f, 1.2f, 0f);

		ModelInstance sword = new ModelInstance(new Model());
		ModelInstance spear = new ModelInstance(new Model());

		assertTrue(SocketAttachment.attach(table, "weapon_mount", sword));
		SocketTestSupport.assertPosition(sword.transform, 0.5f, 1.2f, 0f);

		// Switching weapons: the new instance is driven by the same updated socket pose.
		assertTrue(SocketAttachment.attach(table, "weapon_mount", spear));
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(spear.transform, handPose, 1e-6f));
		assertTrue(SocketAlignmentDetector.matricesApproximatelyEqual(sword.transform, handPose, 1e-6f));

		// The reported failure modes would place the weapon at the root/origin (y ~ 0) or on the back; the hand
		// socket is at y = 1.2 from the root->spine->hand chain.
		Vector3 spearPosition = spear.transform.getTranslation(new Vector3());
		assertTrue("weapon must follow the hand, not the origin", Math.abs(spearPosition.y) > 0.5f);
	}
}
