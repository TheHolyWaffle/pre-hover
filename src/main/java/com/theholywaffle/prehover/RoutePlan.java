package com.theholywaffle.prehover;

import com.theholywaffle.prehover.landing.LandingWeights;
import com.theholywaffle.prehover.projection.FocalPointModel;
import com.theholywaffle.prehover.projection.PlacedModel;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.Tile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Value;
import net.runelite.api.Perspective;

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
		/** The whole models in the same frame, when seen this session; null otherwise. */
		List<PlacedModel> models;
		/** A marked tile rather than an object. */
		boolean tile;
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

	/** Landing tile → weight, as {@link LandingWeights#of(Map, java.util.Set, java.util.Set)}. */
	Map<Tile, Double> weights;
	List<Shape3d> snapshots;
	List<Landing> landings;
	/** As {@link Destination#getStandIn()}, when the camera eases from there rather than snapping; else null. */
	int[] standIn;
	/** As {@link Destination#getFreeFocus()}, when the camera eases from there rather than snapping; else null. */
	int[] freeFocus;

	/**
	 * {@code landings}: tile key → landings of the route, as {@link RouteBook.Route#getLandings()}. {@code models}: an
	 * object's models as {@link Shape3d#getModels()} has them, or null.
	 */
	static RoutePlan of(Destination d, Map<String, Integer> landings, Target target,
		Function<ObjectSnapshot, List<PlacedModel>> models)
	{
		Map<Tile, Double> weights = LandingWeights.of(landings, d.getBlocked(), d.getGround().keySet());
		List<ObjectSnapshot> objects = new ArrayList<>();
		List<Shape3d> snapshots = new ArrayList<>();
		for (ObjectSnapshot o : target.getObjects())
		{
			if (o.hasShape())
			{
				objects.add(o);
				snapshots.add(new Shape3d(o.getRef(), points(o.getPoints()), models.apply(o), o.isTile()));
			}
		}
		Tile mostLanded = Destination.mostLanded(landings);
		int defaultGround = mostLanded == null ? 0 : d.getGround().getOrDefault(mostLanded.key(), 0);
		List<Landing> plan = new ArrayList<>();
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
			plan.add(new Landing(landing, e.getValue(),
				d.getGround().getOrDefault(landing.key(), defaultGround), utility));
		}
		int[] standIn = d.getStandIn();
		boolean standInEases = standIn != null && (standIn[0] != 0 || standIn[1] != 0) && FocalPointModel.eases(
			standIn[0] * Perspective.LOCAL_TILE_SIZE, standIn[1] * Perspective.LOCAL_TILE_SIZE);
		int[] free = d.getFreeFocus();
		return new RoutePlan(weights, snapshots, plan, standInEases ? standIn : null,
			free != null && FocalPointModel.eases(free[0], free[1]) ? free : null);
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
