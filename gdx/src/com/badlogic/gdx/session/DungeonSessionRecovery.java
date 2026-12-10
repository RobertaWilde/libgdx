
package com.badlogic.gdx.session;

import java.util.Random;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;
import com.badlogic.gdx.utils.ObjectMap;

/** Durable, item-by-item recoverable progress for one dungeon run.
 * <p>
 * Every completed step is written through to two alternating checkpoint slots before it becomes the current in-memory state. A
 * network disconnect and an app background transition can call {@link #checkpoint(InterruptionCause)}; a process that is killed
 * without a callback still leaves the last completed step in storage. Restoring validates schema, checksum, identity and the
 * ordered step sequence, and reports the first missing field or step when recovery cannot complete.
 * <p>
 * All public methods are synchronized. One instance represents one run and one storage key. */
public final class DungeonSessionRecovery {
	private static final int SLOT_COUNT = 2;
	private static final Random RUN_ID_RANDOM = new Random();

	/** Supplies wall-clock milliseconds. Inject a deterministic source in tests. */
	public interface TimeSource {
		long nowMillis ();
	}

	private final String storageKey;
	private final DungeonDefinition definition;
	private final CheckpointStore store;
	private final TimeSource timeSource;
	private final DungeonCheckpointCodec codec = new DungeonCheckpointCodec();
	private DungeonProgress progress;

	public DungeonSessionRecovery (String storageKey, DungeonDefinition definition, CheckpointStore store) {
		this(storageKey, definition, store, new TimeSource() {
			@Override
			public long nowMillis () {
				return System.currentTimeMillis();
			}
		});
	}

	public DungeonSessionRecovery (String storageKey, DungeonDefinition definition, CheckpointStore store, TimeSource timeSource) {
		if (storageKey == null || storageKey.length() == 0) throw new IllegalArgumentException("storageKey cannot be empty.");
		if (definition == null) throw new IllegalArgumentException("definition cannot be null.");
		if (store == null) throw new IllegalArgumentException("store cannot be null.");
		if (timeSource == null) throw new IllegalArgumentException("timeSource cannot be null.");
		this.storageKey = storageKey;
		this.definition = definition;
		this.store = store;
		this.timeSource = timeSource;
	}

	/** Starts a new run at step zero and persists revision zero. Stale slots from a previous run with the same key are removed. */
	public synchronized DungeonProgress start (String playerId, String dungeonId, String runId) {
		DungeonProgress started = new DungeonProgress(playerId, dungeonId, runId, 0, 0, now(), new Array<DungeonStepProgress>(),
			new ObjectMap<String, String>());
		clearSlots();
		persist(started, 0);
		progress = started;
		return started;
	}

	/** Starts a new run with a generated stable run id. */
	public synchronized DungeonProgress start (String playerId, String dungeonId) {
		String runId = Long.toHexString(now()) + "-" + Long.toHexString(RUN_ID_RANDOM.nextLong());
		return start(playerId, dungeonId, runId);
	}

	/** Completes the current step and makes the new snapshot durable before returning. */
	public synchronized DungeonProgress completeCurrentStep (ObjectMap<String, String> state) {
		if (progress == null) throw new IllegalStateException("Start or restore a run first.");
		int stepIndex = progress.getCurrentStepIndex();
		String stepId = definition.getStepId(stepIndex);
		if (stepId == null) throw new IllegalStateException("The dungeon run is already complete.");

		long now = now();
		Array<DungeonStepProgress> steps = progress.getCompletedSteps();
		steps.add(new DungeonStepProgress(stepId, state, now));
		DungeonProgress next = new DungeonProgress(progress.getPlayerId(), progress.getDungeonId(), progress.getRunId(),
			progress.getRevision() + 1, stepIndex + 1, now, steps, progress.getContext());
		persist(next, (int)(next.getRevision() & 1));
		progress = next;
		return next;
	}

