package com.theholywaffle.prehover.landing;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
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
	static final double SAFE_SHARE = 0.95;
	/** How much weaker a copy at the area's edge is drawn than one at its middle. */
	static final double EDGE_FADE = 0.9;
	/** How much further, in px, a target with utility 0 counts than the nearest one. */
	static final double DETOUR_PX = 100;
	/** Grid cells for finding where travel is least, ever finer around it, in px. */
	private static final int[] TRAVEL_CELLS = {16, 6, 3};
	/** Spots this many px of mean travel from the least are as good, in px. */
	static final float TRAVEL_SLACK = 2;
	/** Keep to the same landings while their weight is at least this share of the best spot's. */
	static final double STICKY_SHARE = 0.5;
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

	/** What to show: where to aim, the landings it's for, the region that hits from all of them, and its coverage. */
	@Value
	public static class Pick
	{
		Point2D aim;
		long landings;
		Shape region;
		double coverage;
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
		/** Per cell: the landings, as bits by index, it hits a target from with the margin kept. First 64 only. */
		@Getter(AccessLevel.NONE)
		private final long[] hits;
		@Getter(AccessLevel.NONE)
		private final double total;
		/** The cells about as good as {@code aim}. */
		@Getter(AccessLevel.NONE)
		private final boolean[] region;

		/** The weighted utility of clicking (x, y) with the margin kept, as the aim was chosen; 0 off the grid. */
		double scoreAt(Point2D p)
		{
			int i = grid.index(p.getX(), p.getY());
			return i < 0 ? 0 : scores[i];
		}

		/** This result's grid area in cells of at least {@code cell} px. */
		private Grid coarser(int cell)
		{
			return Grid.over(grid.bounds(), Math.max(cell, grid.cellSize()));
		}

		/**
		 * Per landing with a weight, as {@link #best}, 1 for targets at the middle of all landings' targets, down to
		 * 1 - EDGE_FADE for the furthest.
		 */
		private static double[] fades(List<Landing> landings, Shape[] best)
		{
			double[][] centres = new double[landings.size()][];
			double weight = 0;
			double mx = 0;
			double my = 0;
			for (int i = 0; i < centres.length; i++)
			{
				if (best[i] == null)
				{
					continue;
				}
				Rectangle2D b = best[i].getBounds2D();
				centres[i] = new double[]{b.getCenterX(), b.getCenterY()};
				weight += landings.get(i).getWeight();
				mx += landings.get(i).getWeight() * b.getCenterX();
				my += landings.get(i).getWeight() * b.getCenterY();
			}
			double cx = mx / weight;
			double cy = my / weight;
			double furthest = 0;
			for (double[] c : centres)
			{
				if (c != null)
				{
					furthest = Math.max(furthest, Math.hypot(c[0] - cx, c[1] - cy));
				}
			}
			double[] fade = new double[centres.length];
			for (int i = 0; i < fade.length; i++)
			{
				fade[i] = centres[i] == null || furthest <= 0 ? 1
					: 1 - EDGE_FADE * Math.hypot(centres[i][0] - cx, centres[i][1] - cy) / furthest;
			}
			return fade;
		}

		/**
		 * Where the mouse has the least far to go, on average over the landings, to be on a target once the player has
		 * landed: per cell, the weighted mean distance to the nearest target from each landing (none when already on
		 * one), with a less good target counted as {@link #DETOUR_PX} further. The cells within {@link #TRAVEL_SLACK} of
		 * the least, as a shape. It sits in the middle of the targets seen from every landing, between them as readily
		 * as on one. Null when no landing has a target in view.
		 */
		public Shape leastTravel()
		{
			List<double[][]> edges = new ArrayList<>();
			List<double[]> detours = new ArrayList<>();
			List<Double> weights = new ArrayList<>();
			for (Landing l : landings)
			{
				if (l.getWeight() <= 0 || l.getCandidates().isEmpty())
				{
					continue;
				}
				double[][] e = new double[l.getCandidates().size()][];
				double[] d = new double[e.length];
				for (int j = 0; j < e.length; j++)
				{
					e[j] = edges(l.getCandidates().get(j).getShape());
					d[j] = (1 - l.getCandidates().get(j).getUtility()) * DETOUR_PX;
				}
				edges.add(e);
				detours.add(d);
				weights.add(l.getWeight() / total);
			}
			if (edges.isEmpty())
			{
				return null;
			}
			// Mean travel changes by at most 1 px a px, so a cell can only hold a spot within the slack of the least if
			// its own travel is within the slack plus its half-diagonal: work it out ever more finely, only there.
			Grid grid = coarser(TRAVEL_CELLS[0]);
			float[] travel = null;
			float least = Float.POSITIVE_INFINITY;
			for (int level = 0; level < TRAVEL_CELLS.length; level++)
			{
				travel = travel(grid, edges, detours, weights);
				least = Float.POSITIVE_INFINITY;
				for (float t : travel)
				{
					least = Math.min(least, t);
				}
				if (level == TRAVEL_CELLS.length - 1)
				{
					break;
				}
				Rectangle window = null;
				for (int i = 0; i < travel.length; i++)
				{
					if (travel[i] <= least + TRAVEL_SLACK + grid.cellSize() * 0.75f)
					{
						Rectangle cell = new Rectangle((int) grid.x(i) - grid.cellSize(), (int) grid.y(i) - grid.cellSize(),
							2 * grid.cellSize(), 2 * grid.cellSize());
						window = window == null ? cell : window.union(cell);
					}
				}
				grid = Grid.over(window, TRAVEL_CELLS[level + 1]);
			}
			// Drawn as the hull of the close cells: smooth where the cells would show as steps. One target's mean
			// travel is convex, so its close spots are too.
			List<double[]> corners = new ArrayList<>();
			double half = grid.cellSize() / 2.0;
			for (int i = 0; i < travel.length; i++)
			{
				if (travel[i] <= least + TRAVEL_SLACK)
				{
					for (double[] d : new double[][]{{-half, -half}, {half, -half}, {half, half}, {-half, half}})
					{
						corners.add(new double[]{grid.x(i) + d[0], grid.y(i) + d[1]});
					}
				}
			}
			double[][] hull = hull(corners);
			Path2D.Double shape = new Path2D.Double();
			shape.moveTo(hull[0][0], hull[0][1]);
			for (int i = 1; i < hull.length; i++)
			{
				shape.lineTo(hull[i][0], hull[i][1]);
			}
			shape.closePath();
			return shape;
		}

		/** Per cell of {@code grid}, the weighted mean distance to the nearest target, detours included. */
		private float[] travel(Grid grid, List<double[][]> edges, List<double[]> detours, List<Double> weights)
		{
			float[] travel = new float[grid.size()];
			for (int i = 0; i < travel.length; i++)
			{
				double x = grid.x(i);
				double y = grid.y(i);
				double sum = 0;
				for (int l = 0; l < edges.size(); l++)
				{
					double nearest = Double.POSITIVE_INFINITY;
					for (int j = 0; j < edges.get(l).length; j++)
					{
						nearest = Math.min(nearest, distance(edges.get(l)[j], x, y) + detours.get(l)[j]);
					}
					sum += weights.get(l) * nearest;
				}
				travel[i] = (float) sum;
			}
			return travel;
		}

		/**
		 * The targets seen from every landing, to draw stacked and see-through: each landing's best ones, as strong as
		 * the landing is likely relative to the likeliest, and weaker the further they are from the middle of all of
		 * them, down to {@code 1 - }{@link #EDGE_FADE} at the furthest, so the stack is most solid in the area's
		 * middle.
		 */
		public List<Copy> copies()
		{
			Shape[] best = new Shape[landings.size()];
			double likeliest = 0;
			for (int i = 0; i < best.length; i++)
			{
				Landing l = landings.get(i);
				likeliest = Math.max(likeliest, l.getWeight());
				best[i] = l.getWeight() > 0 ? best(l) : null;
			}
			double[] fade = fades(landings, best);
			List<Copy> out = new ArrayList<>();
			for (int i = 0; i < best.length; i++)
			{
				if (best[i] != null)
				{
					out.add(new Copy(best[i], landings.get(i).getWeight() / likeliest * fade[i]));
				}
			}
			return out;
		}

		/** Which landings clicking {@code p} hits from, a bit per index (the first 64), as {@link #pick} takes them. */
		public long hitsAt(Point2D p)
		{
			int i = grid.index(p.getX(), p.getY());
			return i < 0 ? 0 : hits[i];
		}

		/**
		 * What to show, given the last pick's aim and landings (null and 0 at first). Several spots about as good,
		 * each hitting from a different few landings, would take turns being the best while the camera turns, and the
		 * region would hop between them. So a pick keeps to the same landings until the best is clearly better (by
		 * {@link #STICKY_SHARE}), and its region and coverage are those landings', whatever else its aim happens to
		 * hit. Where the camera leaves no spot hitting from all of them, the least landed-on goes first, which only
		 * grows the region.
		 */
		public Pick pick(Point2D last, long lastLandings)
		{
			long best = hitsAt(aim);
			long set = lastLandings;
			while (set != 0 && !reachable(set))
			{
				set &= ~(1L << leastLanded(set));
			}
			if (set == 0 || weight(set) < STICKY_SHARE * weight(best))
			{
				set = best;
			}
			Point2D p;
			if (last != null && (hitsAt(last) & set) == set)
			{
				p = last;
			}
			else if (set == best)
			{
				p = aim;
			}
			else
			{
				boolean[] cells = new boolean[hits.length];
				for (int i = 0; i < hits.length; i++)
				{
					cells[i] = (hits[i] & set) == set;
				}
				p = grid.pole(cells);
			}
			double hit = 0;
			for (int i = 0; i < Math.min(landings.size(), Long.SIZE); i++)
			{
				if ((set & 1L << i) != 0)
				{
					hit += landings.get(i).getWeight() * utilityAt(landings.get(i), p.getX(), p.getY());
				}
			}
			return new Pick(p, set, safeRegion(p, set), set == 0 ? coverage : hit / total);
		}

		private boolean reachable(long set)
		{
			for (long h : hits)
			{
				if ((h & set) == set)
				{
					return true;
				}
			}
			return false;
		}

		private double weight(long set)
		{
			double w = 0;
			for (int i = 0; i < Math.min(landings.size(), Long.SIZE); i++)
			{
				if ((set & 1L << i) != 0)
				{
					w += landings.get(i).getWeight();
				}
			}
			return w;
		}

		/** The landing in {@code set} with the least weight. */
		private int leastLanded(long set)
		{
			int least = Long.numberOfTrailingZeros(set);
			for (int i = least; i < Math.min(landings.size(), Long.SIZE); i++)
			{
				if ((set & 1L << i) != 0 && landings.get(i).getWeight() < landings.get(least).getWeight())
				{
					least = i;
				}
			}
			return least;
		}


		/**
		 * Everywhere that hits, from every landing {@code p} hits from, a target at least as good: made of the
		 * clickboxes themselves, so its edges are as smooth as theirs. The safe cells when {@code p} hits nothing.
		 */
		public Shape safeRegion(Point2D p)
		{
			return safeRegion(p, -1L);
		}

		/** As {@link #safeRegion(Point2D)}, over the landings in {@code set} only (beyond the 64th, all). */
		private Shape safeRegion(Point2D p, long set)
		{
			Area safe = null;
			for (int i = 0; i < landings.size(); i++)
			{
				Landing l = landings.get(i);
				boolean in = i >= Long.SIZE || (set & 1L << i) != 0;
				double hit = !in || l.getWeight() <= 0 ? 0 : utilityAt(l, p.getX(), p.getY());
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

	/**
	 * The edges of {@code s}'s convex hull, four numbers each: x1, y1, x2, y2. Plenty for how far the mouse has to go,
	 * and far fewer edges than a clickbox.
	 */
	private static double[] edges(Shape s)
	{
		List<double[]> points = new ArrayList<>();
		double[] c = new double[6];
		for (PathIterator it = s.getPathIterator(null, 1); !it.isDone(); it.next())
		{
			int type = it.currentSegment(c);
			if (type == PathIterator.SEG_MOVETO || type == PathIterator.SEG_LINETO)
			{
				points.add(new double[]{c[0], c[1]});
			}
		}
		double[][] hull = hull(points);
		int corners = hull.length;
		double[] flat = new double[corners * 4];
		for (int i = 0; i < corners; i++)
		{
			double[] a = hull[i];
			double[] b = hull[(i + 1) % Math.max(1, corners)];
			flat[i * 4] = a[0];
			flat[i * 4 + 1] = a[1];
			flat[i * 4 + 2] = b[0];
			flat[i * 4 + 3] = b[1];
		}
		return flat;
	}

	/** The convex hull of {@code points}, corners in order. */
	static double[][] hull(List<double[]> points)
	{
		points.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
		int n = points.size();
		double[][] hull = new double[2 * n][];
		int k = 0;
		for (int i = 0; i < n; i++)
		{
			while (k >= 2 && cross(hull[k - 2], hull[k - 1], points.get(i)) <= 0)
			{
				k--;
			}
			hull[k++] = points.get(i);
		}
		for (int i = n - 2, lower = k + 1; i >= 0; i--)
		{
			while (k >= lower && cross(hull[k - 2], hull[k - 1], points.get(i)) <= 0)
			{
				k--;
			}
			hull[k++] = points.get(i);
		}
		// The last point repeats the first.
		return Arrays.copyOf(hull, Math.max(1, k - 1));
	}

	private static double cross(double[] o, double[] a, double[] b)
	{
		return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
	}

	/** From (x, y) to the nearest point of the shape {@code edges} outline: 0 inside it (even-odd). */
	private static double distance(double[] edges, double x, double y)
	{
		boolean inside = false;
		double nearest = Double.POSITIVE_INFINITY;
		for (int i = 0; i < edges.length; i += 4)
		{
			double x1 = edges[i];
			double y1 = edges[i + 1];
			double x2 = edges[i + 2];
			double y2 = edges[i + 3];
			if (y1 > y != y2 > y && x < (x2 - x1) * (y - y1) / (y2 - y1) + x1)
			{
				inside = !inside;
			}
			nearest = Math.min(nearest, Line2D.ptSegDistSq(x1, y1, x2, y2, x, y));
		}
		return inside ? 0 : Math.sqrt(nearest);
	}

	/** The landing's candidates with the best utility, as one shape; null when it has none. */
	private static Shape best(Landing l)
	{
		double utility = 0;
		for (Candidate c : l.getCandidates())
		{
			utility = Math.max(utility, c.getUtility());
		}
		Shape only = null;
		Area union = null;
		for (Candidate c : l.getCandidates())
		{
			if (c.getUtility() < utility)
			{
				continue;
			}
			if (only == null)
			{
				only = c.getShape();
			}
			else
			{
				if (union == null)
				{
					union = new Area(only);
				}
				union.add(new Area(c.getShape()));
			}
		}
		return union != null ? union : only;
	}

	/** One target as seen from one landing, and how strongly to draw it, from 0 to 1. */
	@Value
	public static class Copy
	{
		Shape shape;
		double strength;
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
		long[] hits = new long[grid.size()];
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
				if (li < Long.SIZE)
				{
					hits[j] |= 1L << li;
				}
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
		return new Result(aim, score(landings, aim.getX(), aim.getY()) / total, landings, grid, scores, hits, total,
			region);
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
