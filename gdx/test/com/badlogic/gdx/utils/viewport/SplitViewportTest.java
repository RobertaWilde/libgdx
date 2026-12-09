
package com.badlogic.gdx.utils.viewport;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.SplitViewport.SplitDirection;

public class SplitViewportTest {
	private Graphics previousGraphics;
	private GL20 previousGl;
	private List<int[]> viewportCalls;
	private int graphicsWidth;
	private int graphicsHeight;

	@Before
	public void setUp () {
		previousGraphics = Gdx.graphics;
		previousGl = Gdx.gl;
		graphicsWidth = 800;
		graphicsHeight = 600;
		viewportCalls = Collections.synchronizedList(new ArrayList<int[]>());

		Gdx.graphics = (Graphics)Proxy.newProxyInstance(getClass().getClassLoader(), new Class[] {Graphics.class},
			(proxy, method, args) -> graphicsValue(method, args));
		Gdx.gl = (GL20)Proxy.newProxyInstance(getClass().getClassLoader(), new Class[] {GL20.class},
			(proxy, method, args) -> glValue(method, args));
	}

	@After
	public void tearDown () {
		Gdx.graphics = previousGraphics;
		Gdx.gl = previousGl;
	}

	@Test
	public void horizontalLayoutsAreDisjoint () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.layout(1000, 600, true);

