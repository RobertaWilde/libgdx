
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonValue.ValueType;
import com.badlogic.gdx.utils.JsonWriter.OutputType;
import com.badlogic.gdx.utils.Null;
import com.badlogic.gdx.utils.ObjectMap;

/** Deterministic JSON encoding and field-level validation for dungeon checkpoints. */
final class DungeonCheckpointCodec {
	static final int FORMAT_VERSION = 1;

	private final JsonReader reader = new JsonReader();

	String encode (DungeonProgress progress) {
		JsonValue root = new JsonValue(ValueType.object);
		root.addChild("formatVersion", new JsonValue(FORMAT_VERSION));
		root.addChild("checksum", new JsonValue(checksum(progress)));
		root.addChild("playerId", new JsonValue(progress.getPlayerId()));
		root.addChild("dungeonId", new JsonValue(progress.getDungeonId()));
		root.addChild("runId", new JsonValue(progress.getRunId()));
		root.addChild("revision", new JsonValue(progress.getRevision()));
		root.addChild("currentStepIndex", new JsonValue(progress.getCurrentStepIndex()));
		root.addChild("updatedAtMillis", new JsonValue(progress.getUpdatedAtMillis()));

		JsonValue steps = new JsonValue(ValueType.array);
		for (DungeonStepProgress step : progress.getCompletedSteps()) {
			JsonValue stepValue = new JsonValue(ValueType.object);
			stepValue.addChild("stepId", new JsonValue(step.getStepId()));
			stepValue.addChild("completedAtMillis", new JsonValue(step.getCompletedAtMillis()));
			stepValue.addChild("state", encodeMap(step.getState()));
			steps.addChild(stepValue);
		}
		root.addChild("steps", steps);
		root.addChild("context", encodeMap(progress.getContext()));
		return root.toJson(OutputType.json);
	}

