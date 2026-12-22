package com.theholywaffle.prehover.landing;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import net.runelite.api.CollisionDataFlag;

/** Which tiles of a collision map the player can walk to from given tiles. */
public final class Walkable
{
	private static final int[][] STEPS = {
		{0, 1, CollisionDataFlag.BLOCK_MOVEMENT_NORTH, CollisionDataFlag.BLOCK_MOVEMENT_SOUTH},
		{1, 0, CollisionDataFlag.BLOCK_MOVEMENT_EAST, CollisionDataFlag.BLOCK_MOVEMENT_WEST},
		{0, -1, CollisionDataFlag.BLOCK_MOVEMENT_SOUTH, CollisionDataFlag.BLOCK_MOVEMENT_NORTH},
		{-1, 0, CollisionDataFlag.BLOCK_MOVEMENT_WEST, CollisionDataFlag.BLOCK_MOVEMENT_EAST},
	};

	private Walkable()
	{
	}

	/**
	 * The tiles reachable from {@code seeds} ({x, y} into {@code flags}), stepping only straight: a diagonal step needs
	 * both straight ones free anyway, so it reaches nothing more. Seeds are reachable whatever their flags.
	 */
	public static boolean[][] reachable(int[][] flags, List<int[]> seeds)
	{
		int width = flags.length;
		int height = width == 0 ? 0 : flags[0].length;
		boolean[][] seen = new boolean[width][height];
		Deque<int[]> queue = new ArrayDeque<>();
		for (int[] s : seeds)
		{
			if (inside(s[0], s[1], width, height) && !seen[s[0]][s[1]])
			{
				seen[s[0]][s[1]] = true;
				queue.add(s);
			}
		}
		while (!queue.isEmpty())
		{
			int[] t = queue.poll();
			for (int[] step : STEPS)
			{
				int x = t[0] + step[0];
				int y = t[1] + step[1];
				if (inside(x, y, width, height) && !seen[x][y]
					&& (flags[t[0]][t[1]] & step[2]) == 0
					&& (flags[x][y] & (step[3] | CollisionDataFlag.BLOCK_MOVEMENT_FULL)) == 0)
				{
					seen[x][y] = true;
					queue.add(new int[]{x, y});
				}
			}
		}
		return seen;
	}

	/**
	 * Whether walking or running could move the player from {@code (fromX, fromY)} to {@code (toX, toY)} in one tick:
	 * one or two steps, straight or diagonal. False when an obstacle is in the way, as on an agility shortcut.
	 */
	public static boolean inOneTick(int[][] flags, int fromX, int fromY, int toX, int toY)
	{
		if (step(flags, fromX, fromY, toX, toY))
		{
			return true;
		}
		for (int x = Math.max(fromX, toX) - 1; x <= Math.min(fromX, toX) + 1; x++)
		{
			for (int y = Math.max(fromY, toY) - 1; y <= Math.min(fromY, toY) + 1; y++)
			{
				if (step(flags, fromX, fromY, x, y) && step(flags, x, y, toX, toY))
				{
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Fewest steps to walk from {@code (fromX, fromY)} to the nearest of {@code to} ({x, y} into {@code flags}),
	 * straight or diagonal, as the game's route goes; -1 when there's no way.
	 */
	public static int steps(int[][] flags, int fromX, int fromY, List<int[]> to)
	{
		int width = flags.length;
		int height = width == 0 ? 0 : flags[0].length;
		if (!inside(fromX, fromY, width, height))
		{
			return -1;
		}
		boolean[][] wanted = new boolean[width][height];
		boolean any = false;
		for (int[] t : to)
		{
			if (inside(t[0], t[1], width, height))
			{
				wanted[t[0]][t[1]] = true;
				any = true;
			}
		}
		if (!any)
		{
			return -1;
		}
		// The queue holds each tile once; steps are kept one up, 0 for not seen.
		int[][] seen = new int[width][height];
		int[] queue = new int[width * height];
		int head = 0;
		int tail = 0;
		queue[tail++] = fromX * height + fromY;
		seen[fromX][fromY] = 1;
		while (head < tail)
		{
			int x = queue[head] / height;
			int y = queue[head++] % height;
			if (wanted[x][y])
			{
				return seen[x][y] - 1;
			}
			for (int dx = -1; dx <= 1; dx++)
			{
				for (int dy = -1; dy <= 1; dy++)
				{
					int nx = x + dx;
					int ny = y + dy;
					if (inside(nx, ny, width, height) && seen[nx][ny] == 0 && step(flags, x, y, nx, ny)
						&& (dx == 0 || dy == 0 || (flags[nx][ny] & corner(dx, dy)) == 0))
					{
						seen[nx][ny] = seen[x][y] + 1;
						queue[tail++] = nx * height + ny;
					}
				}
			}
		}
		return -1;
	}

	/**
	 * Ticks to walk {@code steps}, running for up to {@code runTicks} of them (0: walking); -1 when the energy runs out
	 * on the way, as there's no telling where. An odd last step takes a tick of its own.
	 */
	public static int ticks(int steps, int runTicks)
	{
		if (runTicks <= 0)
		{
			return steps;
		}
		int ticks = (steps + 1) / 2;
		return ticks > runTicks ? -1 : ticks;
	}

	/** The flag of a pillar or wall corner that stops a diagonal step onto its tile. */
	private static int corner(int dx, int dy)
	{
		return dx > 0 ? dy > 0 ? CollisionDataFlag.BLOCK_MOVEMENT_SOUTH_WEST : CollisionDataFlag.BLOCK_MOVEMENT_NORTH_WEST
			: dy > 0 ? CollisionDataFlag.BLOCK_MOVEMENT_SOUTH_EAST : CollisionDataFlag.BLOCK_MOVEMENT_NORTH_EAST;
	}

	/** One step to a neighbouring tile; a diagonal one needs both straight ways round it free. */
	private static boolean step(int[][] flags, int fromX, int fromY, int toX, int toY)
	{
		int dx = toX - fromX;
		int dy = toY - fromY;
		if (Math.abs(dx) > 1 || Math.abs(dy) > 1 || dx == 0 && dy == 0)
		{
			return false;
		}
		if (dx == 0 || dy == 0)
		{
			return straight(flags, fromX, fromY, dx, dy);
		}
		return straight(flags, fromX, fromY, dx, 0) && straight(flags, fromX + dx, fromY, 0, dy)
			&& straight(flags, fromX, fromY, 0, dy) && straight(flags, fromX, fromY + dy, dx, 0);
	}

	private static boolean straight(int[][] flags, int x, int y, int dx, int dy)
	{
		int width = flags.length;
		int height = width == 0 ? 0 : flags[0].length;
		if (!inside(x, y, width, height) || !inside(x + dx, y + dy, width, height))
		{
			return false;
		}
		for (int[] step : STEPS)
		{
			if (step[0] == dx && step[1] == dy)
			{
				return (flags[x][y] & step[2]) == 0
					&& (flags[x + dx][y + dy] & (step[3] | CollisionDataFlag.BLOCK_MOVEMENT_FULL)) == 0;
			}
		}
		return false;
	}

	private static boolean inside(int x, int y, int width, int height)
	{
		return x >= 0 && y >= 0 && x < width && y < height;
	}
}
