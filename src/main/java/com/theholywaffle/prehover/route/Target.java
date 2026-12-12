package com.theholywaffle.prehover.route;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * What to pre-hover when arriving at a destination: one object, or a group of equivalent ones (a row of bank booths)
 * of which any will do. Stored as JSON.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Target
{
	public enum Source
	{
		MANUAL,
		LEARNED
	}

	/** Unique within its book, never reused. */
	int id;
	int destinationId;
	String name;
	String option;
	Source source;
	boolean enabled;
	List<ObjectSnapshot> objects = new ArrayList<>();
	Style style = new Style();
	/** A picture of the most recently seen form, as a PNG in Base64; null until it's been seen. */
	String icon;

	public boolean contains(int objectId, Tile location)
	{
		for (ObjectSnapshot o : objects)
		{
			if (o.isAt(objectId, location))
			{
				return true;
			}
		}
		return false;
	}
}
