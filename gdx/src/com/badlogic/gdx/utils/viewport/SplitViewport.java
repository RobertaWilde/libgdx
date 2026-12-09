/*******************************************************************************
 * Copyright 2011 See AUTHORS file.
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

package com.badlogic.gdx.utils.viewport;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.Null;

/** Lays out two {@link Viewport viewports} for local split-screen play. Each viewport is given a disjoint screen region and its
 * camera, projection and screen coordinates are relative to that region. This prevents UI rendered by one player's stage from
 * appearing in the other player's half of the screen.
 * <p>
 * After {@link #update(int, int, boolean)} or {@link #layout(int, int, boolean)}, call {@link #apply(int)} before drawing each
 * player's stage:
 * 
 * <pre>
 * splitViewport.update(width, height, true);
 * splitViewport.apply(0);
 * playerOneStage.draw();
 * splitViewport.apply(1);
 * playerTwoStage.draw();
 * </pre>
 * 
 * Player zero is the left viewport in {@link SplitDirection#HORIZONTAL} mode and the top viewport in
 * {@link SplitDirection#VERTICAL} mode. {@link #update(int, int, boolean)} may be called from a single UI/render thread; layout
 * state is guarded against concurrent mutation, but child viewports still follow the normal single-threaded libGDX rendering
 * rules.
 * @author libgdx */
public class SplitViewport implements Disposable {
	public static final int PLAYER_ONE = 0;
	public static final int PLAYER_TWO = 1;
	public static final int VIEWPORT_COUNT = 2;

	public enum SplitDirection {
		/** Divides the screen into left and right halves. */
		HORIZONTAL,
		/** Divides the screen into top and bottom halves. */
		VERTICAL;

		public static final SplitDirection LEFT_RIGHT = HORIZONTAL;
		public static final SplitDirection TOP_BOTTOM = VERTICAL;
	}

	private static final int DEFAULT_LAYOUT_CACHE_CAPACITY = 8;
	private static final float DEFAULT_SPLIT_POSITION = 0.5f;
	private static final float DEFAULT_ANCHOR = 0.5f;

	private final Viewport[] viewports = new Viewport[VIEWPORT_COUNT];
	private final boolean[] viewportDestroyed = new boolean[VIEWPORT_COUNT];
	private final Rectangle[] slots = {new Rectangle(), new Rectangle()};
	private final Rectangle[] viewportBounds = {new Rectangle(), new Rectangle()};
	private final boolean[] viewportBoundsDirty = new boolean[VIEWPORT_COUNT];
	private final float[] anchorX = {DEFAULT_ANCHOR, DEFAULT_ANCHOR};
	private final float[] anchorY = {DEFAULT_ANCHOR, DEFAULT_ANCHOR};

	private LayoutEntry[] layoutCache;
	private int layoutCacheSize;
	private int layoutCacheCursor;
	private int layoutCacheCapacity = DEFAULT_LAYOUT_CACHE_CAPACITY;
	private @Null LayoutEntry lastLayoutEntry;
	private long layoutCacheHits;
	private long layoutCacheMisses;

	private SplitDirection direction = SplitDirection.HORIZONTAL;
	private float splitPosition = DEFAULT_SPLIT_POSITION;
	private int screenWidth;
	private int screenHeight;
	private boolean laidOut;
	private boolean viewportDirty = true;
	private int appliedWidth = -1;
	private int appliedHeight = -1;
	private SplitDirection appliedDirection;
	private float appliedSplitPosition;
	private boolean appliedCenterCamera;
	private boolean disposed;
	private @Null RuntimeException lastLayoutError;

	/** Creates a horizontal split using two {@link ScreenViewport} instances. */
	public SplitViewport () {
		this(new ScreenViewport(), new ScreenViewport());
	}

	/** Creates a horizontal split using the supplied viewports. The viewports are not owned by this component and are not disposed
	 * by {@link #dispose()}. */
	public SplitViewport (@Null Viewport playerOne, @Null Viewport playerTwo) {
		this(playerOne, playerTwo, SplitDirection.HORIZONTAL);
	}

	public SplitViewport (@Null Viewport playerOne, @Null Viewport playerTwo, SplitDirection direction) {
		viewports[PLAYER_ONE] = playerOne;
		viewports[PLAYER_TWO] = playerTwo;
		setDirection(direction);
		layoutCache = new LayoutEntry[layoutCacheCapacity];
	}

	public SplitViewport (@Null Viewport playerOne, @Null Viewport playerTwo, boolean horizontal) {
		this(playerOne, playerTwo, horizontal ? SplitDirection.HORIZONTAL : SplitDirection.VERTICAL);
	}

