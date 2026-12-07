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

/** Severity of a {@link SocketIssue} found by {@link SocketAlignmentDetector}. */
public enum SocketIssueSeverity {
	/** The socket cannot be placed correctly (missing bone, non-finite transform, ...); attachments must not be used. */
	ERROR,

	/** The socket is usable but its setup is fragile or likely to cause visible misalignment (repeated binding,
	 * stale bone transforms, non-uniform scale, ...). */
	WARNING,

	/** Informational note, e.g. scale drift being compensated. */
	INFO
}
