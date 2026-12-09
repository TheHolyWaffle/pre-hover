package com.theholywaffle.prehover.route;

import java.util.List;
import lombok.Value;

/** The player came out of a transition. {@code landing} is the template tile in instances. */
@Value
public class Arrival
{
	public enum Reason
	{
		/** A scene load moved the player. */
		LOADING,
		PLANE,
		/** More than {@link TransitionTracker#JUMP_TILES} tiles in one tick. */
		JUMP,
		/** A click-triggered animation ended with a move, however short. */
		CAST,
		/** A teleport animation with a spot animation ended without moving the player: random landings do that. */
		CAST_SAME_TILE
	}

	List<ClickKey> trigger;
	Tile from;
	Tile landing;
	int tick;
	Reason reason;
	/** Ticks from the last click or step, whichever came later, to the arrival. */
	int tailTicks;
}
