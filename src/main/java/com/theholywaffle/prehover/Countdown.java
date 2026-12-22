package com.theholywaffle.prehover;

import lombok.Value;
import net.runelite.api.Constants;

/** How long until the transition should free the player, for one frame. An estimate: only the game says they're free. */
@Value
class Countdown
{
	/** Whole ticks, at least 1: the game hasn't freed the player yet. */
	int ticks;
	/** Falls evenly, also on through a tick that comes late, for a tick at most. */
	double left;

	/**
	 * When the game tick handled at {@code now} counts as having come, the one before at {@code last} (ms). The server
	 * ticks on while the client hangs (a scene load, a slow frame), so the tick after a late one comes on time: a late
	 * one counts from nearly when it was due. Not entirely, so when the ticks really do shift this catches up, an
	 * eighth of the way each tick.
	 */
	static long tickCame(long last, long now)
	{
		long late = now - last - Constants.GAME_TICK_LENGTH;
		return late > 0 && late < Constants.GAME_TICK_LENGTH ? now - late * 7 / 8 : now;
	}

	/** {@code msSinceTick} after a game tick that had {@code ticks} to go. */
	static Countdown at(int ticks, long msSinceTick)
	{
		double passed = Math.max(0, Math.min(2, msSinceTick / (double) Constants.GAME_TICK_LENGTH));
		return new Countdown(Math.max(1, ticks), Math.max(0, ticks - passed));
	}
}
