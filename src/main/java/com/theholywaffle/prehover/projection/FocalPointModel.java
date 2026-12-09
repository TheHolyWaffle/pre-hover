package com.theholywaffle.prehover.projection;

import lombok.Value;
import net.runelite.api.Perspective;

/**
 * Where the camera orbits. It looks at a focal point {@code distance} along its axis, and that point sits
 * {@code followHeight} above the ground under the player. Moving the player moves the focal point; yaw, pitch and
 * zoom stay. So the view from another tile is today's camera translated by {@code focus(L) - focus(now)}.
 * <p>
 * Measured: {@code distance = distanceScale * (600 + 3 * pitch)} with pitch in 2048ths of a turn and
 * {@code followHeight = followBase + 36 * ln(scale)}.
 */
@Value
public class FocalPointModel
{
	public static final double DEFAULT_DISTANCE_SCALE = 1.25;
	public static final double DEFAULT_FOLLOW_BASE = 0;
	public static final double FOLLOW_PER_LN_SCALE = 36.0;
	private static final double DISTANCE_BASE = 600;
	private static final double DISTANCE_PER_PITCH_UNIT = 3;

	public static final FocalPointModel DEFAULT = new FocalPointModel(DEFAULT_DISTANCE_SCALE, DEFAULT_FOLLOW_BASE);

	double distanceScale;
	double followBase;

	public static double distanceFactor(float pitch)
	{
		return DISTANCE_BASE + DISTANCE_PER_PITCH_UNIT * pitch / Perspective.UNIT;
	}

	public static double followFactor(int scale)
	{
		return FOLLOW_PER_LN_SCALE * Math.log(Math.max(1, scale));
	}

	public double distance(float pitch)
	{
		return distanceScale * distanceFactor(pitch);
	}

	public double followHeight(int scale)
	{
		return followBase + followFactor(scale);
	}

	/** The point the camera orbits right now, in local units. */
	public double[] focus(CameraState camera)
	{
		double d = distance(camera.getPitch());
		double[] f = camera.forward();
		return new double[]{camera.getX() + d * f[0], camera.getY() + d * f[1], camera.getZ() + d * f[2]};
	}

	/** The focal point once the camera has settled on a player standing at ({@code x}, {@code y}). */
	public double[] focusAt(double x, double y, double ground, int scale)
	{
		return new double[]{x, y, ground - followHeight(scale)};
	}

	/**
	 * The camera as it will be once the player stands at local ({@code x}, {@code y}) with {@code ground} under them
	 * (negative is up) and the camera has caught up.
	 */
	public CameraState cameraAt(CameraState now, double x, double y, double ground)
	{
		double[] from = focus(now);
		double[] to = focusAt(x, y, ground, now.getScale());
		return now.translate(to[0] - from[0], to[1] - from[1], to[2] - from[2]);
	}
}
