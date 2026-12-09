package com.theholywaffle.prehover;

import com.theholywaffle.prehover.landing.LandingWeights;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Value;

/**
 * What predicting a route's targets from their snapshots needs that stays the same while the route is shown: each
 * landing tile with its weight and ground, the snapshots' points, and how good each object is from each tile.
 */
@Value
class RoutePlan
{
	@Value
	static class Shape3d
	{
		/** The landing tile the points are relative to. */
		Tile ref;
		/** {@code [x, y, z]}, as {@link ObjectSnapshot#getPoints()}. */
		List<float[]> points;
	}

	@Value
	static class Landing
	{
		Tile tile;
		double weight;
		/** Absolute; negative is up. */
		int ground;
		/** Per {@link #snapshots} entry. */
		double[] utility;
	}

	/** Landing tile → weight, as {@link LandingWeights#of(Destination)}. */
	Map<Tile, Double> weights;
	List<Shape3d> snapshots;
	List<Landing> landings;

	static RoutePlan of(Destination d, List<Target> targets)
	{
		Map<Tile, Double> weights = LandingWeights.of(d);
		List<ObjectSnapshot> objects = new ArrayList<>();
		List<Shape3d> snapshots = new ArrayList<>();
		for (Target t : targets)
		{
			for (ObjectSnapshot o : t.getObjects())
			{
				if (o.hasShape())
				{
					objects.add(o);
					snapshots.add(new Shape3d(o.getRef(), points(o.getPoints())));
				}
			}
		}
		Tile mostLanded = d.mostLanded();
		int defaultGround = mostLanded == null ? 0 : d.getGround().getOrDefault(mostLanded.key(), 0);
		List<Landing> landings = new ArrayList<>();
		for (Map.Entry<Tile, Double> e : weights.entrySet())
		{
			Tile landing = e.getKey();
			Tile nearest = null;
			for (ObjectSnapshot o : objects)
			{
				if (nearest == null || landing.chebyshev(o.getLocation()) < landing.chebyshev(nearest))
				{
					nearest = o.getLocation();
				}
			}
			double[] utility = new double[objects.size()];
			for (int j = 0; j < utility.length; j++)
			{
				utility[j] = LandingWeights.utility(landing, objects.get(j).getLocation(), nearest);
			}
			landings.add(new Landing(landing, e.getValue(),
				d.getGround().getOrDefault(landing.key(), defaultGround), utility));
		}
		return new RoutePlan(weights, snapshots, landings);
	}

	private static List<float[]> points(int[][] points)
	{
		List<float[]> out = new ArrayList<>(points.length);
		for (int[] p : points)
		{
			out.add(new float[]{p[0], p[1], p[2]});
		}
		return out;
	}
}
