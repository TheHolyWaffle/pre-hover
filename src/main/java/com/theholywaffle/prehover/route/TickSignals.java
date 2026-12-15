package com.theholywaffle.prehover.route;

import lombok.Value;

/** What the client shows of the player on a game tick, beyond their tile. */
@Value
public class TickSignals
{
	/** Nothing known: the move could be a walk, and the player counts as drawn on their tile. */
	public static final TickSignals NONE = new TickSignals(true, true);

	/** Whether walking or running could have made the move since the last tick; false when an obstacle was in the way. */
	boolean walkable;
	/** Drawn at the centre of their tile, or unknown: false while a move is still playing. */
	boolean drawnOnTile;

	/** Drawn ({@code drawnDx}, {@code drawnDy}) from the centre of their tile, in local units. */
	public static TickSignals drawn(boolean walkable, int drawnDx, int drawnDy)
	{
		return new TickSignals(walkable, drawnDx == 0 && drawnDy == 0);
	}

	public static TickSignals blocked()
	{
		return new TickSignals(false, true);
	}
}
