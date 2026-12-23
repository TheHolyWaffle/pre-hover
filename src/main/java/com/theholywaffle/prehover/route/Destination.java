package com.theholywaffle.prehover.route;

import com.google.gson.annotations.JsonAdapter;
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
		/** Mean ticks from the arrival to the transition's last move of the player; null before it was measured. */
		Double moveTicks;
		/** Tile key the player stood on when the transition last moved them. */
		String departure;
		/** A menu to pick from was up for one of its arrivals, so a pick may have gone unseen there. */
		boolean menuShown;
		/** Tile key → arrivals by this trigger that landed there. */
		Map<String, Integer> landings = new LinkedHashMap<>();
		/**
		 * The same, per the trigger of the arrival before, as a chain key: where a trigger lands can depend on how
		 * the player got to where it starts. A POH's exit portal puts them back where they entered from.
		 */
		Map<String, Map<String, Integer>> landingsAfter = new LinkedHashMap<>();
		/** The same, per tile key the player stood on when it moved them: a gap's jump lands in line with its start. */
		Map<String, Map<String, Integer>> landingsFrom = new LinkedHashMap<>();
		/** How long until the game took clicks again; null before it was measured. */
		@JsonAdapter(FreeTicks.OrNull.class)
		FreeTicks freeTicks;

		/** Where this trigger lands after an arrival by {@code before}: {@link #apart}, else all its landings. */
		public Map<String, Integer> landingsAfter(String before)
		{
			Map<String, Integer> own = apart(landingsAfter, before);
			return own == null ? landings : own;
		}

		/**
		 * Where this trigger lands from where the player on {@code here} will start: {@link #shiftedFrom}, else the
		 * start nearest {@code here} if it's the only one that near and its landings are {@link #apart}. Null
		 * otherwise.
		 */
		public Map<String, Integer> landingsFrom(Tile here)
		{
			Map<String, Integer> shifted = shiftedFrom(here);
			if (shifted != null)
			{
				return shifted;
			}
			String nearest = null;
			int best = Integer.MAX_VALUE;
			for (String key : landingsFrom.keySet())
			{
				Tile start = Tile.parse(key);
				int dx = start.getX() - here.getX();
				int dy = start.getY() - here.getY();
				int distance = start.getPlane() == here.getPlane() ? dx * dx + dy * dy : Integer.MAX_VALUE;
				if (distance < best)
				{
					nearest = key;
					best = distance;
				}
				else if (distance == best)
				{
					nearest = null;
				}
			}
			return nearest == null ? null : apart(landingsFrom, nearest);
		}

		/**
		 * When 2 starts or more each landed on one tile, moved the same way from it (a gap's jump), and on the plane of
		 * {@code here}: the landing from the start nearest {@code here} within the span they cover. Null otherwise.
		 */
		private Map<String, Integer> shiftedFrom(Tile here)
		{
			if (landingsFrom.size() < 2)
			{
				return null;
			}
			Tile offset = null;
			int minX = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE;
			int minY = Integer.MAX_VALUE;
			int maxY = Integer.MIN_VALUE;
			int n = 0;
			for (Map.Entry<String, Map<String, Integer>> e : landingsFrom.entrySet())
			{
				Tile start = Tile.parse(e.getKey());
				if (e.getValue().size() != 1 || start.getPlane() != here.getPlane())
				{
					return null;
				}
				Tile to = Tile.parse(e.getValue().keySet().iterator().next());
				Tile moved = new Tile(to.getX() - start.getX(), to.getY() - start.getY(),
					to.getPlane() - start.getPlane());
				if (offset != null && !offset.equals(moved))
				{
					return null;
				}
				offset = moved;
				minX = Math.min(minX, start.getX());
				maxX = Math.max(maxX, start.getX());
				minY = Math.min(minY, start.getY());
				maxY = Math.max(maxY, start.getY());
				n += count(e.getValue());
			}
			int x = Math.max(minX, Math.min(maxX, here.getX()));
			int y = Math.max(minY, Math.min(maxY, here.getY()));
			Tile landing = new Tile(x + offset.getX(), y + offset.getY(), here.getPlane() + offset.getPlane());
			Map<String, Integer> out = new LinkedHashMap<>();
			out.put(landing.key(), n);
			return out;
		}

		/**
		 * The landings recorded under {@code key} when they show it's separate: enough of them, on tiles none
		 * recorded under another key landed on. Null otherwise, so a random landing area isn't narrowed down to the
		 * few tiles one way happened to hit.
		 */
		private static Map<String, Integer> apart(Map<String, Map<String, Integer>> byKey, String key)
		{
			Map<String, Integer> own = key == null ? null : byKey.get(key);
			if (own == null || count(own) < SEPARATE_AFTER || byKey.size() < 2)
			{
				return null;
			}
			for (Map.Entry<String, Map<String, Integer>> e : byKey.entrySet())
			{
				if (!e.getKey().equals(key) && !Collections.disjoint(e.getValue().keySet(), own.keySet()))
				{
					return null;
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
	/**
	 * The way in's scenery model rendered as a small PNG, in Base64. Not stored: it's drawn again when the route is
	 * used, and kept the routes small enough for the profile to sync.
	 */
	transient String icon;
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
	/**
	 * The camera as the player became free after the last arrival: where it looked, from their tile's centre in local
	 * units (it's still catching up after a balance), and the pitch the game held it at least at near higher ground,
	 * in 2048ths of a turn (followed every cycle, so known even under the player's own; 0 in stores from before).
	 * Clicks before then don't work, so its ease starts there.
	 */
	int[] freeFocus;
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

	static int count(Map<?, Integer> landings)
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
