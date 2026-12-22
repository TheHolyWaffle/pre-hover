package com.theholywaffle.prehover;

import lombok.Value;

/** How long until the transition should free the player, for one frame. An estimate: only the game says they're free. */
@Value
class Countdown
{
	private static final double TICK_MS = 600;

	/** Whole ticks, at least 1: the game hasn't freed the player yet. */
	int ticks;
	/** Falls evenly within a tick, and waits at its end for a tick that comes late. */
	double left;

	/** {@code expected}: the tick it should be over, {@code msSinceTick} after game tick {@code tick}. */
	static Countdown at(int expected, int tick, long msSinceTick)
	{
		int ticks = expected - tick;
		double passed = Math.max(0, Math.min(1, msSinceTick / TICK_MS));
		return new Countdown(Math.max(1, ticks), Math.max(0, ticks - passed));
	}
}
