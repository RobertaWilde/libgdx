
package com.badlogic.gdx.session;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Null;

/** File-backed checkpoint store using a temporary file and rename for each slot write.
 * <p>
 * Each call writes one complete slot to a temporary sibling and then moves it over the destination. A process killed while the
 * temporary file is being written leaves the previous slot untouched. Callers should place the directory on storage that supports
 * atomic rename within the same directory (normal app-private storage does). */
public final class FileCheckpointStore implements CheckpointStore {
	private final FileHandle directory;

	public FileCheckpointStore (FileHandle directory) {
		if (directory == null) throw new IllegalArgumentException("directory cannot be null.");
		this.directory = directory;
		if (!directory.exists()) directory.mkdirs();
		if (!directory.isDirectory()) throw new IllegalArgumentException("Checkpoint path is not a directory: " + directory);
	}

	@Override
	public @Null String read (String key) {
		FileHandle file = file(key);
		if (file.exists()) return file.readString("UTF-8");
		FileHandle temporary = temporary(file);
		if (temporary.exists() && !temporary.isDirectory()) return temporary.readString("UTF-8");
		return null;
	}

	@Override
	public void write (String key, String value) {
		if (key == null || value == null) throw new IllegalArgumentException("key and value cannot be null.");
		FileHandle file = file(key);
		FileHandle temporary = temporary(file);
		temporary.writeString(value, false, "UTF-8");
		temporary.moveTo(file);
	}

	/** Writes are already moved into place before this method returns. */
	@Override
	public void flush () {
	}

	@Override
	public void remove (String key) {
		FileHandle file = file(key);
		if (file.exists()) file.delete();
		FileHandle temporary = temporary(file);
		if (temporary.exists()) temporary.delete();
	}

	private FileHandle file (String key) {
		return directory.child(fileName(key) + ".checkpoint");
	}

	private static FileHandle temporary (FileHandle file) {
		return file.sibling(file.name() + ".tmp");
	}

	private static String fileName (String key) {
		StringBuilder result = new StringBuilder(key.length() + 16);
		for (int i = 0; i < key.length(); i++) {
			char value = key.charAt(i);
			if ((value >= 'a' && value <= 'z') || (value >= 'A' && value <= 'Z') || (value >= '0' && value <= '9') || value == '-'
				|| value == '_' || value == '.') {
				result.append(value);
			} else {
				result.append('%');
				appendHex(result, value);
			}
		}
		return result.toString();
	}

	private static void appendHex (StringBuilder result, char value) {
		String hex = Integer.toHexString(value);
		for (int i = hex.length(); i < 4; i++)
			result.append('0');
		result.append(hex);
	}
}