		assertEquals(new Rectangle(0, 0, 500, 600), split.getLayout(0));
		assertEquals(new Rectangle(500, 0, 500, 600), split.getLayout(1));
	}

	@Test
	public void verticalLayoutsAreDisjoint () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport(), SplitDirection.VERTICAL);
		split.layout(1000, 600, true);

		assertEquals(new Rectangle(0, 300, 1000, 300), split.getLayout(0));
		assertEquals(new Rectangle(0, 0, 1000, 300), split.getLayout(1));
	}

	@Test
	public void switchingDirectionAtRuntimeRepositionsBothViewports () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.update(800, 600, true);
		assertInside(split.getViewportBounds(0), split.getLayout(0));
		assertInside(split.getViewportBounds(1), split.getLayout(1));
		assertEquals(400, split.getViewportBounds(1).x, 0);

		split.setDirection(SplitDirection.VERTICAL);
		split.update(800, 600, true);
		assertInside(split.getViewportBounds(0), split.getLayout(0));
		assertInside(split.getViewportBounds(1), split.getLayout(1));
		assertEquals(300, split.getViewportBounds(0).y, 0);
		assertEquals(0, split.getViewportBounds(1).y, 0);
	}

	@Test
	public void actualViewportAndProjectionIncludeSlotOffset () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.update(800, 600, true);

		assertEquals(2, viewportCalls.size());
		assertArrayEquals(new int[] {0, 0, 400, 600}, viewportCalls.get(0));
		assertArrayEquals(new int[] {400, 0, 400, 600}, viewportCalls.get(1));
		assertEquals(400, split.getViewportBounds(1).x, 0);

		Viewport right = split.getViewport(1);
		Vector2 worldOrigin = right.project(new Vector2(0, 0));
		assertEquals(400, worldOrigin.x, 0.01f);

		split.apply(0);
		assertArrayEquals(new int[] {0, 0, 400, 600}, viewportCalls.get(viewportCalls.size() - 1));
		split.apply(1);
		assertArrayEquals(new int[] {400, 0, 400, 600}, viewportCalls.get(viewportCalls.size() - 1));
	}

	@Test
	public void zeroSizeAndExtremeAspectRatioRemainObservable () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.update(0, 0, true);
		assertEquals(new Rectangle(0, 0, 0, 0), split.getLayout(0));
		assertEquals(new Rectangle(0, 0, 0, 0), split.getLayout(1));
		assertTrue(split.getViewportBounds(0).width >= 0);
		assertTrue(split.getViewportBounds(1).height >= 0);

		split.update(1, 100000, true);
		assertEquals(new Rectangle(0, 0, 0, 100000), split.getLayout(0));
		assertEquals(new Rectangle(0, 0, 1, 100000), split.getLayout(1));
		assertTrue(split.getViewportBounds(0).x >= 0);
		assertTrue(split.getViewportBounds(1).x >= 0);
	}

	@Test
	public void splitAndViewportAnchorsAreClamped () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.setSplitAnchor(-10);
		assertEquals(0, split.getSplitAnchor(), 0);
		split.layout(100, 50, true);
		assertEquals(0, split.getLayout(0).width, 0);
		assertEquals(100, split.getLayout(1).width, 0);

		split.setSplitAnchor(10);
		assertEquals(1, split.getSplitAnchor(), 0);
		split.layout(100, 50, true);
		assertEquals(100, split.getLayout(0).width, 0);
		assertEquals(0, split.getLayout(1).width, 0);

		split.setAnchor(0, 5, -5);
		assertEquals(1, split.getViewportAnchorX(0), 0);
		assertEquals(0, split.getViewportAnchorY(0), 0);
		split.update(100, 50, true);
		assertEquals(new Rectangle(0, 0, 100, 50), split.getViewportBounds(0));
	}

	@Test
	public void alignAnchorsWork () {
		SplitViewport split = new SplitViewport(new FitViewport(100, 100, new NoFrustumCamera()),
			new FitViewport(100, 100, new NoFrustumCamera()));
		split.setViewportAnchor(0, Align.bottomLeft);
		split.update(800, 600, true);

		Rectangle leftSlot = split.getLayout(0);
		Rectangle leftBounds = split.getViewportBounds(0);
		assertEquals(leftSlot.x, leftBounds.x, 0);
		assertEquals(leftSlot.y, leftBounds.y, 0);
		assertInside(leftBounds, leftSlot);
	}

	@Test
	public void destroyAndDisposeAreSafeAndKeepLayoutObservable () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.update(800, 600, true);

		Rectangle rightBeforeDestroy = split.getLayout(1);
		split.destroyViewport(1);
		assertNull(split.getViewport(1));
		assertTrue(split.isViewportDestroyed(1));
		assertEquals(rightBeforeDestroy, split.getLayout(1));
		split.update(800, 600, true);
		assertEquals(rightBeforeDestroy, split.getLayout(1));

		split.dispose();
		assertTrue(split.isDisposed());
		split.update(1024, 768, true);
		split.apply(0);
		assertTrue(split.getLayout(0).width > 0);
	}

	@Test
	public void layoutCacheIsBoundedAcrossManySwitchesAndResizes () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		split.setLayoutCacheCapacity(8);
		for (int i = 0; i < 1000; i++) {
			split.setDirection(i % 2 == 0 ? SplitDirection.HORIZONTAL : SplitDirection.VERTICAL);
			split.layout(100 + i % 37, 50 + i % 23, true);
			assertTrue(split.getLayoutCacheSize() <= split.getLayoutCacheCapacity());
		}
		assertEquals(8, split.getLayoutCacheSize());

		split.clearLayoutCache();
		assertEquals(0, split.getLayoutCacheSize());
	}

	@Test
	public void oneHundredSwitchesWithResizeLeaveNoStaleLayout () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		for (int i = 0; i < 100; i++) {
			split.setDirection(i % 2 == 0 ? SplitDirection.VERTICAL : SplitDirection.HORIZONTAL);
			int width = 640 + i;
			int height = 480 + i * 3;
			split.update(width, height, true);
			assertViewportFitsSlot(split, 0);
			assertViewportFitsSlot(split, 1);
			assertDisjoint(split.getLayout(0), split.getLayout(1));
		}
	}

	@Test
	public void concurrentDirectionAndResizeChangesDoNotCorruptLayout () throws Exception {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		ExecutorService executor = Executors.newFixedThreadPool(4);
		CountDownLatch start = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();
		for (int thread = 0; thread < 4; thread++) {
			final int offset = thread;
			executor.execute( () -> {
				try {
					start.await();
					for (int i = 0; i < 100; i++) {
						split.setDirection((i + offset) % 2 == 0 ? SplitDirection.HORIZONTAL : SplitDirection.VERTICAL);
						split.update(320 + i + offset, 240 + i * 2, true);
						Rectangle out = new Rectangle();
						split.getLayout(0, out);
						assertTrue(out.x >= 0);
						assertTrue(out.y >= 0);
					}
				} catch (Throwable ex) {
					failure.compareAndSet(null, ex);
				}
			});
		}
		start.countDown();
		executor.shutdown();
		assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
		if (failure.get() != null) fail(failure.get().toString());
		assertViewportFitsSlot(split, 0);
		assertViewportFitsSlot(split, 1);
	}

	@Test
	public void stableFrameLayoutCostStaysWithinBudget () {
		SplitViewport split = new SplitViewport(screenViewport(), screenViewport());
		Viewport manualFirst = screenViewport();
		Viewport manualSecond = screenViewport();

		for (int i = 0; i < 20000; i++) {
			manualFirst.setScreenOffset(0, 0);
			manualFirst.update(400, 600, true);
			manualSecond.setScreenOffset(400, 0);
			manualSecond.update(400, 600, true);
			split.update(800, 600, true);
		}

		int iterations = 100000;
		long manualNanos = Long.MAX_VALUE;
		long splitNanos = Long.MAX_VALUE;
		for (int round = 0; round < 5; round++) {
			long start = System.nanoTime();
			for (int i = 0; i < iterations; i++) {
				manualFirst.setScreenOffset(0, 0);
				manualFirst.update(400, 600, true);
				manualSecond.setScreenOffset(400, 0);
				manualSecond.update(400, 600, true);
			}
			manualNanos = Math.min(manualNanos, System.nanoTime() - start);

			start = System.nanoTime();
			for (int i = 0; i < iterations; i++)
				split.update(800, 600, true);
			splitNanos = Math.min(splitNanos, System.nanoTime() - start);
		}
		assertTrue("Split layout must stay within 1.1x of two direct viewport updates", splitNanos <= manualNanos * 1.1);
	}

	private void assertViewportFitsSlot (SplitViewport split, int player) {
		assertInside(split.getViewportBounds(player), split.getLayout(player));
	}

	private static void assertInside (Rectangle inner, Rectangle outer) {
		assertTrue("inner.x=" + inner.x + " outer.x=" + outer.x, inner.x >= outer.x);
		assertTrue("inner.y=" + inner.y + " outer.y=" + outer.y, inner.y >= outer.y);
		assertTrue("inner.right=" + (inner.x + inner.width) + " outer.right=" + (outer.x + outer.width),
			inner.x + inner.width <= outer.x + outer.width);
		assertTrue("inner.top=" + (inner.y + inner.height) + " outer.top=" + (outer.y + outer.height),
			inner.y + inner.height <= outer.y + outer.height);
	}

	private static void assertDisjoint (Rectangle first, Rectangle second) {
		boolean separateX = first.x + first.width <= second.x || second.x + second.width <= first.x;
		boolean separateY = first.y + first.height <= second.y || second.y + second.height <= first.y;
		assertTrue("Layouts overlap: " + first + ", " + second, separateX || separateY);
	}

	private static ScreenViewport screenViewport () {
		return new ScreenViewport(new NoFrustumCamera());
	}

	/** Avoids the native frustum/projection code that is unavailable in these headless unit tests. */
	private static class NoFrustumCamera extends OrthographicCamera {
		@Override
		public void update () {
			update(false);
		}

		@Override
		public void update (boolean updateFrustum) {
			super.update(false);
		}

		@Override
		public Vector3 project (Vector3 worldCoords, float viewportX, float viewportY, float viewportWidth, float viewportHeight) {
			worldCoords.x = viewportX;
			worldCoords.y = viewportY;
			worldCoords.z = 0;
			return worldCoords;
		}
	}

	private Object graphicsValue (Method method, Object[] args) {
		switch (method.getName()) {
		case "getWidth":
			return graphicsWidth;
		case "getHeight":
			return graphicsHeight;
		case "getBackBufferWidth":
			return graphicsWidth;
		case "getBackBufferHeight":
			return graphicsHeight;
		default:
			return defaultValue(method.getReturnType());
		}
	}

	private Object glValue (Method method, Object[] args) {
		switch (method.getName()) {
		case "glViewport":
			viewportCalls.add(new int[] {(Integer)args[0], (Integer)args[1], (Integer)args[2], (Integer)args[3]});
			break;
		default:
			break;
		}
		return defaultValue(method.getReturnType());
	}

	private static Object defaultValue (Class<?> returnType) {
		if (returnType == boolean.class) return false;
		if (returnType == byte.class) return (byte)0;
		if (returnType == short.class) return (short)0;
		if (returnType == int.class) return 0;
		if (returnType == long.class) return 0L;
		if (returnType == float.class) return 0f;
		if (returnType == double.class) return 0d;
		if (returnType == char.class) return (char)0;
		return null;
	}
}
