package com.theholywaffle.prehover.route;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.Data;

/**
 * How many ticks after each moment of a transition the game took clicks again, for one trigger. The walk before it
 * isn't in here: that differs each time. Stored as JSON.
 */
@Data
public class FreeTicks
{
	/** A moment of a {@link Progress}. */
	public enum From
	{
		START,
		ANIMATION,
		ARRIVAL
	}

	/** Ticks to walk from where the player stands to the nearest of {@code tiles} (tile keys); -1 when unknown. */
	public interface Walk
	{
		int ticks(Collection<String> tiles);
	}

	/** Reads broken ones as null: they're learned again in a few trips, and shouldn't cost the player their routes. */
	static class OrNull implements JsonDeserializer<FreeTicks>
	{
		@Override
		public FreeTicks deserialize(JsonElement json, Type type, JsonDeserializationContext context)
		{
			try
			{
				return context.deserialize(json, type);
			}
			catch (JsonParseException e)
			{
				return null;
			}
		}
	}

	/** A number of ticks counts as the usual one with this share of the counts. */
	static final double USUAL_SHARE = 0.8;
	/** Transitions needed before their ticks say anything about the next: raking a patch takes a different time each. */
	static final int MIN_COUNT = 2;
	/**
	 * No number of ticks counts for more than this. Each other number counted takes one off it, so wrong ones wear out in
	 * a few trips, whatever they came from, and so does a timing that changes.
	 */
	static final int MAX_COUNT = 8;
	/** Tiles remembered to walk up to. */
	static final int MAX_STARTS = 8;
	/** This many ticks after the last step or the click, a walk would have gone on: a late click takes one. */
	static final int STANDING_TICKS = 2;
	/** A transition over this soon after its click isn't counted down to. */
	static final int BRIEF_TICKS = 1;
	/** A transition this many ticks behind what was expected isn't following it: the count ends. */
	static final int MAX_LATE_TICKS = 2;

	/** Moment → ticks from it to the free tick → transitions that took that long, less those that took another time. */
	Map<From, Map<Integer, Integer>> counts = new LinkedHashMap<>();
	/** Tile keys the walk up to it ended on, latest last. Objects only. */
	Set<String> starts = new LinkedHashSet<>();

	/**
	 * Counts a transition that freed the player on {@code free}. The client hung before game tick {@code hitch} (-1 for
	 * never) and may have skipped ticks, so a count across it only adds to one that's there already: a long scene load
	 * skips none mostly, and may be all there is to go by.
	 */
	void add(Progress p, int free, boolean object, int hitch)
	{
		add(From.START, p.getStartTick(), free, hitch);
		add(From.ANIMATION, p.getAnimationTick(), free, hitch);
		add(From.ARRIVAL, p.getArrivalTick(), free, hitch);
		if (object && p.getStart() != null && p.getStartTick() >= 0)
		{
			String key = p.getStart().key();
			starts.remove(key);
			starts.add(key);
			trimStarts();
		}
	}

	/**
	 * Drops the timings from when the arrival's animation was still taken to hold the player to its end, now that they
	 * turn out to be free on {@code free} while it plays. Wearing out one by one, they'd keep the countdown away for up
	 * to 7 trips. Only when there are any, which a later free tick after the arrival shows: ticks from the other
	 * moments may vary for other reasons.
	 */
	void dropLater(Progress p, int free)
	{
		int afterArrival = free - p.getArrivalTick();
		if (counts.getOrDefault(From.ARRIVAL, Map.of()).keySet().stream().anyMatch(ticks -> ticks > afterArrival))
		{
			dropLater(From.START, p.getStartTick(), free);
			dropLater(From.ANIMATION, p.getAnimationTick(), free);
			dropLater(From.ARRIVAL, p.getArrivalTick(), free);
		}
	}

	private void dropLater(From from, int tick, int free)
	{
		if (tick >= 0 && counts.containsKey(from))
		{
			counts.get(from).keySet().removeIf(ticks -> ticks > free - tick && !fits(from, ticks, free - tick));
		}
	}

	private void trimStarts()
	{
		while (starts.size() > MAX_STARTS)
		{
			starts.remove(starts.iterator().next());
		}
	}

	private void add(From from, int tick, int free, int hitch)
	{
		Map<Integer, Integer> c = counts.getOrDefault(from, Map.of());
		boolean contradicts = tick <= hitch && !c.isEmpty() && !c.containsKey(free - tick);
		if (tick >= 0 && !contradicts)
		{
			c = counts.computeIfAbsent(from, k -> new LinkedHashMap<>());
			c.replaceAll((ticks, n) -> fits(from, ticks, free - tick) ? n : Math.min(n, MAX_COUNT) - 1);
			c.values().removeIf(n -> n <= 0);
			c.merge(free - tick, 1, (n, one) -> Math.min(n + one, MAX_COUNT));
		}
	}

