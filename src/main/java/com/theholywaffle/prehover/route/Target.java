package com.theholywaffle.prehover.route;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * What to pre-hover when arriving at a destination: one object, or a group of equivalent ones (a row of bank booths)
 * of which any will do. Stored as JSON.
 */
@Data
@NoArgsConstructor
public class Target
{
	public enum Source
	{
		MANUAL,
		LEARNED
	}

	public enum State
	{
		/** Learned, waiting for the player to add or dismiss it. Never drawn. */
		SUGGESTED,
		ON,
		/** Kept with its style, not drawn. */
		OFF,
		/** Not drawn, and never suggested again while it's kept. */
		HIDDEN
	}

	/** Unique within its book, never reused. */
	int id;
	int destinationId;
	String name;
	String option;
	Source source;
	State state;
	List<ObjectSnapshot> objects = new ArrayList<>();
	Style style = new Style();
	/**
	 * A picture of the most recently seen form, as a PNG in Base64; null until it's been seen this session. Not
	 * stored, to keep the routes small enough for the profile to sync.
	 */
	transient String icon;
	/** IDs of the {@link TargetSet}s it's in. In none, it shows whichever sets are on. */
	Set<Integer> sets = new LinkedHashSet<>();
	/** For a suggestion: when it was made, in epoch ms, and its destination's arrivals then. */
	long suggestedMs;
	int suggestedAfter;
	/** For a suggestion: whether the player has had the side panel's list of them open since it was made. */
	boolean seen;

	public Target(int id, int destinationId, String name, String option, Source source, State state,
		List<ObjectSnapshot> objects)
	{
		this.id = id;
		this.destinationId = destinationId;
		this.name = name;
		this.option = option;
		this.source = source;
		this.state = state;
		this.objects = objects;
	}

	/** What it's called in the game and the panel: its style's label, or else its name. */
	public String label()
	{
		return style.getLabel() == null ? name : style.getLabel();
	}

	/** A tile the player marked rather than an object. */
	public boolean isTile()
	{
		return !objects.isEmpty() && objects.get(0).isTile();
	}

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
