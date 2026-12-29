package com.theholywaffle.prehover.route;

import lombok.AllArgsConstructor;
import lombok.Value;

/** What the client shows of the player on a game tick, beyond their tile. */
@Value
@AllArgsConstructor
public class TickSignals
{
	/** Nothing known: the move could be a walk, and the player counts as drawn on their tile. */
	public static final TickSignals NONE = new TickSignals(true, true);

	/** Whether walking or running could have made the move since the last tick; false when an obstacle was in the way. */
	boolean walkable;
	/** Drawn at the centre of their tile, or unknown: false while a move is still playing. */
	boolean drawnOnTile;
	/**
	 * The walk flag: the world tile the last click sends the player to, null for none or unknown. The client sets it on
	 * the click, even one the game then ignores, and clears it once the player is there.
	 */
	Tile destination;

	public TickSignals(boolean walkable, boolean drawnOnTile)
	{
		this(walkable, drawnOnTile, null);
	}

	/** Drawn ({@code drawnDx}, {@code drawnDy}) from the centre of their tile, in local units. */
	public static TickSignals drawn(boolean walkable, int drawnDx, int drawnDy, Tile destination)
	{
		return new TickSignals(walkable, drawnDx == 0 && drawnDy == 0, destination);
	}

	public static TickSignals drawn(boolean walkable, int drawnDx, int drawnDy)
	{
		return drawn(walkable, drawnDx, drawnDy, null);
	}

	public static TickSignals blocked()
	{
		return new TickSignals(false, true);
	}
}