	/** Completes the current step only if it is the expected one. */
	public synchronized DungeonProgress completeStep (String expectedStepId, ObjectMap<String, String> state) {
		if (progress == null) throw new IllegalStateException("Start or restore a run first.");
		int stepIndex = progress.getCurrentStepIndex();
		String stepId = definition.getStepId(stepIndex);
		if (expectedStepId == null ? stepId != null : !expectedStepId.equals(stepId)) {
			throw new IllegalArgumentException("Expected step " + expectedStepId + " but current step is " + stepId + ".");
		}
		return completeCurrentStep(state);
	}

	/** Adds or replaces one run-wide state value. The current step is unchanged, but the snapshot revision increases. */
	public synchronized DungeonProgress putContext (String key, String value) {
		if (progress == null) throw new IllegalStateException("Start or restore a run first.");
		if (key == null || key.length() == 0) throw new IllegalArgumentException("key cannot be empty.");
		if (value == null) throw new IllegalArgumentException("value cannot be null.");
		ObjectMap<String, String> context = progress.getContext();
		context.put(key, value);
		DungeonProgress next = new DungeonProgress(progress.getPlayerId(), progress.getDungeonId(), progress.getRunId(),
			progress.getRevision() + 1, progress.getCurrentStepIndex(), now(), progress.getCompletedSteps(), context);
		persist(next, (int)(next.getRevision() & 1));
		progress = next;
		return next;
	}

	public synchronized DungeonProgress removeContext (String key) {
		if (progress == null) throw new IllegalStateException("Start or restore a run first.");
		if (key == null) throw new IllegalArgumentException("key cannot be null.");
		if (!progress.getContext().containsKey(key)) return progress;
		ObjectMap<String, String> context = progress.getContext();
		context.remove(key);
		DungeonProgress next = new DungeonProgress(progress.getPlayerId(), progress.getDungeonId(), progress.getRunId(),
			progress.getRevision() + 1, progress.getCurrentStepIndex(), now(), progress.getCompletedSteps(), context);
		persist(next, (int)(next.getRevision() & 1));
		progress = next;
		return next;
	}

	/** Flushes and verifies the current snapshot. Returns a diagnostic result instead of throwing on a storage failure. */
	public synchronized CheckpointResult checkpoint (InterruptionCause cause) {
		if (progress == null) {
			return new CheckpointResult(false, -1, -1, null, "No active run to checkpoint.", new Array<String>());
		}
		LoadResult load = loadLatest();
		Array<String> warnings = load.warnings;
		if (load.conflict) {
			return new CheckpointResult(false, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
				"Checkpoint slots contain different progress at the same revision (" + cause + ").", warnings);
		}
		if (load.best != null && load.best.getRevision() > progress.getRevision()) {
			return new CheckpointResult(false, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
				"Stored revision " + load.best.getRevision() + " is ahead of in-memory revision " + progress.getRevision() + ".",
				warnings);
		}
		if (load.best != null && load.best.getRevision() == progress.getRevision()) {
			if (!load.best.equals(progress)) {
				ProgressDifference difference = progress.findDifference(load.best);
				return new CheckpointResult(false, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
					"Stored progress differs from memory: " + difference + ".", warnings);
			}
			try {
				store.flush();
			} catch (Exception ex) {
				return new CheckpointResult(false, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
					"Failed to flush checkpoint: " + ex.getMessage(), warnings);
			}
			return new CheckpointResult(true, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
				"Checkpoint is durable (" + cause + ").", warnings);
		}

		try {
			int targetSlot = load.bestSlot >= 0 ? 1 - load.bestSlot : (int)(progress.getRevision() & 1);
			persist(progress, targetSlot);
		} catch (CheckpointWriteException ex) {
			return new CheckpointResult(false, progress.getRevision(), ex.getStepIndex(), ex.getStepId(),
				"Failed to write checkpoint: " + ex.getMessage(), warnings);
		}
		LoadResult verified = loadLatest();
		warnings.addAll(verified.warnings);
		if (verified.conflict || verified.best == null || !verified.best.equals(progress)) {
			return new CheckpointResult(false, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
				"Checkpoint verification failed (" + cause + ").", warnings);
		}
		return new CheckpointResult(true, progress.getRevision(), currentStepIndex(progress), currentStepId(progress),
			"Checkpoint is durable (" + cause + ").", warnings);
	}

