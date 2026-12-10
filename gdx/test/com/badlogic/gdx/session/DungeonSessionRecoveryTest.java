
package com.badlogic.gdx.session;

import static org.junit.Assert.*;

import org.junit.Before;
import org.junit.Test;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter.OutputType;
import com.badlogic.gdx.utils.ObjectMap;

public class DungeonSessionRecoveryTest {
	private static final String STORAGE_KEY = "dungeon-run";
	private static final DungeonDefinition DEFINITION = new DungeonDefinition("entrance", "hall", "boss");

	private TestClock clock;
	private InMemoryCheckpointStore store;
	private DungeonSessionRecovery recovery;

	@Before
	public void setUp () {
		clock = new TestClock(1000);
		store = new InMemoryCheckpointStore();
		recovery = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
	}

	@Test
	public void restoresEveryItemAfterNetworkDisconnect () {
		DungeonProgress before = playTwoSteps();
		assertTrue(recovery.checkpoint(InterruptionCause.NETWORK_DISCONNECT).isDurable());

		DungeonSessionRecovery reconnected = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = reconnected.recover(InterruptionCause.NETWORK_DISCONNECT, before);

		assertTrue(result.getDiagnostic(), result.isRecovered());
		assertNull(before.findDifference(result.getProgress()));
		assertEquals(before, result.getProgress());
		assertEquals("hard", result.getProgress().getContext("difficulty"));
		assertEquals("2", result.getProgress().getCompletedSteps().get(1).getState("kills"));
	}

	@Test
	public void restoresEveryItemAfterBackgrounding () {
		DungeonProgress before = playTwoSteps();
		assertTrue(recovery.checkpoint(InterruptionCause.APP_BACKGROUNDED).isDurable());

		DungeonSessionRecovery resumed = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = resumed.recover(InterruptionCause.APP_BACKGROUNDED, before);

		assertTrue(result.getDiagnostic(), result.isRecovered());
		assertEquals(before, result.getProgress());
		assertEquals(before.getRunId(), result.getProgress().getRunId());
	}

	@Test
	public void restoresLatestStepAfterProcessKillWithoutCallback () {
		DungeonProgress before = playTwoSteps();

		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.PROCESS_KILLED, before);

