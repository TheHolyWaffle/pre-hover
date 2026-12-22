package com.theholywaffle.prehover;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class CountdownTest
{
	@Test
	public void fallsEvenlyWithinATick()
	{
		assertEquals(new Countdown(5, 5), Countdown.at(105, 100, 0));
		assertEquals(new Countdown(5, 4.5), Countdown.at(105, 100, 300));
		assertEquals(new Countdown(4, 3.75), Countdown.at(105, 101, 150));
	}

	@Test
	public void waitsAtTheEndOfATickThatTakesLong()
	{
		assertEquals(new Countdown(3, 2), Countdown.at(103, 100, 600));
		assertEquals(new Countdown(3, 2), Countdown.at(103, 100, 5000));
		assertEquals(new Countdown(1, 0), Countdown.at(101, 100, 5000));
	}

	@Test
	public void neverSaysZeroWhileTheGameStillHoldsThePlayer()
	{
		assertEquals(new Countdown(1, 0), Countdown.at(100, 100, 0));
		assertEquals(new Countdown(1, 0), Countdown.at(100, 101, 300));
	}
}