	/** Restores the latest valid checkpoint without comparing it to a previous snapshot. */
	public synchronized RecoveryResult restore (InterruptionCause cause) {
		return restoreInternal(cause, null, null, null, false);
	}

	/** Restores and verifies every item against the snapshot that existed before the interruption. */
	public synchronized RecoveryResult restore (InterruptionCause cause, @Null DungeonProgress expected) {
		return restoreInternal(cause, null, null, expected, expected != null);
	}

	/** Restores and verifies that the checkpoint belongs to the expected player and dungeon. */
	public synchronized RecoveryResult restore (String expectedPlayerId, String expectedDungeonId, InterruptionCause cause) {
		return restoreInternal(cause, expectedPlayerId, expectedDungeonId, null, false);
	}

	public synchronized RecoveryResult recover (InterruptionCause cause) {
		return restore(cause);
	}

	public synchronized RecoveryResult recover (InterruptionCause cause, @Null DungeonProgress expected) {
		return restore(cause, expected);
	}

	public synchronized RecoveryResult recover (String expectedPlayerId, String expectedDungeonId, InterruptionCause cause) {
		return restore(expectedPlayerId, expectedDungeonId, cause);
	}

	/** @return the current in-memory snapshot, or null before start/recover. */
	public synchronized @Null DungeonProgress getProgress () {
		return progress;
	}

	private RecoveryResult restoreInternal (InterruptionCause cause, @Null String expectedPlayerId, @Null String expectedDungeonId,
		@Null DungeonProgress expected, boolean compareExpected) {
		LoadResult load = loadLatest();
		if (load.conflict) {
			return conflictResult(cause, load);
		}
		if (load.best == null) return loadFailure(cause, load);

		if (expectedPlayerId != null && !expectedPlayerId.equals(load.best.getPlayerId())) {
			return new RecoveryResult(RecoveryStatus.IDENTITY_MISMATCH, cause, load.best, load.bestSlot, "$.playerId", -1, null,
				expectedPlayerId, load.best.getPlayerId(), "Checkpoint belongs to a different player.", load.warnings);
		}
		if (expectedDungeonId != null && !expectedDungeonId.equals(load.best.getDungeonId())) {
			return new RecoveryResult(RecoveryStatus.IDENTITY_MISMATCH, cause, load.best, load.bestSlot, "$.dungeonId", -1, null,
				expectedDungeonId, load.best.getDungeonId(), "Checkpoint belongs to a different dungeon.", load.warnings);
		}

		ProgressDifference definitionDifference = validateDefinition(load.best);
		if (definitionDifference != null) {
			return new RecoveryResult(RecoveryStatus.INCOMPLETE_STEP_SEQUENCE, cause, null, load.bestSlot,
				definitionDifference.getPath(), definitionDifference.getMissingStepIndex(), definitionDifference.getMissingStepId(),
				definitionDifference.getExpected(), definitionDifference.getActual(),
				"Checkpoint step sequence is incomplete: " + definitionDifference + ".", load.warnings);
		}

		if (progress != null) {
			if (load.best.getRevision() < progress.getRevision()) {
				int stepIndex = currentStepIndex(progress);
				return new RecoveryResult(RecoveryStatus.PROGRESS_AHEAD_OF_CHECKPOINT, cause, load.best, load.bestSlot, "$.revision",
					stepIndex, definition.getStepId(stepIndex), Long.toString(progress.getRevision()),
					Long.toString(load.best.getRevision()),
					"Durable revision " + load.best.getRevision() + " is behind in-memory revision " + progress.getRevision()
						+ "; missing step " + stepIndex + " (" + definition.getStepId(stepIndex) + ").",
					load.warnings);
			}
			if (load.best.getRevision() == progress.getRevision() && !load.best.equals(progress)) {
				ProgressDifference difference = progress.findDifference(load.best);
				return new RecoveryResult(RecoveryStatus.PROGRESS_MISMATCH, cause, load.best, load.bestSlot, difference.getPath(),
					difference.getMissingStepIndex(), difference.getMissingStepId(), difference.getExpected(), difference.getActual(),
					"Recovered progress differs from memory: " + difference + ".", load.warnings);
			}
		}

		if (compareExpected && expected != null) {
			ProgressDifference difference = expected.findDifference(load.best);
			if (difference != null) {
				return new RecoveryResult(RecoveryStatus.PROGRESS_MISMATCH, cause, load.best, load.bestSlot, difference.getPath(),
					difference.getMissingStepIndex(), difference.getMissingStepId(), difference.getExpected(), difference.getActual(),
					"Recovered progress differs at " + difference.getPath() + "; missing step " + difference.getMissingStepIndex()
						+ " (" + difference.getMissingStepId() + ").",
					load.warnings);
			}
		}

		progress = load.best;
		return new RecoveryResult(RecoveryStatus.RECOVERED, cause, load.best, load.bestSlot, null, -1, null, null, null,
			"Recovered revision " + load.best.getRevision() + " from slot " + load.bestSlot + ".", load.warnings);
	}