	DungeonProgress decode (String text) throws CheckpointParseException {
		JsonValue root;
		try {
			root = reader.parse(text);
		} catch (RuntimeException ex) {
			throw new CheckpointParseException("$", "valid JSON", ex.getMessage(), -1, -1, null, ex);
		}
		if (root == null || !root.isObject()) throw new CheckpointParseException("$", "object", typeName(root), -1, -1, null, null);

		int formatVersion = requiredInt(root, "formatVersion", "$", -1, null);
		if (formatVersion != FORMAT_VERSION) {
			throw new CheckpointParseException("$.formatVersion", Integer.toString(FORMAT_VERSION), Integer.toString(formatVersion),
				-1, -1, null, null);
		}
		String checksum = requiredString(root, "checksum", "$", -1, null);
		String playerId = requiredString(root, "playerId", "$", -1, null);
		String dungeonId = requiredString(root, "dungeonId", "$", -1, null);
		String runId = requiredString(root, "runId", "$", -1, null);
		long revision = requiredLong(root, "revision", "$", -1, null);
		int currentStepIndex = requiredInt(root, "currentStepIndex", "$", -1, null);
		long updatedAtMillis = requiredLong(root, "updatedAtMillis", "$", -1, null);
		if (playerId.length() == 0)
			throw new CheckpointParseException("$.playerId", "non-empty string", "empty", (int)revision, -1, null, null);
		if (dungeonId.length() == 0)
			throw new CheckpointParseException("$.dungeonId", "non-empty string", "empty", (int)revision, -1, null, null);
		if (runId.length() == 0)
			throw new CheckpointParseException("$.runId", "non-empty string", "empty", (int)revision, -1, null, null);
		if (revision < 0)
			throw new CheckpointParseException("$.revision", "non-negative", Long.toString(revision), (int)revision, -1, null, null);
		if (currentStepIndex < 0) throw new CheckpointParseException("$.currentStepIndex", "non-negative",
			Integer.toString(currentStepIndex), (int)revision, -1, null, null);
		if (updatedAtMillis < 0) throw new CheckpointParseException("$.updatedAtMillis", "non-negative",
			Long.toString(updatedAtMillis), (int)revision, -1, null, null);

		Array<DungeonStepProgress> steps;
		ObjectMap<String, String> context;
		try {
			JsonValue stepsValue = requiredChild(root, "steps", "$", -1, null);
			if (!stepsValue.isArray()) {
				throw new CheckpointParseException("$.steps", "array", typeName(stepsValue), (int)revision, -1, null, null);
			}
			steps = new Array<DungeonStepProgress>();
			int index = 0;
			for (JsonValue stepValue = stepsValue.child; stepValue != null; stepValue = stepValue.next, index++) {
				String path = "$.steps[" + index + "]";
				if (!stepValue.isObject()) {
					throw new CheckpointParseException(path, "object", typeName(stepValue), (int)revision, index, null, null);
				}
				String stepId = requiredString(stepValue, "stepId", path, index, null);
				long completedAtMillis = requiredLong(stepValue, "completedAtMillis", path, index, stepId);
				if (stepId.length() == 0) throw new CheckpointParseException(path + ".stepId", "non-empty string", "empty",
					(int)revision, index, stepId, null);
				if (completedAtMillis < 0) throw new CheckpointParseException(path + ".completedAtMillis", "non-negative",
					Long.toString(completedAtMillis), (int)revision, index, stepId, null);
				JsonValue stateValue = requiredChild(stepValue, "state", path, index, stepId);
				ObjectMap<String, String> state = parseMap(stateValue, path + ".state", index, stepId);
				steps.add(new DungeonStepProgress(stepId, state, completedAtMillis));
			}

			JsonValue contextValue = requiredChild(root, "context", "$", -1, null);
			context = parseMap(contextValue, "$.context", -1, null);
		} catch (CheckpointParseException ex) {
			throw ex.withRevision((int)revision);
		}
		DungeonProgress progress;
		try {
			progress = new DungeonProgress(playerId, dungeonId, runId, revision, currentStepIndex, updatedAtMillis, steps, context);
		} catch (RuntimeException ex) {
			throw new CheckpointParseException("$", "valid progress", ex.toString(), (int)revision, -1, null, ex);
		}
		String expectedChecksum = checksum(progress);
		if (!expectedChecksum.equals(checksum)) {
			int errorStepIndex = Math.min(progress.getCurrentStepIndex(), progress.getCompletedSteps().size - 1);
			String errorStepId = errorStepIndex >= 0 ? progress.getCompletedSteps().get(errorStepIndex).getStepId() : null;
			throw new CheckpointParseException("$.checksum", expectedChecksum, checksum, (int)revision, errorStepIndex, errorStepId,
				null);
		}
		return progress;
	}

	static String checksum (DungeonProgress progress) {
		String canonical = canonical(progress);
		long hash = 0xcbf29ce484222325L;
		for (int i = 0; i < canonical.length(); i++) {
			char value = canonical.charAt(i);
			hash ^= value & 0xff;
			hash *= 0x100000001b3L;
			hash ^= (value >>> 8) & 0xff;
			hash *= 0x100000001b3L;
		}
		String hex = Long.toHexString(hash);
		StringBuilder result = new StringBuilder(16);
		for (int i = hex.length(); i < 16; i++)
			result.append('0');
		result.append(hex);
		return result.toString();
	}

	private static String canonical (DungeonProgress progress) {
		StringBuilder buffer = new StringBuilder();
		appendField(buffer, progress.getPlayerId());
		appendField(buffer, progress.getDungeonId());
		appendField(buffer, progress.getRunId());
		appendField(buffer, Long.toString(progress.getRevision()));
		appendField(buffer, Integer.toString(progress.getCurrentStepIndex()));
		appendField(buffer, Long.toString(progress.getUpdatedAtMillis()));
		Array<DungeonStepProgress> steps = progress.getCompletedSteps();
		appendField(buffer, Integer.toString(steps.size));
		for (DungeonStepProgress step : steps) {
			appendField(buffer, step.getStepId());
			appendField(buffer, Long.toString(step.getCompletedAtMillis()));
			appendMap(buffer, step.getState());
		}
		appendMap(buffer, progress.getContext());
		return buffer.toString();
	}

