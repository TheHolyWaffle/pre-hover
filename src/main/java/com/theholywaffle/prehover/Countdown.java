package com.theholywaffle.prehover;

import lombok.Value;
import net.runelite.api.Constants;

/** How long until the transition should free the player, for one frame. An estimate: only the game says they're free. */
@Value
class Countdown
{
	/** Whole ticks, at least 1: the game hasn't freed the player yet. */
	int ticks;
	/** Falls evenly within a tick, and waits at its end for a tick that comes late. */
	double left;

	/** {@code msSinceTick} after a game tick that had {@code ticks} to go. */
	static Countdown at(int ticks, long msSinceTick)
	{
		double passed = Math.max(0, Math.min(1, msSinceTick / (double) Constants.GAME_TICK_LENGTH));
		return new Countdown(Math.max(1, ticks), Math.max(0, ticks - passed));
	}
}