	private @Null ProgressDifference validateDefinition (DungeonProgress value) {
		int currentStepIndex = value.getCurrentStepIndex();
		int completedCount = value.getCompletedSteps().size;
		if (currentStepIndex != completedCount) {
			int index = Math.min(currentStepIndex, completedCount);
			return new ProgressDifference("$.currentStepIndex", Integer.toString(completedCount), Integer.toString(currentStepIndex),
				index, definition.getStepId(index));
		}
		if (currentStepIndex > definition.size()) {
			return new ProgressDifference("$.currentStepIndex", Integer.toString(definition.size()),
				Integer.toString(currentStepIndex), definition.size(), null);
		}
		Array<DungeonStepProgress> steps = value.getCompletedSteps();
		for (int i = 0; i < steps.size; i++) {
			String expectedStepId = definition.getStepId(i);
			String actualStepId = steps.get(i).getStepId();
			if (expectedStepId == null ? actualStepId != null : !expectedStepId.equals(actualStepId)) {
				return new ProgressDifference("$.steps[" + i + "].stepId", expectedStepId, actualStepId, i, expectedStepId);
			}
		}
		return null;
	}

	private RecoveryResult conflictResult (InterruptionCause cause, LoadResult load) {
		return new RecoveryResult(RecoveryStatus.CONFLICTING_CHECKPOINTS, cause, null, load.bestSlot, "$.revision", -1, null, null,
			null, "Two checkpoint slots contain different progress at the same revision.", load.warnings);
	}

	private RecoveryResult loadFailure (InterruptionCause cause, LoadResult load) {
		CheckpointParseException error = load.bestError;
		if (error != null) {
			int stepIndex = error.getStepIndex();
			String stepId = error.getStepId();
			if (stepId == null && stepIndex >= 0) stepId = definition.getStepId(stepIndex);
			RecoveryStatus status = error.getPath().endsWith("checksum") ? RecoveryStatus.CHECKSUM_MISMATCH
				: RecoveryStatus.CORRUPT_CHECKPOINT;
			return new RecoveryResult(status, cause, null, load.bestSlot, error.getPath(), stepIndex, stepId, null, null,
				"Could not restore checkpoint: " + error.getMessage() + ".", load.warnings);
		}
		if (load.readFailure) {
			return new RecoveryResult(RecoveryStatus.STORE_FAILURE, cause, null, load.bestSlot, null, -1, null, null, null,
				"Checkpoint storage could not be read.", load.warnings);
		}
		return new RecoveryResult(RecoveryStatus.NO_CHECKPOINT, cause, null, load.bestSlot, null, -1, null, null, null,
			"No checkpoint exists for this run.", load.warnings);
	}

