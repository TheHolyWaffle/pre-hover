package com.theholywaffle.prehover.landing;

import com.theholywaffle.prehover.route.Tile;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Weights per landing tile. A destination that has only ever landed on one tile lands there. One that has landed on
 * several lands on a random tile of an area, each as likely as the next: every tile a landing can stand on inside the
 * box around the ones seen counts the same, however often each happened to be hit so far.
 */
public final class LandingWeights
{
	/** With this many landings or more, a tile that has had {@link #FIXED_SHARE} of them is the only one. */
	static final int FIXED_AFTER = 5;
	static final double FIXED_SHARE = 0.8;
	/** A tile landed on once and more than this many tiles from every other is a stray... */
	static final int STRAY_TILES = 3;
	/** ...when the others have at least this many landings between them. */
	static final int STRAY_OTHERS = 5;

	private LandingWeights()
	{
	}

	/**
	 * {@code blocked} and {@code surveyed} are tile keys: a blocked tile can't be landed on, and an unsurveyed one may be
	 * a wall, so neither counts unless it was landed on.
	 */
	public static Map<Tile, Double> of(Map<String, Integer> landings, Set<String> blocked, Set<String> surveyed)
	{
		Map<Tile, Double> weights = new LinkedHashMap<>();
		Tile fixed = fixed(landings);
		if (fixed != null)
		{
			weights.put(fixed, 1.0);
			return weights;
		}
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		int plane = 0;
		for (Map.Entry<String, Integer> e : landings.entrySet())
		{
			Tile t = Tile.parse(e.getKey());
			if (stray(t, e.getValue(), landings))
			{
				continue;
			}
			weights.put(t, 1.0);
			minX = Math.min(minX, t.getX());
			minY = Math.min(minY, t.getY());
			maxX = Math.max(maxX, t.getX());
			maxY = Math.max(maxY, t.getY());
			plane = t.getPlane();
		}
		if (weights.size() < 2)
		{
			return weights;
		}
		for (int x = minX; x <= maxX; x++)
		{
			for (int y = minY; y <= maxY; y++)
			{
				Tile t = new Tile(x, y, plane);
				if (surveyed.contains(t.key()) && !blocked.contains(t.key()))
				{
					weights.put(t, 1.0);
				}
			}
		}
		return weights;
	}

	/**
	 * The one tile a destination lands on when nearly every landing so far was there: a random area spreads them out,
	 * so the few elsewhere were misread arrivals. Null otherwise.
	 */
	private static Tile fixed(Map<String, Integer> landings)
	{
		int total = 0;
		String top = null;
		for (Map.Entry<String, Integer> e : landings.entrySet())
		{
			total += e.getValue();
			if (top == null || e.getValue() > landings.get(top))
			{
				top = e.getKey();
			}
		}
		return top != null && total >= FIXED_AFTER && landings.get(top) >= FIXED_SHARE * total ? Tile.parse(top)
			: null;
	}

	/**
	 * A tile landed on once, far from every other while those have plenty of landings: a misread arrival, not part of
	 * the area. It would stretch the area's box over tiles nobody lands on.
	 */
	private static boolean stray(Tile t, int count, Map<String, Integer> landings)
	{
		if (count > 1)
		{
			return false;
		}
		int others = 0;
		int nearest = Integer.MAX_VALUE;
		for (Map.Entry<String, Integer> e : landings.entrySet())
		{
			Tile o = Tile.parse(e.getKey());
			if (!o.equals(t))
			{
				others += e.getValue();
				nearest = Math.min(nearest, o.getPlane() == t.getPlane() ? o.chebyshev(t) : Integer.MAX_VALUE);
			}
		}
		return others >= STRAY_OTHERS && nearest > STRAY_TILES;
	}

	/** How good object {@code o} is from landing {@code l} when {@code nearest} is the closest equivalent one. */
	public static double utility(Tile l, Tile o, Tile nearest)
	{
		return utility(l.chebyshev(o) - l.chebyshev(nearest));
	}

	/** How good an object is that takes {@code extraTiles} more walking than the nearest equivalent one. */
	public static double utility(double extraTiles)
	{
		// Running covers 2 tiles a tick.
		double extraTicks = extraTiles / 2;
		return 1 / (1 + 0.5 * extraTicks);
	}
}
