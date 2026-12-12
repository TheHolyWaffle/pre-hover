package com.theholywaffle.prehover.projection;

import net.runelite.api.Perspective;

/** Our copy of the GPU branch of {@code Perspective.modelToCanvas}, so it can run on a camera that isn't live. */
public final class Projector
{
	/** Marks a vertex behind the near plane, as {@code Perspective} does. */
	public static final int CLIPPED = Integer.MIN_VALUE;
	private static final float NEAR = 50f;

	private Projector()
	{
	}

	/**
	 * Projects {@code count} model vertices rotated by {@code orientation} (0-2047) and placed at
	 * ({@code centerX}, {@code centerY}, {@code centerZ}). {@code z3d} is height, negative up.
	 */
	public static void project(CameraState camera, int count, int centerX, int centerY, int centerZ, int orientation,
		float[] x3d, float[] y3d, float[] z3d, int[] x2d, int[] y2d)
	{
		float pitchSin = (float) Math.sin(camera.getPitch());
		float pitchCos = (float) Math.cos(camera.getPitch());
		float yawSin = (float) Math.sin(camera.getYaw());
		float yawCos = (float) Math.cos(camera.getYaw());
		float rotateSin = Perspective.SINE[orientation] / 65536.0f;
		float rotateCos = Perspective.COSINE[orientation] / 65536.0f;
		float cx = centerX - camera.getX();
		float cy = centerY - camera.getY();
		float cz = centerZ - camera.getZ();
		float middleX = camera.getViewportWidth() / 2f;
		float middleY = camera.getViewportHeight() / 2f;
		float offsetX = camera.getViewportX();
		float offsetY = camera.getViewportY();
		float zoom = camera.getScale();

		for (int i = 0; i < count; i++)
		{
			float x = x3d[i];
			float y = y3d[i];
			float z = z3d[i];
			if (orientation != 0)
			{
				float x0 = x;
				x = x0 * rotateCos + y * rotateSin;
				y = y * rotateCos - x0 * rotateSin;
			}
			x += cx;
			y += cy;
			z += cz;

			float x1 = x * yawCos + y * yawSin;
			float y1 = y * yawCos - x * yawSin;
			float y2 = z * pitchCos - y1 * pitchSin;
			float z1 = y1 * pitchCos + z * pitchSin;
			if (z1 < NEAR)
			{
				x2d[i] = CLIPPED;
				y2d[i] = CLIPPED;
			}
			else
			{
				x2d[i] = Math.round((middleX + x1 * zoom / z1) + offsetX);
				y2d[i] = Math.round((middleY + y2 * zoom / z1) + offsetY);
			}
		}
	}

	/**
	 * Which way a point in local space is from the middle of the view, as screen x and y (not normalised), whether it's
	 * in front of the camera or behind it.
	 */
	public static double[] direction(CameraState camera, float x, float y, float z)
	{
		double dx = x - camera.getX();
		double dy = y - camera.getY();
		double dz = z - camera.getZ();
		double yawSin = Math.sin(camera.getYaw());
		double yawCos = Math.cos(camera.getYaw());
		double x1 = dx * yawCos + dy * yawSin;
		double y1 = dy * yawCos - dx * yawSin;
		return new double[]{x1, dz * Math.cos(camera.getPitch()) - y1 * Math.sin(camera.getPitch())};
	}

	/** One point in local space; null when it's behind the camera. */
	public static int[] project(CameraState camera, float x, float y, float z)
	{
		int[] sx = new int[1];
		int[] sy = new int[1];
		project(camera, 1, 0, 0, 0, 0, new float[]{x}, new float[]{y}, new float[]{z}, sx, sy);
		return sx[0] == CLIPPED ? null : new int[]{sx[0], sy[0]};
	}
}
