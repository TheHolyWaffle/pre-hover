package com.theholywaffle.prehover.landing;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Point2D;
import java.util.List;
import lombok.Value;

/**
 * Finds one screen point that hits a target from as many landing tiles as possible (see landing-area.md): the exact
 * intersection of every tile's clickboxes if there is one, else the best weighted coverage on a coarse grid, and in
 * either case the point furthest from the region's edge.
 */
public final class LandingArea
{
	/** Grid cells for the coverage search, in px. */
	static final int COVERAGE_CELL = 3;
	/** Grid cells for finding the pole of inaccessibility of an exact region, in px. */
	static final int POLE_CELL = 2;
	/** Cells within this share of the best score form the safe region. */
	public static final double SAFE_SHARE = 0.95;
	/** Coarsen the grid beyond this many cells, so a huge region can't cost much. */
	private static final int MAX_CELLS = 20000;

	private LandingArea()
	{
	}

	/** Where target object {@code j} would be clicked from one landing tile, and how good a pick it is there. */
	@Value
	public static class Candidate
	{
		Shape shape;
		/** 1 for the nearest equivalent object, less for ones that need extra walking. */
		double utility;
	}

	/** One landing tile: how often it's landed on (plus prior), and its candidates. */
	@Value
	public static class Landing
	{
		double weight;
		List<Candidate> candidates;
	}

	@Value
	public static class Result
	{
		Point2D aim;
		/** Weighted share of landings where clicking {@code aim} hits a target, scaled by utility. */
		double coverage;
		/** Every point about as good as {@code aim}. */
		Shape safeRegion;
	}

	/** Null when no landing has anything on screen. */
	public static Result solve(List<Landing> landings)
	{
		double total = 0;
		Area exact = null;
		Rectangle bounds = null;
		for (Landing l : landings)
		{
			if (l.getWeight() <= 0)
			{
				continue;
			}
			total += l.getWeight();
			Area any = new Area();
			for (Candidate c : l.getCandidates())
			{
				any.add(new Area(c.getShape()));
			}
			bounds = bounds == null ? any.getBounds() : bounds.union(any.getBounds());
			if (exact == null)
			{
				exact = any;
			}
			else
			{
				exact.intersect(any);
			}
		}
		if (exact == null || bounds == null || bounds.isEmpty())
		{
			return null;
		}
		if (!exact.isEmpty())
		{
			Grid grid = Grid.over(exact.getBounds(), POLE_CELL);
			boolean[] inside = new boolean[grid.size()];
			for (int i = 0; i < inside.length; i++)
			{
				inside[i] = exact.contains(grid.x(i), grid.y(i));
			}
			Point2D aim = grid.pole(inside);
			if (aim == null)
			{
				// Thinner than a cell: any point of it will do.
				Rectangle b = exact.getBounds();
				aim = new Point2D.Double(b.getCenterX(), b.getCenterY());
			}
			return new Result(aim, score(landings, aim.getX(), aim.getY()) / total, exact);
		}

		Grid grid = Grid.over(bounds, Math.max(COVERAGE_CELL,
			(int) Math.ceil(Math.sqrt((double) bounds.width * bounds.height / MAX_CELLS))));
		double[] scores = new double[grid.size()];
		double best = 0;
		for (int i = 0; i < scores.length; i++)
		{
			scores[i] = score(landings, grid.x(i), grid.y(i));
			best = Math.max(best, scores[i]);
		}
		if (best <= 0)
		{
			return null;
		}
		boolean[] safe = new boolean[scores.length];
		for (int i = 0; i < scores.length; i++)
		{
			safe[i] = scores[i] >= SAFE_SHARE * best;
		}
		Point2D aim = grid.pole(safe);
		return new Result(aim, score(landings, aim.getX(), aim.getY()) / total, grid.area(safe));
	}

	/** Weighted utility of clicking (x, y): per landing, the best candidate it hits. */
	public static double score(List<Landing> landings, double x, double y)
	{
		double s = 0;
		for (Landing l : landings)
		{
			double best = 0;
			for (Candidate c : l.getCandidates())
			{
				if (c.getUtility() > best && c.getShape().contains(x, y))
				{
					best = c.getUtility();
				}
			}
			s += l.getWeight() * best;
		}
		return s;
	}
}
