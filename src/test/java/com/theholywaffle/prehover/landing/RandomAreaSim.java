package com.theholywaffle.prehover.landing;

import com.theholywaffle.prehover.route.Tile;
import java.awt.Polygon;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * A 2x2 herb patch seen from a random 5x5 landing area, orthographic, camera on the landing: how often the aim worked
 * out from a few seen landings really hits, over every tile of the area.
 */
final class RandomAreaSim
{
	static final int AREA = 5;
	static final double SCALE = 0.35;
	static final double YAW = 0.6;
	static final double PITCH = 0.85;
	/** The patch, south-west corner, relative to the area's south-west tile. */
	static final int PATCH_X = 1;
	static final int PATCH_Y = 7;

	/** The patch's clickbox with the camera on tile (x, y) of the area. */
	static Shape patch(int x, int y)
	{
		double cx = (PATCH_X + 1 - x) * 128.0;
		double cy = (PATCH_Y + 1 - y) * 128.0;
		Polygon p = new Polygon();
		for (double[] c : new double[][]{{-128, -128}, {128, -128}, {128, 128}, {-128, 128}})
		{
			double wx = cx + c[0];
			double wy = cy + c[1];
			double rx = wx * Math.cos(YAW) - wy * Math.sin(YAW);
			double ry = wx * Math.sin(YAW) + wy * Math.cos(YAW);
			p.addPoint((int) Math.round(425 + SCALE * rx), (int) Math.round(300 - SCALE * ry * Math.sin(PITCH)));
		}
		return p;
	}

	/** Landings as the plugin builds them from tile weights. */
	static List<LandingArea.Landing> landings(Map<Tile, Double> weights)
	{
		List<LandingArea.Landing> out = new ArrayList<>();
		for (Map.Entry<Tile, Double> e : weights.entrySet())
		{
			int x = e.getKey().getX();
			int y = e.getKey().getY();
			if (x < -1 || y < -1 || x > AREA || y > AREA)
			{
				continue;
			}
			out.add(new LandingArea.Landing(e.getValue(), List.of(new LandingArea.Candidate(patch(x, y), 1))));
		}
		return out;
	}

	/** The share of the whole area's tiles from which clicking {@code aim} hits. */
	static double trueHitRate(Point2D aim)
	{
		int hits = 0;
		for (int x = 0; x < AREA; x++)
		{
			for (int y = 0; y < AREA; y++)
			{
				hits += patch(x, y).contains(aim) ? 1 : 0;
			}
		}
		return hits / (double) (AREA * AREA);
	}

	/** The best true hit rate any screen point gets, by brute force. */
	static double bestPossible()
	{
		double best = 0;
		for (int x = 0; x < 850; x += 2)
		{
			for (int y = 0; y < 617; y += 2)
			{
				best = Math.max(best, trueHitRate(new Point2D.Double(x, y)));
			}
		}
		return best;
	}

	/** Mean true hit rate over {@code trials} draws of {@code seen} landings. */
	static double meanHitRate(int seen, int trials, long seed)
	{
		Random random = new Random(seed);
		Set<String> surveyed = new HashSet<>();
		for (int x = -3; x < AREA + 3; x++)
		{
			for (int y = -3; y < AREA + 3; y++)
			{
				surveyed.add(new Tile(x, y, 0).key());
			}
		}
		double sum = 0;
		for (int t = 0; t < trials; t++)
		{
			Map<String, Integer> histogram = new LinkedHashMap<>();
			for (int i = 0; i < seen; i++)
			{
				histogram.merge(new Tile(random.nextInt(AREA), random.nextInt(AREA), 0).key(), 1, Integer::sum);
			}
			LandingArea.Result r = LandingArea.solve(landings(LandingWeights.of(histogram, Set.of(), surveyed)));
			sum += trueHitRate(r.getAim());
		}
		return sum / trials;
	}
}