	private LoadResult loadLatest () {
		LoadResult result = new LoadResult();
		for (int slot = 0; slot < SLOT_COUNT; slot++) {
			String key = slotKey(slot);
			String raw;
			try {
				raw = store.read(key);
			} catch (Exception ex) {
				result.readFailure = true;
				result.warnings.add("Could not read checkpoint slot " + slot + ": " + ex.getMessage());
				continue;
			}
			if (raw == null || raw.length() == 0) continue;
			try {
				DungeonProgress candidate = codec.decode(raw);
				if (result.best == null || candidate.getRevision() > result.best.getRevision()) {
					result.best = candidate;
					result.bestSlot = slot;
					result.conflict = false;
				} else if (candidate.getRevision() == result.best.getRevision() && !candidate.equals(result.best)) {
					result.conflict = true;
				}
			} catch (CheckpointParseException ex) {
				result.warnings.add("Checkpoint slot " + slot + " is invalid: " + ex.getMessage());
				if (result.bestError == null || ex.getRevision() > result.bestError.getRevision()
					|| (ex.getRevision() == result.bestError.getRevision() && ex.getStepIndex() > result.bestError.getStepIndex())) {
					result.bestError = ex;
				}
			} catch (RuntimeException ex) {
				CheckpointParseException wrapped = new CheckpointParseException("$", "valid checkpoint", ex.toString(), -1, -1, null,
					ex);
				result.warnings.add("Checkpoint slot " + slot + " is invalid: " + wrapped.getMessage());
				if (result.bestError == null) result.bestError = wrapped;
			}
		}
		return result;
	}

	private void persist (DungeonProgress value, int slot) {
		String encoded = codec.encode(value);
		try {
			store.write(slotKey(slot), encoded);
			store.flush();
		} catch (Exception ex) {
			int stepIndex = persistedStepIndex(value);
			throw new CheckpointWriteException(value.getRevision(), stepIndex, definition.getStepId(stepIndex), ex);
		}
	}

	private void clearSlots () {
		try {
			for (int slot = 0; slot < SLOT_COUNT; slot++)
				store.remove(slotKey(slot));
			store.flush();
		} catch (Exception ex) {
			throw new CheckpointWriteException(0, 0, definition.getStepId(0), ex);
		}
	}

	private int persistedStepIndex (DungeonProgress value) {
		Array<DungeonStepProgress> steps = value.getCompletedSteps();
		if (steps.size > 0 && value.getCurrentStepIndex() == steps.size) return steps.size - 1;
		if (value.getCurrentStepIndex() < definition.size()) return value.getCurrentStepIndex();
		return steps.size - 1;
	}

	private int currentStepIndex (DungeonProgress value) {
		int index = value.getCurrentStepIndex();
		if (index < definition.size()) return index;
		return Math.max(0, definition.size() - 1);
	}

	private @Null String currentStepId (DungeonProgress value) {
		int index = value.getCurrentStepIndex();
		return index < definition.size() ? definition.getStepId(index) : null;
	}

	private long now () {
		long now = timeSource.nowMillis();
		return now < 0 ? 0 : now;
	}

	private String slotKey (int slot) {
		return storageKey + ".slot" + slot;
	}

	private static class LoadResult {
		DungeonProgress best;
		int bestSlot = -1;
		CheckpointParseException bestError;
		boolean conflict;
		boolean readFailure;
		final Array<String> warnings = new Array<String>();
	}
}
