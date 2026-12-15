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
 * where the player is drawn, so a plane change moves it up or down at once, as does the landing of a jump while the
 * focal point still trails behind.
 * <p>
 * The game holds a low camera's pitch above a floor so it looks over nearby higher ground: 0.75 pitch units per unit
 * the highest tile corner within 4 tiles of the focal point's tile rises above the ground under it, between the
 * lowest and highest pitch. The pitch rises 1/24 of the way to the floor every client cycle and falls back 1/80
 * (about 70% and 31% per tick); never below the player's own. Measured on the Seers' rooftop, 2026-12-15.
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
	/** The lowest and highest pitch, in 2048ths of a turn. */
	private static final int MIN_PITCH = 128;
	/** The lowest pitch, in radians: where the game's floor starts. */
	public static final double LOWEST_PITCH = MIN_PITCH * Perspective.UNIT;
	private static final int MAX_PITCH = 383;
	private static final double FLOOR_PER_RISE = 0.75;
	private static final int FLOOR_RADIUS = 4;
	private static final double PITCH_RISE_CYCLES = 24;
	private static final double PITCH_FALL_CYCLES = 80;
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
		if (!eases(fromX - x, fromY - y))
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
			if (!eases(x - p[0], y - p[1]))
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
		return cameraAfterArrival(now, (Approach) null, 0, x, y, ground, ms);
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
		return cameraAfterArrival(now, start, now.getPitch(), x, y, ground, msAfter);
	}

	/**
	 * As {@link #cameraAfterArrival(CameraState, double[], double, double, Ground, double)}, with the game holding the
	 * camera's pitch at {@code held} radians as the ease starts; {@code now} is at the player's own pitch.
	 */
	public CameraState cameraAfterArrival(CameraState now, double[] start, float held, double x, double y,
		Ground ground, double msAfter)
	{
		double[] from = focus(now);
		double[] xy = easedFocus(start[0], start[1], x, y, msAfter);
		double z = ground.at(x, y) - followHeight(now.getScale());
		CameraState moved = now.translate(xy[0] - from[0], xy[1] - from[1], z - from[2]);
		float pitch = Math.max(now.getPitch(), heldPitch(held, start, x, y, ground, msAfter));
		return pitch > now.getPitch() ? withPitch(moved, pitch) : moved;
	}

	/**
	 * The pitch the game holds the camera at {@code ms} into the focal point's ease from {@code start} to ({@code x},
	 * {@code y}), from {@code held} as it starts: it follows the floor under the eased focal point every cycle.
	 */
	static float heldPitch(float held, double[] start, double x, double y, Ground ground, double ms)
	{
		if (Double.isInfinite(ms))
		{
			return pitchFloor(x, y, ground);
		}
		double pitch = held;
		int cycles = (int) Math.min(MAX_FOLLOW_CYCLES, Math.max(0, ms) / CYCLE_MS);
		int tileX = Integer.MIN_VALUE;
		int tileY = Integer.MIN_VALUE;
		double top = 0;
		for (int i = 1; i <= cycles; i++)
		{
			double[] xy = easedFocus(start[0], start[1], x, y, i * CYCLE_MS);
			if (tile(xy[0]) != tileX || tile(xy[1]) != tileY)
			{
				tileX = tile(xy[0]);
				tileY = tile(xy[1]);
				top = topCorner(tileX, tileY, ground);
			}
			pitch = pitchStep(pitch, pitchFloor(ground.at(xy[0], xy[1]), top));
		}
		return (float) pitch;
	}

	/** The pitch the game holds the camera at one client cycle on from {@code pitch}, towards {@code floor}. */
	public static double pitchStep(double pitch, double floor)
	{
		return pitch + (floor - pitch) / (floor > pitch ? PITCH_RISE_CYCLES : PITCH_FALL_CYCLES);
	}

	/**
	 * The pitch, in radians, the game holds a camera looking at local ({@code x}, {@code y}) at least at once it has
	 * caught up: the lowest pitch unless higher ground is near.
	 */
	public static float pitchFloor(double x, double y, Ground ground)
	{
		return pitchFloor(ground.at(x, y), topCorner(tile(x), tile(y), ground));
	}

	/**
	 * As {@link #pitchFloor(double, double, Ground)}, from the ground under the focal point and the
	 * {@link #topCorner} around its tile, which only changes with the tile.
	 */
	public static float pitchFloor(double under, double topCorner)
	{
		double rise = Math.max(0, under - topCorner);
		return (float) (Math.max(MIN_PITCH, Math.min(MAX_PITCH, rise * FLOOR_PER_RISE)) * Perspective.UNIT);
	}

	/**
	 * The height of the highest tile corner (negative is up) within 4 tiles of scene tile ({@code tileX},
	 * {@code tileY}).
	 */
	public static double topCorner(int tileX, int tileY, Ground ground)
	{
		double top = Double.MAX_VALUE;
		for (int cx = tileX - FLOOR_RADIUS; cx <= tileX + FLOOR_RADIUS; cx++)
		{
			for (int cy = tileY - FLOOR_RADIUS; cy <= tileY + FLOOR_RADIUS; cy++)
			{
				top = Math.min(top, ground.at(cx * Perspective.LOCAL_TILE_SIZE, cy * Perspective.LOCAL_TILE_SIZE));
			}
		}
		return top;
	}

	/** The scene tile a local coordinate is in. */
	public static int tile(double local)
	{
		return (int) local / Perspective.LOCAL_TILE_SIZE;
	}

	/** Whether the focal point eases over a gap of ({@code dx}, {@code dy}) local units rather than snapping. */
	public static boolean eases(double dx, double dy)
	{
		return Math.abs(dx) <= SNAP_DISTANCE && Math.abs(dy) <= SNAP_DISTANCE;
	}

	/** {@code camera} turned to {@code pitch} radians about the same focal point. */
	public CameraState withPitch(CameraState camera, float pitch)
	{
		double[] focus = focus(camera);
		CameraState turned = new CameraState(0, 0, 0, pitch, camera.getYaw(), camera.getScale(), camera.getViewportX(),
			camera.getViewportY(), camera.getViewportWidth(), camera.getViewportHeight());
		double d = distance(pitch);
		double[] f = turned.forward();
		return turned.translate(focus[0] - d * f[0], focus[1] - d * f[1], focus[2] - d * f[2]);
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
