
package com.badlogic.gdx.graphics.g3d.shaders;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;

public class DefaultShaderTest {
	private static final int WIDTH = 1920;
	private static final int HEIGHT = 1080;
	private static final float PIXEL_EPSILON = 0.5f;

	@Test
	public void farCoordinatesPreserveSubpixelAnimation () {
		PerspectiveCamera camera = camera(1e6f, 2e6f, 3e6f);

		Matrix4 farTransform = new Matrix4();
		DefaultShader.Setters.calculateProjViewWorldTrans(farTransform, new Matrix4(), new Matrix4(), camera,
			new Matrix4().setToTranslation(camera.position.x, camera.position.y, camera.position.z - 5f));

		PerspectiveCamera referenceCamera = camera(0f, 0f, 0f);
		Matrix4 referenceTransform = new Matrix4();
		DefaultShader.Setters.calculateProjViewWorldTrans(referenceTransform, new Matrix4(), new Matrix4(), referenceCamera,
			new Matrix4().setToTranslation(0f, 0f, -5f));

		float[] animatedVertexA = {0.01f, 0f, 0f, 1f};
		float[] animatedVertexB = {-0.01f, 0f, 0f, 1f};
		float[] farClipA = new float[4];
		float[] farClipB = new float[4];
		float[] referenceClipA = new float[4];
		float[] referenceClipB = new float[4];
		mulVec(farTransform, animatedVertexA, farClipA);
		mulVec(farTransform, animatedVertexB, farClipB);
		mulVec(referenceTransform, animatedVertexA, referenceClipA);
		mulVec(referenceTransform, animatedVertexB, referenceClipB);

		assertTrue("far animation collapsed", Math.abs(screenX(farClipA) - screenX(farClipB)) > 1f);
		assertTrue("far animation differs from origin", Math.abs(screenX(farClipA) - screenX(referenceClipA)) <= PIXEL_EPSILON);
		assertTrue("far animation differs from origin", Math.abs(screenX(farClipB) - screenX(referenceClipB)) <= PIXEL_EPSILON);
	}

	@Test
	public void followingCameraDoesNotJumpOverOneHour () {
		PerspectiveCamera camera = camera(1e6f, 2e6f, 3e6f);
		Matrix4 transform = new Matrix4();
		Matrix4 viewScratch = new Matrix4();
		Matrix4 worldScratch = new Matrix4();
		Matrix4 world = new Matrix4();
		float[] vertex = {0.01f, 0f, 0f, 1f};
		float[] clip = new float[4];
		float previousX = 0f;
		float previousY = 0f;
		float maxDelta = 0f;

		for (int frame = 0; frame <= 60 * 60 * 60; frame++) {
			if (frame > 0) camera.position.x += 1f / 60f;
			camera.update(false);
			world.setToTranslation(camera.position.x, camera.position.y, camera.position.z - 5f);
			DefaultShader.Setters.calculateProjViewWorldTrans(transform, viewScratch, worldScratch, camera, world);
			mulVec(transform, vertex, clip);
			float x = screenX(clip);
			float y = screenY(clip);
			if (frame > 0) maxDelta = Math.max(maxDelta,
				(float)Math.sqrt((x - previousX) * (x - previousX) + (y - previousY) * (y - previousY)));
			previousX = x;
			previousY = y;
		}

		assertTrue("visual jump: " + maxDelta + "px", maxDelta <= PIXEL_EPSILON);
	}

	private static PerspectiveCamera camera (float x, float y, float z) {
		PerspectiveCamera camera = new PerspectiveCamera();
		camera.fieldOfView = 67f;
		camera.viewportWidth = WIDTH;
		camera.viewportHeight = HEIGHT;
		camera.position.set(x, y, z);
		camera.direction.set(0, 0, -1);
		camera.up.set(0, 1, 0);
		camera.near = 0.1f;
		camera.far = 100f;
		camera.update(false);
		return camera;
	}

	private static void mulVec (Matrix4 matrix, float[] vector, float[] out) {
		float[] m = matrix.val;
		for (int row = 0; row < 4; row++) {
			out[row] = m[row] * vector[0] + m[4 + row] * vector[1] + m[8 + row] * vector[2] + m[12 + row] * vector[3];
		}
	}

	private static float screenX (float[] clip) {
		return WIDTH * (clip[0] / clip[3] + 1f) / 2f;
	}

	private static float screenY (float[] clip) {
		return HEIGHT * (clip[1] / clip[3] + 1f) / 2f;
	}
}