		assertTrue(result.getDiagnostic(), result.isRecovered());
		assertEquals(before, result.getProgress());
		assertEquals(2, result.getProgress().getCurrentStepIndex());
		assertEquals(before.getRevision(), result.getProgress().getRevision());
	}

	@Test
	public void allInterruptionCausesProduceTheSameProgress () {
		DungeonProgress expected = null;
		InterruptionCause[] causes = InterruptionCause.values();
		for (InterruptionCause cause : causes) {
			TestClock causeClock = new TestClock(5000);
			InMemoryCheckpointStore causeStore = new InMemoryCheckpointStore();
			DungeonSessionRecovery writer = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, causeStore, causeClock);
			DungeonProgress before = playTwoSteps(writer);
			writer.checkpoint(cause);
			if (expected == null) expected = before;
			assertEquals(expected, before);

			DungeonSessionRecovery reader = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, causeStore, causeClock);
			RecoveryResult result = reader.recover(cause, before);
			assertTrue(cause + ": " + result.getDiagnostic(), result.isRecovered());
			assertEquals(expected, result.getProgress());
		}
	}

	@Test
	public void missingStepFieldNamesTheExactStepAndPath () {
		playTwoSteps();
		tamperLatestStep(1, new Tamper() {
			@Override
			public void apply (JsonValue step) {
				step.remove("state");
			}
		});

		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.PROCESS_KILLED);

		assertFalse(result.isRecovered());
		assertEquals(RecoveryStatus.CORRUPT_CHECKPOINT, result.getStatus());
		assertEquals(1, result.getMissingStepIndex());
		assertEquals("hall", result.getMissingStepId());
		assertTrue(result.getMissingPath(), result.getMissingPath().contains("$.steps[1].state"));
		assertTrue(result.getDiagnostic(), result.getDiagnostic().contains("$.steps[1].state"));
	}

	@Test
	public void checksumMismatchIsReported () {
		recovery.start("player-1", "crypt", "run-1");
		recovery.completeCurrentStep(state("hp", "8"));
		tamperLatestStep(0, new Tamper() {
			@Override
			public void apply (JsonValue step) {
				step.get("state").get(0).get("value").set("9");
			}
		});

		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.NETWORK_DISCONNECT);

		assertFalse(result.isRecovered());
		assertEquals(RecoveryStatus.CHECKSUM_MISMATCH, result.getStatus());
		assertEquals("$.checksum", result.getMissingPath());
	}

	@Test
	public void definitionMismatchPointsAtTheMissingStep () {
		recovery.start("player-1", "crypt", "run-1");
		recovery.completeCurrentStep(state("hp", "8"));
		recovery.completeCurrentStep(state("hp", "6"));

		DungeonDefinition changed = new DungeonDefinition("entrance", "armory", "boss");
		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, changed, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.PROCESS_KILLED);

		assertFalse(result.isRecovered());
		assertEquals(RecoveryStatus.INCOMPLETE_STEP_SEQUENCE, result.getStatus());
		assertEquals(1, result.getMissingStepIndex());
		assertEquals("armory", result.getMissingStepId());
		assertTrue(result.getDiagnostic(), result.getDiagnostic().contains("$.steps[1].stepId"));
	}

	@Test
	public void writeFailureKeepsLastCommittedStepAndNamesTheMissingOne () {
		FailingCheckpointStore failingStore = new FailingCheckpointStore(store, clock);
		DungeonSessionRecovery writer = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, failingStore, clock);
		writer.start("player-1", "crypt", "run-1");
		writer.completeCurrentStep(state("hp", "10"));
		failingStore.failNextWrite = true;

		try {
			writer.completeCurrentStep(state("hp", "9"));
			fail("Expected a checkpoint write failure.");
		} catch (CheckpointWriteException ex) {
			assertEquals("hall", ex.getStepId());
			assertEquals(1, ex.getStepIndex());
		}

		assertEquals(1, writer.getProgress().getCurrentStepIndex());
		DungeonSessionRecovery reader = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = reader.recover(InterruptionCause.PROCESS_KILLED);
		assertTrue(result.getDiagnostic(), result.isRecovered());
		assertEquals(1, result.getProgress().getCurrentStepIndex());
		assertEquals("entrance", result.getProgress().getCompletedSteps().get(0).getStepId());
	}

	@Test
	public void mismatchAgainstPreInterruptionSnapshotPointsAtFirstDifference () {
		DungeonProgress before = playTwoSteps();
		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.PROCESS_KILLED, before);
		assertTrue(result.isRecovered());

		DungeonProgress edited = new DungeonProgress(before.getPlayerId(), before.getDungeonId(), before.getRunId(),
			before.getRevision() + 1, before.getCurrentStepIndex(), before.getUpdatedAtMillis(), before.getCompletedSteps(),
			before.getContext());
		RecoveryResult mismatch = restarted.recover(InterruptionCause.PROCESS_KILLED, edited);
		assertFalse(mismatch.isRecovered());
		assertEquals(RecoveryStatus.PROGRESS_MISMATCH, mismatch.getStatus());
		assertEquals("$.revision", mismatch.getMissingPath());
	}

	@Test
	public void corruptNewestSlotFallsBackToPreviousDurableStep () {
		recovery.start("player-1", "crypt", "run-1");
		recovery.completeCurrentStep(state("hp", "10"));
		recovery.completeCurrentStep(state("hp", "8"));
		store.putRaw(STORAGE_KEY + ".slot0", "{partial");

		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.PROCESS_KILLED);

		assertTrue(result.getDiagnostic(), result.isRecovered());
		assertEquals(1, result.getProgress().getCurrentStepIndex());
		assertEquals("entrance", result.getProgress().getCompletedSteps().get(0).getStepId());
		assertFalse(result.getWarnings().isEmpty());
	}

	@Test
	public void malformedCheckpointDoesNotEscapeAsRuntimeException () {
		recovery.start("player-1", "crypt", "run-1");
		store.putRaw(STORAGE_KEY + ".slot0", "{broken");

		RecoveryResult result = recovery.recover(InterruptionCause.PROCESS_KILLED);

		assertFalse(result.isRecovered());
		assertEquals(RecoveryStatus.CORRUPT_CHECKPOINT, result.getStatus());
		assertEquals("$", result.getMissingPath());
	}

	@Test
	public void missingCheckpointIsDistinctFromCorruption () {
		RecoveryResult result = recovery.recover(InterruptionCause.PROCESS_KILLED);
		assertFalse(result.isRecovered());
		assertEquals(RecoveryStatus.NO_CHECKPOINT, result.getStatus());
	}

	@Test
	public void completedDungeonRestoresAsCompleted () {
		recovery.start("player-1", "crypt", "run-1");
		recovery.completeCurrentStep(state("boss", "dead"));
		recovery.completeCurrentStep(state("hall", "clear"));
		DungeonProgress before = recovery.completeCurrentStep(state("exit", "open"));
		assertTrue(before.isComplete(DEFINITION));

		DungeonSessionRecovery restarted = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, store, clock);
		RecoveryResult result = restarted.recover(InterruptionCause.PROCESS_KILLED, before);
		assertTrue(result.getDiagnostic(), result.isRecovered());
		assertTrue(result.getProgress().isComplete(DEFINITION));
		assertEquals(before, result.getProgress());
	}

	@Test
	public void fileStoreRestoresAfterRealProcessRestart () {
		FileHandle directory = FileHandle.tempDirectory("dungeon-session-test");
		try {
			FileCheckpointStore fileStore = new FileCheckpointStore(directory);
			DungeonSessionRecovery writer = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, fileStore, clock);
			DungeonProgress before = playTwoSteps(writer);

			DungeonSessionRecovery reader = new DungeonSessionRecovery(STORAGE_KEY, DEFINITION, fileStore, clock);
			RecoveryResult result = reader.recover(InterruptionCause.PROCESS_KILLED, before);
			assertTrue(result.getDiagnostic(), result.isRecovered());
			assertEquals(before, result.getProgress());
		} finally {
			directory.deleteDirectory();
		}
	}

	private DungeonProgress playTwoSteps () {
		return playTwoSteps(recovery);
	}

	private DungeonProgress playTwoSteps (DungeonSessionRecovery target) {
		target.start("player-1", "crypt", "run-1");
		target.putContext("difficulty", "hard");
		target.completeCurrentStep(state("hp", "10", "loot", "key"));
		target.completeCurrentStep(state("hp", "7", "kills", "2"));
		return target.getProgress();
	}

	private void tamperLatestStep (int stepIndex, Tamper tamper) {
		store.remove(STORAGE_KEY + ".slot0");
		String key = STORAGE_KEY + ".slot1";
		String raw = store.getRaw(key);
		assertNotNull(raw);
		JsonValue root = new JsonReader().parse(raw);
		tamper.apply(root.get("steps").get(stepIndex));
		store.putRaw(key, root.toJson(OutputType.json));
	}

	private static ObjectMap<String, String> state (String... values) {
		ObjectMap<String, String> state = new ObjectMap<String, String>();
		for (int i = 0; i < values.length; i += 2)
			state.put(values[i], values[i + 1]);
		return state;
	}

	private interface Tamper {
		void apply (JsonValue step);
	}

	private static class TestClock implements DungeonSessionRecovery.TimeSource {
		long now;

		TestClock (long now) {
			this.now = now;
		}

		@Override
		public long nowMillis () {
			return now++;
		}
	}

	private static class FailingCheckpointStore implements CheckpointStore {
		private final CheckpointStore delegate;
		private final TestClock clock;
		boolean failNextWrite;

		FailingCheckpointStore (CheckpointStore delegate, TestClock clock) {
			this.delegate = delegate;
			this.clock = clock;
		}

		@Override
		public String read (String key) throws Exception {
			return delegate.read(key);
		}

		@Override
		public void write (String key, String value) throws Exception {
			if (failNextWrite) {
				failNextWrite = false;
				throw new IllegalStateException("simulated write failure at " + clock.nowMillis());
			}
			delegate.write(key, value);
		}

		@Override
		public void flush () throws Exception {
			delegate.flush();
		}

		@Override
		public void remove (String key) throws Exception {
			delegate.remove(key);
		}
	}
}
