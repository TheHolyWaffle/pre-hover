package com.theholywaffle.prehover.landing;

import java.util.List;
import net.runelite.api.CollisionDataFlag;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class WalkableTest
{
	@Test
	public void wallsAndFullTilesStopTheFill()
	{
		int[][] flags = new int[5][5];
		// A wall between x=1 and x=2 on every row: the east side is cut off.
		for (int y = 0; y < 5; y++)
		{
			flags[1][y] |= CollisionDataFlag.BLOCK_MOVEMENT_EAST;
			flags[2][y] |= CollisionDataFlag.BLOCK_MOVEMENT_WEST;
		}
		flags[0][2] = CollisionDataFlag.BLOCK_MOVEMENT_OBJECT;
		boolean[][] r = Walkable.reachable(flags, List.of(new int[]{0, 0}));
		assertTrue(r[1][4]);
		assertFalse(r[0][2]);
		assertFalse(r[2][0]);
		assertFalse(r[4][4]);
	}

	@Test
	public void aPocketBehindBlockedTilesIsUnreachable()
	{
		int[][] flags = new int[5][5];
		for (int[] t : new int[][]{{2, 3}, {3, 2}, {4, 3}, {3, 4}})
		{
			flags[t[0]][t[1]] = CollisionDataFlag.BLOCK_MOVEMENT_FULL;
		}
		boolean[][] r = Walkable.reachable(flags, List.of(new int[]{0, 0}));
		assertFalse(r[3][3]);
		assertTrue(r[4][2]);
		assertTrue(r[2][4]);
	}

	@Test
	public void everySeedCounts()
	{
		int[][] flags = new int[3][1];
		flags[1][0] = CollisionDataFlag.BLOCK_MOVEMENT_FULL;
		boolean[][] r = Walkable.reachable(flags, List.of(new int[]{0, 0}, new int[]{2, 0}, new int[]{9, 9}));
		assertTrue(r[0][0]);
		assertTrue(r[2][0]);
		assertFalse(r[1][0]);
	}
}