	/** Creates a horizontal split with two independently centered {@link FitViewport} instances. */
	public SplitViewport (float worldWidth, float worldHeight) {
		this(worldWidth, worldHeight, SplitDirection.HORIZONTAL);
	}

	/** Creates a split with two independently centered {@link FitViewport} instances. */
	public SplitViewport (float worldWidth, float worldHeight, SplitDirection direction) {
		this(new FitViewport(worldWidth, worldHeight), new FitViewport(worldWidth, worldHeight), direction);
	}

	public SplitViewport (float worldWidth, float worldHeight, boolean horizontal) {
		this(worldWidth, worldHeight, horizontal ? SplitDirection.HORIZONTAL : SplitDirection.VERTICAL);
	}

	/** Updates both viewports and applies their screen regions. This is normally called from the application's resize method.
	 * Calling it more than once with the same arguments reuses the cached slot calculation. */
	public synchronized void update (int screenWidth, int screenHeight, boolean centerCamera) {
		updateLayout(screenWidth, screenHeight);
		if (disposed) return;
		if (!viewportDirty && appliedWidth == this.screenWidth && appliedHeight == this.screenHeight
			&& appliedDirection == direction && appliedSplitPosition == splitPosition && appliedCenterCamera == centerCamera) return;
		boolean hasGraphics = Gdx.graphics != null && Gdx.gl != null;
		updateViewportBounds(PLAYER_ONE, centerCamera, hasGraphics);
		updateViewportBounds(PLAYER_TWO, centerCamera, hasGraphics);
		appliedWidth = this.screenWidth;
		appliedHeight = this.screenHeight;
		appliedDirection = direction;
		appliedSplitPosition = splitPosition;
		appliedCenterCamera = centerCamera;
		viewportDirty = false;
	}

	/** Calls {@link #update(int, int, boolean)} with false. */
	public void update (int screenWidth, int screenHeight) {
		update(screenWidth, screenHeight, false);
	}

	/** Calculates and caches the two screen regions without touching either child viewport or OpenGL state. The result can be read
	 * with {@link #getLayout(int, Rectangle)}. This method is useful for UI layout and for tests that do not have a graphics
	 * backend. */
	public synchronized void layout (int screenWidth, int screenHeight, boolean centerCamera) {
		updateLayout(screenWidth, screenHeight);
	}

	public synchronized void resize (int screenWidth, int screenHeight, boolean centerCamera) {
		update(screenWidth, screenHeight, centerCamera);
	}

	/** Sets the direction and updates both viewports in one call. */
	public synchronized void update (int screenWidth, int screenHeight, SplitDirection direction, boolean centerCamera) {
		setDirection(direction);
		update(screenWidth, screenHeight, centerCamera);
	}

	/** Makes the selected player's viewport active for drawing. */
	public synchronized void apply (int player) {
		apply(player, false);
	}

	/** Makes the selected player's viewport active for drawing.
	 * @param centerCamera If true, the player's camera is recentered in its own world. */
	public synchronized void apply (int player, boolean centerCamera) {
		Viewport viewport = getUsableViewport(player);
		if (viewport == null) return;
		viewport.apply(centerCamera);
	}

	public synchronized @Null Viewport getViewport (int player) {
		checkPlayer(player);
		return viewports[player];
	}

	/** Replaces one player's viewport. Pass null to detach it. */
	public synchronized void setViewport (int player, @Null Viewport viewport) {
		checkPlayer(player);
		viewports[player] = viewport;
		viewportDestroyed[player] = false;
		viewportBounds[player].set(0, 0, 0, 0);
		viewportBoundsDirty[player] = false;
		viewportDirty = true;
	}

	public synchronized @Null Viewport getPlayerViewport (int player) {
		return getViewport(player);
	}

	public synchronized @Null Viewport getLeftViewport () {
		return direction == SplitDirection.HORIZONTAL ? viewports[PLAYER_ONE] : null;
	}

	public synchronized @Null Viewport getRightViewport () {
		return direction == SplitDirection.HORIZONTAL ? viewports[PLAYER_TWO] : null;
	}

	public synchronized @Null Viewport getTopViewport () {
		return direction == SplitDirection.VERTICAL ? viewports[PLAYER_ONE] : null;
	}

	public synchronized @Null Viewport getBottomViewport () {
		return direction == SplitDirection.VERTICAL ? viewports[PLAYER_TWO] : null;
	}

