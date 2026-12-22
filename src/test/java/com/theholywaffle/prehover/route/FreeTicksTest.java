package com.theholywaffle.prehover.route;

import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class FreeTicksTest
{
	private static final Tile START = new Tile(3200, 3200, 0);
	private static final FreeTicks.Walk THERE = tiles -> 0;

	/** Clicked on {@code click} standing there: animates 1 tick later, arrives 3 later, frees 4 later. */
	private static FreeTicks learned(int times)
	{
		FreeTicks f = new FreeTicks();
		for (int i = 0; i < times; i++)
		{
			f.add(new Progress(10, START, 9, false, 11, 13), 14, true);
		}
		return f;
	}

	private static Progress clicked(int click)
	{
		return new Progress(click, START, click - 1, false, -1, -1);
	}

	@Test
	public void expectsNothingUntilTimedTwice()
	{
		assertEquals(-1, learned(1).expected(clicked(100), 99, THERE, true));
		assertEquals(104, learned(2).expected(clicked(100), 99, THERE, true));
	}

	@Test
	public void theWalkUpToItIsAddedFromWhereThePlayerIsNow()
	{
		FreeTicks f = learned(2);
		assertEquals(99 + 6 + 5, f.expected(clicked(100), 99, tiles ->
		{
			assertEquals(Set.of(START.key()), Set.copyOf(tiles));
			return 6;
		}, true));
		// No way there, or no telling where it starts.
		assertEquals(-1, f.expected(clicked(100), 99, tiles -> -1, true));
		assertEquals(-1, f.expected(clicked(100), 99, null, true));
		// A spell starts anywhere.
		assertEquals(104, f.expected(clicked(100), 99, null, false));
	}

	@Test
	public void eachMomentReachedCorrectsTheEstimate()
	{
		FreeTicks f = learned(2);
		// The server got the click a tick later: the animation should have started by now.
		assertEquals(105, f.expected(clicked(100), 101, THERE, true));
		assertEquals(105, f.expected(new Progress(100, START, 99, false, 102, -1), 102, THERE, true));
		assertEquals(106, f.expected(new Progress(100, START, 99, false, 102, 105), 105, THERE, true));
	}

	@Test
	public void givesUpOnATransitionThatFallsBehind()
	{
		FreeTicks f = learned(2);
		assertEquals(106, f.expected(clicked(100), 102, THERE, true));
		assertEquals(-1, f.expected(clicked(100), 103, THERE, true));
		Progress arrived = new Progress(100, START, 99, false, 101, 103);
		assertEquals(104, f.expected(arrived, 106, THERE, true));
		assertEquals(-1, f.expected(arrived, 107, THERE, true));
	}

	@Test
	public void ticksThatVaryAreNotExpected()
	{
		FreeTicks f = new FreeTicks();
		for (int free : new int[]{14, 17, 21, 14})
		{
			f.add(new Progress(10, START, 9, false, -1, 13), free, true);
		}
		assertNull(f.usual(FreeTicks.From.START));
		assertNull(f.usual(FreeTicks.From.ARRIVAL));
		assertEquals(-1, f.expected(clicked(100), 99, THERE, true));
	}

	@Test
	public void aClickTheServerGotATickLaterCountsAsTheSame()
	{
		FreeTicks f = learned(3);
		f.add(new Progress(10, START, 9, false, 12, 14), 15, true);
		f.add(new Progress(10, START, 9, false, 12, 14), 15, true);
		assertEquals(Integer.valueOf(5), f.usual(FreeTicks.From.START));
	}

	@Test
	public void aTransitionOverRightAfterTheClickIsNotCountedDownTo()
	{
		FreeTicks f = new FreeTicks();
		f.add(new Progress(10, START, 9, false, -1, 10), 11, true);
		f.add(new Progress(10, START, 9, false, -1, 10), 11, true);
		assertEquals(-1, f.expected(clicked(100), 99, THERE, true));
		// Nor once it's late: the click may have come to nothing.
		assertEquals(-1, f.expected(clicked(100), 101, THERE, true));
		// But the walk up to it is worth counting.
		assertEquals(106, f.expected(clicked(100), 99, tiles -> 5, true));
	}

	@Test
	public void newTimingTakesOver()
	{
		FreeTicks f = learned(FreeTicks.MAX_COUNT);
		assertEquals(Integer.valueOf(1), f.usual(FreeTicks.From.ARRIVAL));
		for (int i = 0; i < 2 * FreeTicks.MAX_COUNT; i++)
		{
			f.add(new Progress(10, START, 9, false, 11, 13), 16, true);
		}
		assertEquals(Integer.valueOf(3), f.usual(FreeTicks.From.ARRIVAL));
		int total = f.getCounts().get(FreeTicks.From.ARRIVAL).values().stream().mapToInt(n -> n).sum();
		assertTrue(total <= FreeTicks.MAX_COUNT);
	}

	@Test
	public void keepsTheStartsUsedLast()
	{
		FreeTicks f = new FreeTicks();
		for (int x = 0; x < FreeTicks.MAX_STARTS + 2; x++)
		{
			f.add(new Progress(10, new Tile(x, 0, 0), 9, false, -1, 13), 14, true);
		}
		assertEquals(FreeTicks.MAX_STARTS, f.getStarts().size());
		assertTrue(f.getStarts().contains(new Tile(FreeTicks.MAX_STARTS + 1, 0, 0).key()));
		assertFalse(f.getStarts().contains(new Tile(0, 0, 0).key()));
	}

	@Test
	public void addsUpWithAnother()
	{
		FreeTicks f = learned(1);
		f.addAll(learned(2));
		assertEquals(Map.of(1, 3), f.getCounts().get(FreeTicks.From.ARRIVAL));
		assertEquals(List.of(START.key()), List.copyOf(f.getStarts()));
	}
}
