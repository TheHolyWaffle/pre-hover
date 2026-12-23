package com.theholywaffle.prehover;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class CountdownTest
{
	@Test
	public void fallsEvenlyWithinATick()
	{
		assertEquals(new Countdown(5, 5), Countdown.at(5, 0));
		assertEquals(new Countdown(5, 4.5), Countdown.at(5, 300));
		assertEquals(new Countdown(4, 3.75), Countdown.at(4, 150));
	}

	@Test
	public void keepsMovingThroughATickThatTakesLongForATickAtMost()
	{
		assertEquals(new Countdown(3, 2), Countdown.at(3, 600));
		assertEquals(new Countdown(3, 1.5), Countdown.at(3, 900));
		assertEquals(new Countdown(3, 1), Countdown.at(3, 5000));
		assertEquals(new Countdown(1, 0), Countdown.at(1, 5000));
	}

	@Test
	public void aTickHeldUpByALoadCountsFromAboutWhenItWasDue()
	{
		assertEquals(1600, Countdown.tickCame(1000, 1600));
		assertEquals(1590, Countdown.tickCame(1000, 1590));
		// Due at 1600, and the next at 2200.
		assertEquals(1613, Countdown.tickCame(1000, 1700));
		assertEquals(2200, Countdown.tickCame(1613, 2200));
		// The ticks really shifted: it catches up.
		long came = 1000;
		for (int now = 1700; now <= 7700; now += 600)
		{
			came = Countdown.tickCame(came, now);
		}
		assertEquals(7700, came, 25);
		// Not the tick before at all: logged in again.
		assertEquals(9000, Countdown.tickCame(1000, 9000));
	}

	@Test
	public void theOutlineKeepsMovingThroughTheLoadIntoTheHouse()
	{
		// When the last ticks of a recorded Teleport to House were handled: the load held up the one before the last.
		int[] handled = {0, 587, 1189, 1819, 2575, 3055};
		long came = handled[0];
		double before = 5;
		int tick = 0;
		for (int now = 1; now < 3055; now++)
		{
			if (now == handled[tick + 1])
			{
				came = Countdown.tickCame(came, now);
				tick++;
			}
			double left = Countdown.at(5 - tick, now - came).getLeft();
			// Neither stops nor jumps: under a pixel at 14 a tick.
			assertEquals("at " + now, before, left, 0.05);
			before = left;
		}
		assertEquals(0, before, 0.05);
	}

	@Test
	public void neverSaysZeroWhileTheGameStillHoldsThePlayer()
	{
		assertEquals(new Countdown(1, 0), Countdown.at(0, 0));
		assertEquals(new Countdown(1, 0), Countdown.at(-1, 300));
	}
}