	public synchronized void setDirection (SplitDirection direction) {
		if (direction == null) throw new IllegalArgumentException("direction cannot be null.");
		if (this.direction == direction) return;
		this.direction = direction;
		viewportDirty = true;
	}

	public synchronized SplitDirection getDirection () {
		return direction;
	}

	public void setHorizontalSplit (boolean horizontal) {
		setDirection(horizontal ? SplitDirection.HORIZONTAL : SplitDirection.VERTICAL);
	}

	public void setVerticalSplit (boolean vertical) {
		setDirection(vertical ? SplitDirection.VERTICAL : SplitDirection.HORIZONTAL);
	}

	public void setVertical (boolean vertical) {
		setVerticalSplit(vertical);
	}

	public synchronized boolean isHorizontalSplit () {
		return direction == SplitDirection.HORIZONTAL;
	}

	public boolean isVertical () {
		return !isHorizontalSplit();
	}

	/** Sets the fraction of the screen occupied by player zero. Values outside 0..1 and NaN are clamped. */
	public synchronized void setSplitPosition (float splitPosition) {
		float clamped = clamp(splitPosition, DEFAULT_SPLIT_POSITION);
		if (this.splitPosition == clamped) return;
		this.splitPosition = clamped;
		viewportDirty = true;
	}

	/** Alias for {@link #setSplitPosition(float)}. */
	public void setSplitAnchor (float splitAnchor) {
		setSplitPosition(splitAnchor);
	}

	public synchronized float getSplitPosition () {
		return splitPosition;
	}

	public float getSplitAnchor () {
		return getSplitPosition();
	}

	/** Selects where a viewport is placed inside its slot when its aspect ratio leaves unused space. Anchor values are normalized:
	 * 0 is left/bottom, 1 is right/top and 0.5 is centered. Out-of-range and NaN values are clamped. */
	public synchronized void setViewportAnchor (int player, float anchorX, float anchorY) {
		checkPlayer(player);
		this.anchorX[player] = clamp(anchorX, DEFAULT_ANCHOR);
		this.anchorY[player] = clamp(anchorY, DEFAULT_ANCHOR);
		viewportDirty = true;
	}

	/** Alias for {@link #setViewportAnchor(int, float, float)}. */
	public void setAnchor (int player, float anchorX, float anchorY) {
		setViewportAnchor(player, anchorX, anchorY);
	}

	/** Sets a viewport anchor using {@link Align} flags. */
	public synchronized void setViewportAnchor (int player, int align) {
		float x = Align.isLeft(align) ? 0 : Align.isRight(align) ? 1 : DEFAULT_ANCHOR;
		float y = Align.isBottom(align) ? 0 : Align.isTop(align) ? 1 : DEFAULT_ANCHOR;
		setViewportAnchor(player, x, y);
	}

	public void setAnchor (int player, int align) {
		setViewportAnchor(player, align);
	}

	public synchronized float getViewportAnchorX (int player) {
		checkPlayer(player);
		return anchorX[player];
	}

	public synchronized float getViewportAnchorY (int player) {
		checkPlayer(player);
		return anchorY[player];
	}

	/** Copies the calculated slot for a player into {@code out}. The slot is available even after {@link #dispose()}. */
	public synchronized Rectangle getLayout (int player, Rectangle out) {
		checkPlayer(player);
		if (out == null) throw new IllegalArgumentException("out cannot be null.");
		out.set(slots[player]);
		return out;
	}

	/** @return A new rectangle containing the calculated slot for a player. Use {@link #getLayout(int, Rectangle)} to avoid
	 *         allocation. */
	public Rectangle getLayout (int player) {
		return getLayout(player, new Rectangle());
	}

	/** Copies the actual screen bounds of a player's viewport into {@code out}. If the viewport is missing, destroyed or too small
	 * to apply, the slot bounds are returned so layout remains observable. */
	public synchronized Rectangle getViewportBounds (int player, Rectangle out) {
		checkPlayer(player);
		if (out == null) throw new IllegalArgumentException("out cannot be null.");
		if (viewportBoundsDirty[player]) {
			Viewport viewport = getUsableViewport(player);
			if (viewport != null) {
				viewportBounds[player].set(viewport.getScreenX(), viewport.getScreenY(), viewport.getScreenWidth(),
					viewport.getScreenHeight());
			} else {
				viewportBounds[player].set(slots[player]);
			}
			viewportBoundsDirty[player] = false;
		}
		out.set(viewportBounds[player]);
		return out;
	}

	public Rectangle getViewportBounds (int player) {
		return getViewportBounds(player, new Rectangle());
	}

