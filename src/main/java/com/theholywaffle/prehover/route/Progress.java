package com.theholywaffle.prehover.route;

import lombok.Value;
import lombok.With;

/** How far a transition has got: the game ticks its free tick can be counted from. -1 for one not reached or unknown. */
@Value
@With
public class Progress
{
	/** The first of the clicks on the same thing that led to it. */
	int clickTick;
	/** Where the walk up to it ended, before any step the game forces: the player's tile when they didn't walk. */
	Tile start;
	/** The tick the player got to {@link #start}, or the one before the click when they stood there already. */
	int startTick;
	/** The game has begun to move the player itself, onto a tightrope or into a fairy ring: the walk is over. */
	boolean forced;
	/** The tick its animation started. */
	int animationTick;
	/** As {@link Arrival#getTick()}. */
	int arrivalTick;
}
