package com.theholywaffle.prehover.route;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.Data;

/** Where arrivals end up: a cluster of landing tiles, with the triggers that led there. Stored as JSON. */
@Data
public class Destination
{
	@Data
	public static class TriggerStats
	{
		int count;
		/** Mean ticks from the last click or step to the arrival. */
		double tailTicks;
		/** Tile key the player stood on when the transition last moved them. */
		String departure;
	}

	int id;
	String name;
	/** Tile key → arrivals that landed there. */
	Map<String, Integer> landings = new LinkedHashMap<>();
	/** Trigger chain key → stats. */
	Map<String, TriggerStats> triggers = new LinkedHashMap<>();
	/** Object option clicked first after arriving → times, until one becomes a target. */
	Map<String, Integer> firstClicks = new LinkedHashMap<>();
	/** Tile key → ground height at its centre, around the landings. Absolute; negative is up. */
	Map<String, Integer> ground = new LinkedHashMap<>();
	/** Tiles around the landings that nobody can stand on. */
	Set<String> blocked = new LinkedHashSet<>();

	public int arrivals()
	{
		int n = 0;
		for (int c : landings.values())
		{
			n += c;
		}
		return n;
	}

	/** The tile most arrivals landed on. */
	public Tile mostLanded()
	{
		String best = null;
		int bestCount = 0;
		for (Map.Entry<String, Integer> e : landings.entrySet())
		{
			if (e.getValue() > bestCount)
			{
				best = e.getKey();
				bestCount = e.getValue();
			}
		}
		return best == null ? null : Tile.parse(best);
	}

	public int plane()
	{
		return landings.isEmpty() ? -1 : Tile.parse(landings.keySet().iterator().next()).getPlane();
	}

	/** Whether a landing on {@code tile} belongs here: same plane and within {@code tiles} of one seen before. */
	boolean near(Tile tile, int tiles)
	{
		for (String key : landings.keySet())
		{
			Tile t = Tile.parse(key);
			if (t.getPlane() == tile.getPlane() && t.chebyshev(tile) <= tiles)
			{
				return true;
			}
		}
		return false;
	}
}
