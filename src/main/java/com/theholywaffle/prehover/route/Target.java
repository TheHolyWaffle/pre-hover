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

	int destinationId;
	String name;
	String option;
	Source source;
	boolean enabled;
	List<ObjectSnapshot> objects = new ArrayList<>();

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

	/** Whether {@code o} is made of the same objects, in the same order. */
	public boolean sameObjects(Target o)
	{
		if (objects.size() != o.objects.size())
		{
			return false;
		}
		for (int i = 0; i < objects.size(); i++)
		{
			ObjectSnapshot a = objects.get(i);
			if (!o.objects.get(i).isAt(a.getObjectId(), a.getLocation()))
			{
				return false;
			}
		}
		return true;
	}
}
