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
import com.badlogic.gdx.utils.ObjectMap;

/** Applies socket world transforms to attached {@link ModelInstance}s (weapons, shields, props). This is the
 * bridge between the socket table and the renderable world transform: after {@link BoneSocketTable#update()} each
 * attached weapon's {@link ModelInstance#transform} is copied from its socket's world transform, so switching
 * weapons only changes which {@link ModelInstance} is attached - the placement math stays identical. */
public final class SocketAttachment {
	private SocketAttachment () {
	}

	/** Copies the socket's world transform into the target model instance's transform.
	 * @return false when the socket or target is null or the socket has no resolved bone (the target transform is
	 *         left untouched) */
	public static boolean attach (BoneSocket socket, ModelInstance target) {
		if (socket == null || target == null || socket.bone == null) return false;
		target.transform.set(socket.worldTransform);
		return true;
	}

	/** Looks up {@code socketId} in the table and attaches it to {@code target}.
	 * @return false when the socket is unknown or unresolved */
	public static boolean attach (BoneSocketTable table, String socketId, ModelInstance target) {
		if (table == null) return false;
		return attach(table.get(socketId), target);
	}

	/** Attaches every entry of {@code attachments} (socket id -> weapon/prop instance) in one pass. The table must
	 * already have been updated for the frame; missing/unresolved sockets are skipped and counted.
	 * @return the number of successfully attached instances */
	public static int attachAll (BoneSocketTable table, ObjectMap<String, ModelInstance> attachments) {
		if (table == null || attachments == null) return 0;
		int attached = 0;
		for (ObjectMap.Entry<String, ModelInstance> entry : attachments.entries()) {
			if (attach(table, entry.key, entry.value)) attached++;
		}
		return attached;
	}
}
