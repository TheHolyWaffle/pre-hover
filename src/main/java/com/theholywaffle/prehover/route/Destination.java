package com.theholywaffle.prehover.route;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Data;

/**
 * Where arrivals by one way in end up: a cluster of landing tiles, with the trigger that led there. Stored as JSON.
 */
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
		/** Tile key → arrivals by this trigger that landed there. */
		Map<String, Integer> landings = new LinkedHashMap<>();
		/**
		 * The same, per the trigger of the arrival before, as a chain key: where a trigger lands can depend on how
		 * the player got to where it starts. A POH's exit portal puts them back where they entered from.
		 */
		Map<String, Map<String, Integer>> landingsAfter = new LinkedHashMap<>();

		/**
		 * Where this trigger lands after an arrival by {@code before}: its own landings when they show it's separate,
		 * on tiles no arrival after anything else landed on. Otherwise all of them, so a random landing area isn't
		 * narrowed down to the few tiles one way in happened to hit.
		 */
		public Map<String, Integer> landingsAfter(String before)
		{
			Map<String, Integer> own = before == null ? null : landingsAfter.get(before);
			if (own == null || count(own) < SEPARATE_AFTER || landingsAfter.size() < 2)
			{
				return landings;
			}
			for (Map.Entry<String, Map<String, Integer>> e : landingsAfter.entrySet())
			{
				if (!e.getKey().equals(before) && !Collections.disjoint(e.getValue().keySet(), own.keySet()))
				{
					return landings;
				}
			}
			return own;
		}
	}

	/** Landings after one way in needed before they can count as separate from the others. */
	static final int SEPARATE_AFTER = 2;

	int id;
	String name;
	/** The item or sprite (a spell) the way in was clicked on, to picture it by; 0 when none. */
	int iconItemId;
	int iconSpriteId;
	/** The way in's scenery model rendered as a small PNG, in Base64. */
	String icon;
	/** Tile key → arrivals that landed there. */
	Map<String, Integer> landings = new LinkedHashMap<>();
	/** Trigger chain key → stats. */
	Map<String, TriggerStats> triggers = new LinkedHashMap<>();
	/**
	 * Object option clicked first after arriving → the arrivals ({@link #arrivals()} then) it was, within the last
	 * {@link RouteBook#LEARN_WINDOW}.
	 */
	Map<String, List<Integer>> firstClickArrivals = new LinkedHashMap<>();
	/** The player asked for no suggestions here. */
	boolean muted;
	/** The player hid it: nothing is drawn or suggested here, though arrivals are still learned. */
	boolean hidden;
	/** Tile key → ground height at its centre, around the landings. Absolute; negative is up. */
	Map<String, Integer> ground = new LinkedHashMap<>();
	/** Tiles around the landings that nobody can stand on or walk to from a landing. */
	Set<String> blocked = new LinkedHashSet<>();
	/** As {@link Arrival#getStandIn()} for the last arrival by scene load; the camera eases from there. */
	int[] standIn;
	/** Tile key of where the destination was when its landings were reset, until it's landed on again; else null. */
	String anchor;

	/** The trigger chain key arrivals come in by; null before the first. */
	public String wayIn()
	{
		return triggers.isEmpty() ? null : triggers.keySet().iterator().next();
	}

	public boolean hasIcon()
	{
		return iconItemId > 0 || iconSpriteId > 0 || icon != null;
	}

	public int arrivals()
	{
		return count(landings);
	}

	static int count(Map<String, Integer> landings)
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
		return mostLanded(landings);
	}

	/** The tile with the most landings in {@code landings}, a tile key → landings map. */
	public static Tile mostLanded(Map<String, Integer> landings)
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

	/** Whether a landing on {@code tile} belongs here: same plane and within {@code tiles} of one seen before. */
	boolean near(Tile tile, int tiles)
	{
		if (anchor != null && within(anchor, tile, tiles))
		{
			return true;
		}
		for (String key : landings.keySet())
		{
			if (within(key, tile, tiles))
			{
				return true;
			}
		}
		return false;
	}

	private static boolean within(String key, Tile tile, int tiles)
	{
		Tile t = Tile.parse(key);
		return t.getPlane() == tile.getPlane() && t.chebyshev(tile) <= tiles;
	}
}
