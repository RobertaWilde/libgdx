
package com.badlogic.gdx.graphics;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import com.badlogic.gdx.math.Matrix4;

public class PerspectiveCameraTest {
	@Test
	public void updateAtLargePositionPreservesViewRotation () {
		PerspectiveCamera camera = new PerspectiveCamera();
		camera.fieldOfView = 67f;
		camera.viewportWidth = 1920f;
		camera.viewportHeight = 1080f;
		camera.position.set(1e8f, -2e8f, 3e8f);
		camera.direction.set(0, 0, -1);
		camera.up.set(0, 1, 0);
		camera.update(false);

		Matrix4 expected = new Matrix4().setToLookAt(camera.direction, camera.up);
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				int index = j * 4 + i;
				assertEquals("view[" + i + "][" + j + "]", expected.val[index], camera.view.val[index], 1e-6f);
			}
		}
	}
}
