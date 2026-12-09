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
 * <p>
 * The focal point doesn't jump with the player. Horizontally it closes 1/16 of the gap every 20 ms client cycle
 * (~86% per tick), unless the gap is over {@link #SNAP_DISTANCE} on an axis. Its height is always the ground under
 * it, so a plane change moves it up or down at once.
 */
@Value
public class FocalPointModel
{
	public static final double DEFAULT_DISTANCE_SCALE = 1.25;
	public static final double DEFAULT_FOLLOW_BASE = -164;
	public static final double FOLLOW_PER_LN_SCALE = 36.0;
	private static final double DISTANCE_BASE = 600;
	private static final double DISTANCE_PER_PITCH_UNIT = 3;
	static final double EASE_PER_CYCLE = 15.0 / 16;
	static final double CYCLE_MS = 20;
	static final double SNAP_DISTANCE = 500;
	/** Ten seconds: by then the camera has caught up anyway. */
	private static final int MAX_FOLLOW_CYCLES = 500;

	/** Height of the ground at a local point on the plane the player will stand on; negative is up. */
	public interface Ground
	{
		double at(double x, double y);
	}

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

	/** Horizontal focal point {@code ms} after the player appeared at ({@code x}, {@code y}). */
	public static double[] easedFocus(double fromX, double fromY, double x, double y, double ms)
	{
		if (Math.abs(fromX - x) > SNAP_DISTANCE || Math.abs(fromY - y) > SNAP_DISTANCE)
		{
			return new double[]{x, y};
		}
		double left = Math.pow(EASE_PER_CYCLE, Math.max(0, ms) / CYCLE_MS);
		return new double[]{x + (fromX - x) * left, y + (fromY - y) * left};
	}

	/** How the player gets to where the transition starts: from where they stand now, in a straight line. */
	@Value
	public static class Approach
	{
		double fromX;
		double fromY;
		double toX;
		double toY;
		/** How long the walk there takes; 0 when they're there. */
		double walkMs;

		public static Approach standingAt(double x, double y)
		{
			return new Approach(x, y, x, y, 0);
		}

		double[] at(double ms)
		{
			double f = walkMs <= 0 ? 1 : Math.min(1, ms / walkMs);
			return new double[]{fromX + (toX - fromX) * f, fromY + (toY - fromY) * f};
		}
	}

	/** Horizontal focal point after {@code ms} of following the player along {@code approach}, one cycle at a time. */
	public static double[] followedFocus(double fromX, double fromY, Approach approach, double ms)
	{
		double x = fromX;
		double y = fromY;
		int cycles = (int) Math.min(MAX_FOLLOW_CYCLES, Math.max(0, ms) / CYCLE_MS);
		for (int i = 1; i <= cycles; i++)
		{
			double[] p = approach.at(i * CYCLE_MS);
			if (Math.abs(x - p[0]) > SNAP_DISTANCE || Math.abs(y - p[1]) > SNAP_DISTANCE)
			{
				x = p[0];
				y = p[1];
			}
			else
			{
				x = p[0] + (x - p[0]) * EASE_PER_CYCLE;
				y = p[1] + (y - p[1]) * EASE_PER_CYCLE;
			}
		}
		return new double[]{x, y};
	}

	/**
	 * The camera {@code ms} after the player appears at local ({@code x}, {@code y}), if the focal point is where
	 * {@code now} has it when they do.
	 */
	public CameraState cameraAfterArrival(CameraState now, double x, double y, Ground ground, double ms)
	{
		return cameraAfterArrival(now, null, 0, x, y, ground, ms);
	}

	/**
	 * The camera {@code msAfter} after the player appears at local ({@code x}, {@code y}), when that happens in
	 * {@code msUntilArrival} and the camera follows them along {@code approach} until then (null: it stays put).
	 */
	public CameraState cameraAfterArrival(CameraState now, Approach approach, double msUntilArrival, double x,
		double y, Ground ground, double msAfter)
	{
		return cameraAfterArrival(now, focusOnArrival(now, approach, msUntilArrival), x, y, ground, msAfter);
	}

	/** The horizontal focal point when the player arrives, as {@link #cameraAfterArrival} works it out. */
	public double[] focusOnArrival(CameraState now, Approach approach, double msUntilArrival)
	{
		double[] from = focus(now);
		return approach == null ? from : followedFocus(from[0], from[1], approach, msUntilArrival);
	}

	/** {@link #cameraAfterArrival} from {@code start}, a {@link #focusOnArrival} for the same {@code now}. */
	public CameraState cameraAfterArrival(CameraState now, double[] start, double x, double y, Ground ground,
		double msAfter)
	{
		double[] from = focus(now);
		double[] xy = easedFocus(start[0], start[1], x, y, msAfter);
		double z = ground.at(xy[0], xy[1]) - followHeight(now.getScale());
		return now.translate(xy[0] - from[0], xy[1] - from[1], z - from[2]);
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
