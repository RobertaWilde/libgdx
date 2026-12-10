
package com.badlogic.gdx.session;

import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.Null;

/** Checkpoint store backed by a libGDX {@link Preferences} instance.
 * <p>
 * Callers that must survive an immediate process kill should use a backend whose {@link Preferences#flush()} is synchronous and
 * atomic. On Android, for example, a game should use a storage adapter that commits before returning from flush rather than an
 * asynchronous preference write. */
public final class PreferencesCheckpointStore implements CheckpointStore {
	private final Preferences preferences;

	public PreferencesCheckpointStore (Preferences preferences) {
		if (preferences == null) throw new IllegalArgumentException("preferences cannot be null.");
		this.preferences = preferences;
	}

	@Override
	public @Null String read (String key) {
		if (!preferences.contains(key)) return null;
		return preferences.getString(key, null);
	}

	@Override
	public void write (String key, String value) {
		preferences.putString(key, value);
	}

	@Override
	public void flush () {
		preferences.flush();
	}

	@Override
	public void remove (String key) {
		preferences.remove(key);
	}
}