	private static void appendMap (StringBuilder buffer, ObjectMap<String, String> map) {
		Array<String> keys = map.keys().toArray();
		keys.sort();
		appendField(buffer, Integer.toString(keys.size));
		for (String key : keys) {
			appendField(buffer, key);
			appendField(buffer, map.get(key));
		}
	}

	private static void appendField (StringBuilder buffer, String value) {
		buffer.append(value.length()).append(':').append(value);
	}

	private static JsonValue encodeMap (ObjectMap<String, String> map) {
		JsonValue values = new JsonValue(ValueType.array);
		Array<String> keys = map.keys().toArray();
		keys.sort();
		for (String key : keys) {
			JsonValue entry = new JsonValue(ValueType.object);
			entry.addChild("key", new JsonValue(key));
			entry.addChild("value", new JsonValue(map.get(key)));
			values.addChild(entry);
		}
		return values;
	}

	private static ObjectMap<String, String> parseMap (JsonValue value, String path, int stepIndex, @Null String stepId)
		throws CheckpointParseException {
		if (!value.isArray()) throw new CheckpointParseException(path, "array", typeName(value), -1, stepIndex, stepId, null);
		ObjectMap<String, String> result = new ObjectMap<String, String>();
		int index = 0;
		for (JsonValue entry = value.child; entry != null; entry = entry.next, index++) {
			String entryPath = path + "[" + index + "]";
			if (!entry.isObject())
				throw new CheckpointParseException(entryPath, "object", typeName(entry), -1, stepIndex, stepId, null);
			String key = requiredString(entry, "key", entryPath, stepIndex, stepId);
			String entryValue = requiredString(entry, "value", entryPath, stepIndex, stepId);
			if (key.length() == 0)
				throw new CheckpointParseException(entryPath + ".key", "non-empty string", "empty", -1, stepIndex, stepId, null);
			if (result.containsKey(key))
				throw new CheckpointParseException(entryPath + ".key", "unique key", key, -1, stepIndex, stepId, null);
			result.put(key, entryValue);
		}
		return result;
	}

	private static JsonValue requiredChild (JsonValue parent, String name, String path, int stepIndex, @Null String stepId)
		throws CheckpointParseException {
		JsonValue value = parent.get(name);
		if (value == null) throw new CheckpointParseException(path + "." + name, "present", "missing", -1, stepIndex, stepId, null);
		return value;
	}

	private static String requiredString (JsonValue parent, String name, String path, int stepIndex, @Null String stepId)
		throws CheckpointParseException {
		JsonValue value = requiredChild(parent, name, path, stepIndex, stepId);
		if (!value.isString()) {
			throw new CheckpointParseException(path + "." + name, "string", typeName(value), -1, stepIndex, stepId, null);
		}
		return value.asString();
	}

	private static int requiredInt (JsonValue parent, String name, String path, int stepIndex, @Null String stepId)
		throws CheckpointParseException {
		JsonValue value = requiredChild(parent, name, path, stepIndex, stepId);
		if (!value.isLong() || value.asLong() < Integer.MIN_VALUE || value.asLong() > Integer.MAX_VALUE) {
			throw new CheckpointParseException(path + "." + name, "32-bit integer", typeName(value), -1, stepIndex, stepId, null);
		}
		return value.asInt();
	}

	private static long requiredLong (JsonValue parent, String name, String path, int stepIndex, @Null String stepId)
		throws CheckpointParseException {
		JsonValue value = requiredChild(parent, name, path, stepIndex, stepId);
		if (!value.isLong()) {
			throw new CheckpointParseException(path + "." + name, "long", typeName(value), -1, stepIndex, stepId, null);
		}
		return value.asLong();
	}

	private static String typeName (@Null JsonValue value) {
		if (value == null) return "missing";
		return value.type().name();
	}
}
