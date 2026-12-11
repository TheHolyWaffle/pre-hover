package com.theholywaffle.prehover.landing;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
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
 * so the aim keeps clear of every clickbox's edge where the clickbox is big enough. The region shown is built from the
 * clickboxes themselves, without the margin.
 */
public final class LandingArea
{
	/** Grid cells, in px. */
	static final int CELL = 2;
	/** Cells within this share of the best score are as good as the best. */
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
		@Getter(AccessLevel.NONE)
		private final List<Landing> landings;
		@Getter(AccessLevel.NONE)
		private final Grid grid;
		@Getter(AccessLevel.NONE)
		private final double[] scores;
		/** The cells about as good as {@code aim}. */
		@Getter(AccessLevel.NONE)
		private final boolean[] region;

		/** The weighted utility of clicking (x, y) with the margin kept, as the aim was chosen; 0 off the grid. */
		public double scoreAt(Point2D p)
		{
			int i = grid.index(p.getX(), p.getY());
			return i < 0 ? 0 : scores[i];
		}

		/**
		 * Everywhere that hits, from every landing {@code p} hits from, a target at least as good: made of the
		 * clickboxes themselves, so its edges are as smooth as theirs. The safe cells when {@code p} hits nothing.
		 */
		public Shape safeRegion(Point2D p)
		{
			Area safe = null;
			for (Landing l : landings)
			{
				double hit = l.getWeight() <= 0 ? 0 : utilityAt(l, p.getX(), p.getY());
				if (hit <= 0)
				{
					continue;
				}
				Area any = new Area();
				for (Candidate c : l.getCandidates())
				{
					if (c.getUtility() >= hit)
					{
						any.add(new Area(c.getShape()));
					}
				}
				if (safe == null)
				{
					safe = any;
				}
				else
				{
					safe.intersect(any);
				}
			}
			return safe == null ? grid.area(region) : safe;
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
		// Per cell: how many landings cover it, so far.
		int[] covering = new int[grid.size()];
		// Per cell: the landing it was last touched for, and that landing's best utility there.
		int[] touchedBy = new int[grid.size()];
		Arrays.fill(touchedBy, -1);
		double[] best = new double[grid.size()];
		int[] touched = new int[grid.size()];
		int counted = 0;
		for (int li = 0; li < landings.size(); li++)
		{
			Landing l = landings.get(li);
			if (l.getWeight() <= 0)
			{
				continue;
			}
			counted++;
			int n = 0;
			for (Candidate c : l.getCandidates())
			{
				for (int j : aimable(grid, c.getShape()))
				{
					if (touchedBy[j] != li)
					{
						touchedBy[j] = li;
						best[j] = 0;
						touched[n++] = j;
					}
					best[j] = Math.max(best[j], c.getUtility());
				}
			}
			// Only the cells this landing covers change: elsewhere it adds nothing and covers nothing.
			for (int k = 0; k < n; k++)
			{
				int j = touched[k];
				scores[j] += l.getWeight() * best[j];
				covering[j]++;
			}
		}
		boolean[] everywhere = new boolean[grid.size()];
		for (int i = 0; i < everywhere.length; i++)
		{
			everywhere[i] = covering[i] == counted;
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
		return new Result(aim, score(landings, aim.getX(), aim.getY()) / total, landings, grid, scores, region);
	}

	/** The cells of {@code grid} at least {@link #MARGIN} inside {@code shape}, as indexes. */
	private static int[] aimable(Grid grid, Shape shape)
	{
		Grid window = grid.within(shape.getBounds());
		boolean[] aimable = window.inset(window.mask(shape), MARGIN);
		int n = 0;
		for (boolean b : aimable)
		{
			n += b ? 1 : 0;
		}
		int[] cells = new int[n];
		n = 0;
		for (int i = 0; i < aimable.length; i++)
		{
			if (aimable[i])
			{
				cells[n++] = grid.index(window.x(i), window.y(i));
			}
		}
		return cells;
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
			s += l.getWeight() * utilityAt(l, x, y);
		}
		return s;
	}

	/** The best utility of the candidates of {@code l} that (x, y) hits; 0 when none. */
	private static double utilityAt(Landing l, double x, double y)
	{
		double best = 0;
		for (Candidate c : l.getCandidates())
		{
			if (c.getUtility() > best && c.getShape().contains(x, y))
			{
				best = c.getUtility();
			}
		}
		return best;
	}
}
