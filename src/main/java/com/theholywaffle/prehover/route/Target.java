package com.theholywaffle.prehover.route;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** An object to pre-hover when arriving at a destination. Stored as JSON. */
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
	int objectId;
	/** Template tile in instances. */
	Tile location;
	String option;
	Source source;
	boolean enabled;
}
