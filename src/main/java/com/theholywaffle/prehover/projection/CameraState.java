package com.theholywaffle.prehover.projection;

import lombok.Value;

/**
 * Camera as the GPU projection sees it: position in local units (z negative is up), pitch and yaw in radians,
 * the 3D zoom scale and the viewport.
 */
@Value
public class CameraState
{
	float x;
	float y;
	float z;
	float pitch;
	float yaw;
	int scale;
	int viewportX;
	int viewportY;
	int viewportWidth;
	int viewportHeight;

	public CameraState translate(double dx, double dy, double dz)
	{
		return new CameraState((float) (x + dx), (float) (y + dy), (float) (z + dz), pitch, yaw, scale,
			viewportX, viewportY, viewportWidth, viewportHeight);
	}

	/** Unit vector the camera looks along. */
	public double[] forward()
	{
		double cosPitch = Math.cos(pitch);
		return new double[]{-Math.sin(yaw) * cosPitch, Math.cos(yaw) * cosPitch, Math.sin(pitch)};
	}

	/** True when two states project every point to the same pixel, ignoring the camera position. */
	public boolean sameView(CameraState o)
	{
		return o != null && pitch == o.pitch && yaw == o.yaw && scale == o.scale && viewportX == o.viewportX
			&& viewportY == o.viewportY && viewportWidth == o.viewportWidth && viewportHeight == o.viewportHeight;
	}
}
