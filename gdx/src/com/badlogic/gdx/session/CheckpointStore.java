
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Null;

/** Raw storage used by {@link DungeonSessionRecovery}.
 * <p>
 * A checkpoint is durable when {@link #write(String, String)} and {@link #flush()} have both returned normally. Implementations
 * should make each write atomic. The recovery component uses two alternating slots, so a process dying during one write can still
 * recover the previous slot.
 * <p>
 * {@link InMemoryCheckpointStore} is provided for tests and local simulations. Persistent backends can wrap a
 * {@link com.badlogic.gdx.Preferences} instance with {@link PreferencesCheckpointStore}. */
public interface CheckpointStore {
	/** @return the stored value, or null when the key does not exist. */
	public @Null String read (String key) throws Exception;

	/** Stores one complete value. Implementations must not expose a partially written value to readers. */
	public void write (String key, String value) throws Exception;

	/** Makes all previous writes durable before returning. */
	public void flush () throws Exception;

	/** Removes a value. Starting a new run uses this to discard stale slots from a previous run. */
	public void remove (String key) throws Exception;
}