	public synchronized Rectangle getBounds (int player, Rectangle out) {
		return getViewportBounds(player, out);
	}

	public synchronized int getScreenWidth () {
		return screenWidth;
	}

	public synchronized int getScreenHeight () {
		return screenHeight;
	}

	public synchronized boolean isLaidOut () {
		return laidOut;
	}

	/** Removes a player's viewport and, if it is {@link Disposable}, disposes it. Subsequent layout and apply calls are safe and
	 * the last slot remains observable through {@link #getLayout(int, Rectangle)}. */
	public synchronized void destroyViewport (int player) {
		checkPlayer(player);
		Viewport viewport = viewports[player];
		if (viewport != null) {
			if (viewport instanceof Disposable) ((Disposable)viewport).dispose();
			viewports[player] = null;
		}
		viewportDestroyed[player] = true;
		viewportBounds[player].set(slots[player]);
		viewportBoundsDirty[player] = false;
		viewportDirty = true;
	}

	public synchronized boolean isViewportDestroyed (int player) {
		checkPlayer(player);
		return viewportDestroyed[player];
	}

	public synchronized void setLayoutCacheCapacity (int capacity) {
		if (capacity < 1) throw new IllegalArgumentException("capacity must be >= 1.");
		if (capacity == layoutCacheCapacity) return;
		layoutCacheCapacity = capacity;
		layoutCache = new LayoutEntry[capacity];
		layoutCacheSize = 0;
		layoutCacheCursor = 0;
		lastLayoutEntry = null;
	}

	public synchronized int getLayoutCacheCapacity () {
		return layoutCacheCapacity;
	}

	public synchronized int getLayoutCacheSize () {
		return layoutCacheSize;
	}

	public int getCacheCapacity () {
		return getLayoutCacheCapacity();
	}

	public int getCacheSize () {
		return getLayoutCacheSize();
	}

	public synchronized long getLayoutCacheHits () {
		return layoutCacheHits;
	}

	public synchronized long getLayoutCacheMisses () {
		return layoutCacheMisses;
	}

	public synchronized void clearLayoutCache () {
		for (int i = 0; i < layoutCacheSize; i++)
			layoutCache[i] = null;
		layoutCacheSize = 0;
		layoutCacheCursor = 0;
		lastLayoutEntry = null;
	}

	/** Forces child viewports to be updated on the next {@link #update(int, int, boolean)} call. Use this if a child viewport was
	 * changed outside this component, for example by constructing a {@link com.badlogic.gdx.scenes.scene2d.Stage} around it. */
	public synchronized void invalidateViewports () {
		viewportDirty = true;
	}

	public synchronized @Null RuntimeException getLastLayoutError () {
		return lastLayoutError;
	}

	public synchronized boolean isDisposed () {
		return disposed;
	}

	/** Releases references to both viewports. Viewports that implement {@link Disposable} are not disposed here, because ownership
	 * belongs to the caller; use {@link #destroyViewport(int)} when the component should dispose one. */
	@Override
	public synchronized void dispose () {
		disposed = true;
		viewports[PLAYER_ONE] = null;
		viewports[PLAYER_TWO] = null;
		viewportDestroyed[PLAYER_ONE] = true;
		viewportDestroyed[PLAYER_TWO] = true;
		viewportBounds[PLAYER_ONE].set(slots[PLAYER_ONE]);
		viewportBounds[PLAYER_TWO].set(slots[PLAYER_TWO]);
		viewportBoundsDirty[PLAYER_ONE] = false;
		viewportBoundsDirty[PLAYER_TWO] = false;
		clearLayoutCache();
	}

	private void updateLayout (int screenWidth, int screenHeight) {
		int width = Math.max(0, screenWidth);
		int height = Math.max(0, screenHeight);
		this.screenWidth = width;
		this.screenHeight = height;
		laidOut = true;

		LayoutEntry entry = lastLayoutEntry;
		boolean countedHit = false;
		if (entry != null && entry.width == width && entry.height == height && entry.direction == direction
			&& entry.splitPosition == splitPosition) {
			layoutCacheHits++;
			countedHit = true;
		} else {
			entry = findLayoutEntry(width, height);
		}
		if (entry == null) {
			int split = (int)((double)width * splitPosition);
			if (split < 0) split = 0;
			if (split > width) split = width;

			if (direction == SplitDirection.HORIZONTAL) {
				entry = addLayoutEntry(width, height);
				entry.playerOne.set(0, 0, split, height);
				entry.playerTwo.set(split, 0, width - split, height);
			} else {
				int topHeight = (int)((double)height * splitPosition);
				if (topHeight < 0) topHeight = 0;
				if (topHeight > height) topHeight = height;
				entry = addLayoutEntry(width, height);
				entry.playerOne.set(0, height - topHeight, width, topHeight);
				entry.playerTwo.set(0, 0, width, height - topHeight);
			}
		} else if (!countedHit) {
			layoutCacheHits++;
		}
		lastLayoutEntry = entry;
		slots[PLAYER_ONE].set(entry.playerOne);
		slots[PLAYER_TWO].set(entry.playerTwo);
	}

