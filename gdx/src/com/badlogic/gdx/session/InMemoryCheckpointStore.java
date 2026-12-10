
package com.badlogic.gdx.session;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;
import com.badlogic.gdx.utils.ObjectMap;

/** Thread-safe in-memory checkpoint store, useful for tests and for modelling process restarts. */
public final class InMemoryCheckpointStore implements CheckpointStore {
	private final ObjectMap<String, String> values = new ObjectMap<String, String>();
	private int flushes;

	@Override
	public synchronized @Null String read (String key) {
		return values.get(key);
	}

	@Override
	public synchronized void write (String key, String value) {
		if (key == null || value == null) throw new IllegalArgumentException("key and value cannot be null.");
		values.put(key, value);
	}

	@Override
	public synchronized void flush () {
		flushes++;
	}

	@Override
	public synchronized void remove (String key) {
		values.remove(key);
	}

	public synchronized boolean contains (String key) {
		return values.containsKey(key);
	}

	public synchronized @Null String getRaw (String key) {
		return values.get(key);
	}

	public synchronized void putRaw (String key, String value) {
		values.put(key, value);
	}

	public synchronized Array<String> keys () {
		return values.keys().toArray();
	}

	public synchronized int getFlushCount () {
		return flushes;
	}
}
