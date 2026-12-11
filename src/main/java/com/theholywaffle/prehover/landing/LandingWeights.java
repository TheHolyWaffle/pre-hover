package com.theholywaffle.prehover.landing;

import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.Tile;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Weights per landing tile: the histogram, plus a small prior for reachable tiles inside the bounding box of the seen
 * ones, which a random landing could plausibly hit too.
 */
public final class LandingWeights
{
	/** Weight of a tile never landed on, relative to one landing. */
	public static final double PRIOR = 0.5;

	private LandingWeights()
	{
	}

	public static Map<Tile, Double> of(Destination d)
	{
		return of(d.getLandings(), d.getBlocked(), d.getGround().keySet());
	}

	/** {@code blocked} and {@code surveyed} are tile keys; an unsurveyed tile gets no prior, since it may be a wall. */
	public static Map<Tile, Double> of(Map<String, Integer> landings, Set<String> blocked, Set<String> surveyed)
	{
		Map<Tile, Double> weights = new LinkedHashMap<>();
		int minX = Integer.MAX_VALUE;
		int minY = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE;
		int maxY = Integer.MIN_VALUE;
		int plane = 0;
		for (Map.Entry<String, Integer> e : landings.entrySet())
		{
			Tile t = Tile.parse(e.getKey());
			weights.put(t, (double) e.getValue());
			minX = Math.min(minX, t.getX());
			minY = Math.min(minY, t.getY());
			maxX = Math.max(maxX, t.getX());
			maxY = Math.max(maxY, t.getY());
			plane = t.getPlane();
		}
		for (int x = minX; x <= maxX; x++)
		{
			for (int y = minY; y <= maxY; y++)
			{
				Tile t = new Tile(x, y, plane);
				if (!weights.containsKey(t) && surveyed.contains(t.key()) && !blocked.contains(t.key()))
				{
					weights.put(t, PRIOR);
				}
			}
		}
		return weights;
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
