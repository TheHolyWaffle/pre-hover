package com.theholywaffle.prehover.route;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One object of a target, or a tile ({@link #TILE}), with its shape kept for when its scene isn't loaded. Stored as
 * JSON.
 * <p>
 * {@code points} are {@code [x, y, z]} in local units: x and y from the centre of {@code ref}, a landing tile at the
 * time of the snapshot, so they hold in any instance copy; z is the absolute height (negative up).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ObjectSnapshot
{
	/** The {@code objectId} of a tile the player marked rather than an object on it. */
	public static final int TILE = -1;

	int objectId;
	/** Template tile in instances. */
	Tile location;
	/** Null until the object has been seen while standing at the destination. */
	Tile ref;
	int[][] points;

	public ObjectSnapshot(int objectId, Tile location)
	{
		this(objectId, location, null, null);
	}

	public boolean hasShape()
	{
		return ref != null && points != null && points.length > 0;
	}

	public boolean isTile()
	{
		return objectId == TILE;
	}

	public boolean isAt(int id, Tile tile)
	{
		return objectId == id && location.equals(tile);
	}
}
