package com.theholywaffle.prehover.landing;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.util.Arrays;
import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Value;

/**
 * Finds one screen point that hits a target from as many landing tiles as possible (see landing-area.md): the cells
 * every tile's clickboxes cover if there are any, else the cells with the best weighted coverage, and in either case
 * the cell furthest from the region's edge. Each candidate is first drawn onto one grid and shrunk by {@link #MARGIN},
 * so the aim keeps clear of every clickbox's edge where the clickbox is big enough.
 */
public final class LandingArea
{
	/** Grid cells, in px. */
	static final int CELL = 2;
	/** Cells within this share of the best score form the safe region. */
	public static final double SAFE_SHARE = 0.95;
	/** How far inside each candidate's edge to aim, in px: room for camera-model error and hand jitter. */
	public static final int MARGIN = 4;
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

	@Getter
	@AllArgsConstructor(access = AccessLevel.PRIVATE)
	public static final class Result
	{
		private final Point2D aim;
		/** Weighted share of landings where clicking {@code aim} hits a target, scaled by utility. */
		private final double coverage;
		/** Every point about as good as {@code aim}. */
		private final Shape safeRegion;
		@Getter(AccessLevel.NONE)
		private final Grid grid;
		@Getter(AccessLevel.NONE)
		private final double[] scores;

		/** The weighted utility of clicking (x, y) with the margin kept, as the aim was chosen; 0 off the grid. */
		public double scoreAt(Point2D p)
		{
			int i = grid.index(p.getX(), p.getY());
			return i < 0 ? 0 : scores[i];
		}
	}

	/** Null when no landing has anything on screen. */
	public static Result solve(List<Landing> landings)
	{
		double total = 0;
		Rectangle bounds = null;
		for (Landing l : landings)
		{
			if (l.getWeight() <= 0)
			{
				continue;
			}
			total += l.getWeight();
			for (Candidate c : l.getCandidates())
			{
				Rectangle b = c.getShape().getBounds();
				bounds = bounds == null ? b : bounds.union(b);
			}
		}
		if (bounds == null || bounds.isEmpty())
		{
			return null;
		}
		Grid grid = Grid.over(bounds, Math.max(CELL,
			(int) Math.ceil(Math.sqrt((double) bounds.width * bounds.height / MAX_CELLS))));
		double[] scores = new double[grid.size()];
		boolean[] everywhere = new boolean[grid.size()];
		Arrays.fill(everywhere, true);
		for (Landing l : landings)
		{
			if (l.getWeight() <= 0)
			{
				continue;
			}
			double[] best = new double[grid.size()];
			boolean[] any = new boolean[grid.size()];
			for (Candidate c : l.getCandidates())
			{
				Grid window = grid.within(c.getShape().getBounds());
				boolean[] aimable = window.inset(window.mask(c.getShape()), MARGIN);
				for (int i = 0; i < aimable.length; i++)
				{
					if (aimable[i])
					{
						int j = grid.index(window.x(i), window.y(i));
						any[j] = true;
						best[j] = Math.max(best[j], c.getUtility());
					}
				}
			}
			for (int i = 0; i < scores.length; i++)
			{
				scores[i] += l.getWeight() * best[i];
				everywhere[i] &= any[i];
			}
		}

		boolean[] region = everywhere;
		if (!marksAny(everywhere))
		{
			double top = 0;
			for (double s : scores)
			{
				top = Math.max(top, s);
			}
			if (top <= 0)
			{
				return null;
			}
			region = new boolean[scores.length];
			for (int i = 0; i < scores.length; i++)
			{
				region[i] = scores[i] >= SAFE_SHARE * top;
			}
		}
		Point2D aim = grid.pole(region);
		return new Result(aim, score(landings, aim.getX(), aim.getY()) / total, grid.area(region), grid, scores);
	}

	private static boolean marksAny(boolean[] marked)
	{
		for (boolean m : marked)
		{
			if (m)
			{
				return true;
			}
		}
		return false;
	}

	/** Weighted utility of clicking (x, y) on the candidates as they are: per landing, the best one it hits. */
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
