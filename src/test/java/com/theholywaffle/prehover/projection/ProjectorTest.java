package com.theholywaffle.prehover.projection;

import java.util.Random;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;

public class ProjectorTest
{
	private static final double[] FOCUS = {7104, 6848, -205};

	@Test
	public void focusProjectsToViewportCentre()
	{
		CameraState camera = Cameras.looking(FOCUS, 1.0f, 0.06f, 334, 1972);
		int[] p = Projector.project(camera, (float) FOCUS[0], (float) FOCUS[1], (float) FOCUS[2]);
		assertEquals(425, p[0], 1);
		assertEquals(308.5, p[1], 1);
	}

	@Test
	public void viewportOffsetShiftsEverything()
	{
		CameraState camera = Cameras.looking(FOCUS, 1.0f, 0.06f, 334, 1972);
		CameraState fixed = new CameraState(camera.getX(), camera.getY(), camera.getZ(), camera.getPitch(),
			camera.getYaw(), camera.getScale(), 4, 4, Cameras.VIEWPORT_WIDTH, Cameras.VIEWPORT_HEIGHT);
		int[] a = Projector.project(camera, 7300, 7000, -100);
		int[] b = Projector.project(fixed, 7300, 7000, -100);
		assertArrayEquals(new int[]{a[0] + 4, a[1] + 4}, b);
	}

	@Test
	public void pointsBehindTheCameraAreClipped()
	{
		CameraState camera = Cameras.looking(FOCUS, 1.0f, 0.06f, 334, 1972);
		double[] f = camera.forward();
		assertNull(Projector.project(camera, (float) (camera.getX() - 100 * f[0]), (float) (camera.getY() - 100 * f[1]),
			(float) (camera.getZ() - 100 * f[2])));
	}

	/** Against a pinhole camera built from basis vectors, in doubles. */
	@Test
	public void matchesPinholeCamera()
	{
		Random random = new Random(1);
		for (int i = 0; i < 1000; i++)
		{
			float pitch = (float) (0.4 + random.nextDouble() * 0.8);
			float yaw = (float) (random.nextDouble() * 2 * Math.PI);
			int scale = 300 + random.nextInt(1500);
			CameraState camera = Cameras.looking(FOCUS, pitch, yaw, scale, 1.25 * (600 + 3 * pitch / 0.0030679615));
			double[] fw = camera.forward();
			double[] right = {Math.cos(yaw), Math.sin(yaw), 0};
			// Screen y grows downwards; world z is negative up.
			double[] down = {right[1] * fw[2] - right[2] * fw[1], right[2] * fw[0] - right[0] * fw[2],
				right[0] * fw[1] - right[1] * fw[0]};

			float x = (float) (FOCUS[0] + random.nextGaussian() * 800);
			float y = (float) (FOCUS[1] + random.nextGaussian() * 800);
			float z = (float) (FOCUS[2] + random.nextGaussian() * 200);
			double rx = x - camera.getX();
			double ry = y - camera.getY();
			double rz = z - camera.getZ();
			double depth = rx * fw[0] + ry * fw[1] + rz * fw[2];
			int[] p = Projector.project(camera, x, y, z);
			if (depth < 60)
			{
				continue;
			}
			double sx = 425 + (rx * right[0] + ry * right[1] + rz * right[2]) * scale / depth;
			double sy = 308.5 + (rx * down[0] + ry * down[1] + rz * down[2]) * scale / depth;
			assertEquals(sx, p[0], 1.0);
			assertEquals(sy, p[1], 1.0);
		}
	}
}