	/** Whether {@code counted} ticks don't speak against {@code ticks}: see {@link #usual}. */
	private static boolean fits(From from, int ticks, int counted)
	{
		return Math.abs(ticks - counted) <= (from == From.START ? 1 : 0);
	}

	/** Adds what {@code other} counted. */
	void addAll(FreeTicks other)
	{
		other.counts.forEach((from, c) -> counts.merge(from, c, RouteBook::sum));
		starts.addAll(other.starts);
		trimStarts();
	}

	/** Fills in and drops what a stored one may lack or have wrong. */
	void normalise()
	{
		counts = counts == null ? new LinkedHashMap<>() : counts;
		starts = starts == null ? new LinkedHashSet<>() : starts;
		counts.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);
		counts.values().forEach(c -> c.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null
			|| e.getValue() <= 0));
		starts.removeIf(key -> !Tile.isKey(key));
	}

	/** Forgets what was counted from the start: the way in turned out to have another click, which starts it. */
	void forgetStart()
	{
		counts.remove(From.START);
		starts.clear();
	}

	private int total(From from)
	{
		return Destination.count(counts.getOrDefault(from, Map.of()));
	}

	/**
	 * The usual ticks from {@code from} to the free tick; null when counted too few, or too varied to tell. From the
	 * start, one tick more is the same: the server gets a click made late in a tick on the next one.
	 */
	Integer usual(From from)
	{
		Map<Integer, Integer> c = counts.getOrDefault(from, Map.of());
		Integer usual = null;
		int most = 0;
		if (total(from) < MIN_COUNT)
		{
			return null;
		}
		for (Map.Entry<Integer, Integer> e : c.entrySet())
		{
			int late = from == From.START ? c.getOrDefault(e.getKey() + 1, 0) : 0;
			if (e.getValue() >= late && e.getValue() + late >= USUAL_SHARE * total(from) && e.getValue() > most)
			{
				usual = e.getKey();
				most = e.getValue();
			}
		}
		return usual;
	}

	/**
	 * The tick the transition should free the player on, as known after game tick {@code now}; -1 when there's no
	 * telling, or when it's over right after the click. Counted from the latest moment reached. {@code walk} is only asked
	 * while the player may still be walking up to it.
	 */
	int expected(Progress p, int now, Walk walk)
	{
		Integer fromArrival = usual(From.ARRIVAL);
		if (p.getArrivalTick() >= 0)
		{
			int expected = fromArrival == null ? -1 : p.getArrivalTick() + fromArrival;
			return isBrief(p, expected) || now - expected > MAX_LATE_TICKS ? -1 : expected;
		}
		Integer fromAnimation = usual(From.ANIMATION);
		int expected;
		if (p.getAnimationTick() >= 0 && fromAnimation != null)
		{
			expected = p.getAnimationTick() + fromAnimation;
		}
		else
		{
			Integer fromStart = usual(From.START);
			if (fromStart == null || p.getStartTick() < 0)
			{
				return -1;
			}
			// Once the player stands still they've got to where it starts, on a tile it hasn't started from before.
			boolean walking = !p.isForced() && p.getAnimationTick() < 0
				&& now - p.getStartTick() < STANDING_TICKS;
			int steps = walking ? walk.ticks(starts) : 0;
			if (steps < 0)
			{
				return -1;
			}
			expected = (steps > 0 ? now + steps : p.getStartTick()) + fromStart;
		}
		// Before it's put off for being late: a click that came to nothing would get a countdown for that alone.
		if (isBrief(p, expected))
		{
			return -1;
		}
		// What hasn't been seen yet comes next tick at the earliest: the server got the click a tick later.
		int earliest = expected;
		if (p.getAnimationTick() < 0 && fromAnimation != null
			&& total(From.ANIMATION) >= USUAL_SHARE * total(From.ARRIVAL))
		{
			earliest = Math.max(earliest, now + 1 + fromAnimation);
		}
		earliest = Math.max(earliest, now + 1 + (fromArrival == null ? 0 : fromArrival));
		return earliest - expected > MAX_LATE_TICKS ? -1 : earliest;
	}

	private static boolean isBrief(Progress p, int expected)
	{
		return expected - p.getClickTick() <= BRIEF_TICKS;
	}
}
