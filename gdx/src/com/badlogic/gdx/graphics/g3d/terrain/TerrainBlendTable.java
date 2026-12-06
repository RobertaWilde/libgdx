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

package com.badlogic.gdx.graphics.g3d.terrain;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Pool;

/** The normalized "tile - layer - texture - weight - over-limit" table. Every {@link TerrainBlendEntry} row records
 * one texture contribution of one tile; {@link #getOverLimitTileIds()} lists the tiles that exceeded the packed
 * channel budget. The table is the single source of truth handed to {@link TerrainWeightPacker} and
 * {@link TerrainSplatShader} <em>before</em> shading, so the CPU and the editor agree on what reaches the GPU.
 * <p>
 * Rows are pooled and the table can be {@link #reset() reset} between frames, making repeated normalization of large
 * tile sets allocation free. */
public class TerrainBlendTable {
	private final Pool<TerrainBlendEntry> entryPool = new Pool<TerrainBlendEntry>(64) {
		@Override
		protected TerrainBlendEntry newObject () {
			return new TerrainBlendEntry();
		}
	};

	private final Array<TerrainBlendEntry> rows = new Array<TerrainBlendEntry>(true, 64, TerrainBlendEntry.class);
	private final IntList overLimitTileIds = new IntList();

	/** All rows, ordered by tile id and then by the original authored layer order. */
	public Array<TerrainBlendEntry> getRows () {
		return rows;
	}

	/** Ids of every tile whose distinct layer count (after duplicate-texture merging) was above the configured
	 * limit, including tiles handled with {@link OverLimitStrategy#SCALE_ALL}. */
	public IntList getOverLimitTileIds () {
		return overLimitTileIds;
	}

	public boolean isTileOverLimit (int tileId) {
		return overLimitTileIds.contains(tileId);
	}

	public int getRowCount () {
		return rows.size;
	}

	public TerrainBlendEntry getRow (int index) {
		return rows.get(index);
	}
	/** Rows of one tile in packed-channel order; an empty array when the tile id is unknown. */
	public Array<TerrainBlendEntry> getRows (int tileId) {
		Array<TerrainBlendEntry> out = new Array<TerrainBlendEntry>(true, 4, TerrainBlendEntry.class);
		for (int i = 0; i < rows.size; i++) {
			TerrainBlendEntry row = rows.get(i);
			if (row.tileId == tileId) out.add(row);
		}
		return out;
	}

	/** Returns all rows belonging to {@code tileId}, appending them to {@code out} without allocating a new array.
	 * Used on the hot path. */
	public void getRows (int tileId, Array<TerrainBlendEntry> out) {
		for (int i = 0; i < rows.size; i++) {
			TerrainBlendEntry row = rows.get(i);
			if (row.tileId == tileId) out.add(row);
		}
	}

	TerrainBlendEntry addRow (int tileId, int sourceLayer, int textureIndex, float originalWeight,
		float normalizedWeight, boolean overLimit, int[] mergedSourceLayers) {
		TerrainBlendEntry entry = entryPool.obtain();
		entry.set(tileId, sourceLayer, textureIndex, originalWeight, normalizedWeight, overLimit, mergedSourceLayers);
		rows.add(entry);
		return entry;
	}

	void markOverLimit (int tileId) {
		if (!overLimitTileIds.contains(tileId)) overLimitTileIds.add(tileId);
	}

	/** Frees every row back to the pool and clears the over-limit list. The table can be reused afterwards. */
	public void reset () {
		entryPool.freeAll(rows);
		rows.clear();
		overLimitTileIds.clear();
	}

	/** Minimal growable int list with linear {@link #contains(int)}; over-limit tile sets are small and this keeps
	 * the table free of boxing collections on every platform including GWT. */
	public static class IntList {
		int[] items = new int[8];
		int size;

	public void add (int value) {
			if (size == items.length) {
				int[] grown = new int[size * 2];
				System.arraycopy(items, 0, grown, 0, size);
				items = grown;
			}
			items[size++] = value;
		}

		public boolean contains (int value) {
			for (int i = 0; i < size; i++) {
				if (items[i] == value) return true;
			}
			return false;
		}

	public int get (int index) {
			if (index < 0 || index >= size) throw new IndexOutOfBoundsException("index " + index + " >= size " + size);
			return items[index];
		}

		public int size () {
			return size;
		}

		public void clear () {
			size = 0;
		}

		public int[] toArray () {
			int[] out = new int[size];
			System.arraycopy(items, 0, out, 0, size);
			return out;
		}
	}
}
