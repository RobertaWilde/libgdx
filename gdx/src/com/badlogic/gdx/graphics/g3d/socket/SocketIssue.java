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

/** A single misalignment or binding diagnostic produced by {@link SocketAlignmentDetector}. Instances are immutable
 * value objects collected into a {@link SocketAlignmentReport}. */
public class SocketIssue {
	public final SocketIssueKind kind;
	public final SocketIssueSeverity severity;
	/** Id of the affected socket, or null when the issue is table-wide. */
	public final String socketId;
	public final String message;

	public SocketIssue (SocketIssueKind kind, SocketIssueSeverity severity, String socketId, String message) {
		this.kind = kind;
		this.severity = severity;
		this.socketId = socketId;
		this.message = message;
	}

	/** @return a one-line, human readable description suitable for logs and editor panels. */
	@Override
	public String toString () {
		String target = socketId == null ? "<table>" : "'" + socketId + "'";
		return "[" + severity + "][" + kind + "] socket " + target + ": " + message;
	}
}