	private void updateViewportBounds (int player, boolean centerCamera, boolean hasGraphics) {
		Rectangle slot = slots[player];
		viewportBoundsDirty[player] = true;
		if (slot.width <= 0 || slot.height <= 0) {
			viewportBounds[player].set(slot);
			viewportBoundsDirty[player] = false;
			Viewport viewport = getUsableViewport(player);
			if (viewport != null) {
				viewport.setScreenOffset(slot.x == 0 ? 0 : (int)slot.x, slot.y == 0 ? 0 : (int)slot.y);
				viewport.setScreenBounds(0, 0, 0, 0);
			}
			return;
		}

		Viewport viewport = getUsableViewport(player);
		if (viewport == null) {
			viewportBounds[player].set(slot);
			viewportBoundsDirty[player] = false;
			return;
		}

		viewport.setScreenOffset((int)slot.x, (int)slot.y);
		boolean appliedDirectly = false;
		try {
			if (hasGraphics) {
				viewport.update((int)slot.width, (int)slot.height, centerCamera);
				appliedDirectly = true;
			} else {
				// Headless layout still needs meaningful, bounded screen coordinates.
				viewport.setScreenBounds(0, 0, (int)slot.width, (int)slot.height);
			}
		} catch (RuntimeException ex) {
			lastLayoutError = ex;
			viewport.setScreenBounds(0, 0, (int)slot.width, (int)slot.height);
		}

		if (anchorX[player] != DEFAULT_ANCHOR || anchorY[player] != DEFAULT_ANCHOR) {
			int freeX = (int)slot.width - viewport.getScreenWidth();
			int freeY = (int)slot.height - viewport.getScreenHeight();
			int targetX = (int)Math.round(freeX * anchorX[player]);
			int targetY = (int)Math.round(freeY * anchorY[player]);
			int currentX = viewport.getScreenX() - (int)slot.x;
			int currentY = viewport.getScreenY() - (int)slot.y;
			if (targetX != currentX || targetY != currentY) {
				viewport.setScreenPosition(targetX, targetY);
				if (appliedDirectly) {
					try {
						viewport.apply(false);
					} catch (RuntimeException ex) {
						lastLayoutError = ex;
					}
				}
			}
		}

	}

	private @Null LayoutEntry findLayoutEntry (int width, int height) {
		for (int i = 0; i < layoutCacheSize; i++) {
			LayoutEntry entry = layoutCache[i];
			if (entry.width == width && entry.height == height && entry.direction == direction
				&& entry.splitPosition == splitPosition) return entry;
		}
		return null;
	}

	private LayoutEntry addLayoutEntry (int width, int height) {
		layoutCacheMisses++;
		int index;
		if (layoutCacheSize < layoutCacheCapacity) {
			index = layoutCacheSize++;
			if (layoutCache[index] == null) layoutCache[index] = new LayoutEntry();
		} else {
			index = layoutCacheCursor;
			layoutCacheCursor = (layoutCacheCursor + 1) % layoutCacheCapacity;
		}
		LayoutEntry entry = layoutCache[index];
		entry.width = width;
		entry.height = height;
		entry.direction = direction;
		entry.splitPosition = splitPosition;
		return entry;
	}

	private @Null Viewport getUsableViewport (int player) {
		if (disposed || viewportDestroyed[player]) return null;
		return viewports[player];
	}

	private static float clamp (float value, float fallback) {
		if (Float.isNaN(value)) return fallback;
		if (value < 0) return 0;
		if (value > 1) return 1;
		return value;
	}

	private static void checkPlayer (int player) {
		if (player < 0 || player >= VIEWPORT_COUNT) throw new IllegalArgumentException("player must be 0 or 1: " + player);
	}

	private static final class LayoutEntry {
		int width, height;
		SplitDirection direction;
		float splitPosition;
		final Rectangle playerOne = new Rectangle();
		final Rectangle playerTwo = new Rectangle();
	}
}
