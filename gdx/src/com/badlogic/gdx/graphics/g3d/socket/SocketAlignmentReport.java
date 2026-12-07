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

import com.badlogic.gdx.utils.Array;

/** The result of a {@link SocketAlignmentDetector} pass: the ordered list of {@link SocketIssue}s found in a
 * {@link BoneSocketTable}. The report is a plain data object; detection never throws for a bad binding so that a
 * single missing bone cannot break the per-frame update. */
public class SocketAlignmentReport {
	private final Array<SocketIssue> issues = new Array<SocketIssue>(true, 16);

	/** Adds an issue. Package-private: reports are created by {@link SocketAlignmentDetector}. */
	void add (SocketIssue issue) {
		issues.add(issue);
	}

	/** All issues in detection order (row order, then check order). */
	public Array<SocketIssue> getIssues () {
		return issues;
	}

	public int issueCount () {
		return issues.size;
	}

	public int errorCount () {
		int count = 0;
		for (int i = 0, n = issues.size; i < n; i++)
			if (issues.get(i).severity == SocketIssueSeverity.ERROR) count++;
		return count;
	}

	public int warningCount () {
		int count = 0;
		for (int i = 0, n = issues.size; i < n; i++)
			if (issues.get(i).severity == SocketIssueSeverity.WARNING) count++;
		return count;
	}

	/** @return true when at least one ERROR issue exists, i.e. at least one socket cannot be placed reliably. */
	public boolean hasErrors () {
		for (int i = 0, n = issues.size; i < n; i++)
			if (issues.get(i).severity == SocketIssueSeverity.ERROR) return true;
		return false;
	}

	public boolean hasIssues () {
		return issues.size > 0;
	}

	/** All issues of the given kind, appended to a newly allocated array. */
	public Array<SocketIssue> getIssues (SocketIssueKind kind) {
		Array<SocketIssue> result = new Array<SocketIssue>(true, 8);
		for (int i = 0, n = issues.size; i < n; i++)
			if (issues.get(i).kind == kind) result.add(issues.get(i));
		return result;
	}

	/** Appends all issues of the given kind to {@code out} without allocating a new array. */
	public void getIssues (SocketIssueKind kind, Array<SocketIssue> out) {
		for (int i = 0, n = issues.size; i < n; i++)
			if (issues.get(i).kind == kind) out.add(issues.get(i));
	}

	/** @return a multi-line, human readable summary of every issue. */
	@Override
	public String toString () {
		if (issues.size == 0) return "SocketAlignmentReport: no alignment issues";
		StringBuilder builder = new StringBuilder();
		builder.append("SocketAlignmentReport: ").append(issues.size).append(" issue(s), ")
			.append(errorCount()).append(" error(s), ").append(warningCount()).append(" warning(s)\n");
		for (int i = 0, n = issues.size; i < n; i++)
			builder.append("  ").append(issues.get(i)).append('\n');
		return builder.toString();
	}
}
