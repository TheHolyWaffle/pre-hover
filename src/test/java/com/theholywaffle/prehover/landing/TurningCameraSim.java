package com.theholywaffle.prehover.landing;

import java.awt.Polygon;
import java.awt.Shape;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/** A thin shelf seen from the Farming cape's landing tiles while the camera turns; orthographic. */
final class TurningCameraSim
{
	static final int[][] LANDINGS = {{1249, 3726, 3}, {1249, 3724, 2}, {1247, 3725, 3}, {1248, 3726, 3},
		{1248, 3724, 3}, {1249, 3725, 5}, {1247, 3726, 4}, {1248, 3725, 1}, {1241, 3729, 1}};
	static final double SHELF_X = 1246;
	static final double SHELF_Y = 3733;
	static final double SCALE = 0.5;
	static final double PITCH = 0.85;

	/** The shelf's clickbox with the camera on {@code landing}: a 128 x 24 x 160 slab along x. */
	static Shape shelf(int[] landing, double yaw)
	{
		double cx = (SHELF_X - landing[0]) * 128;
		double cy = (SHELF_Y - landing[1]) * 128;
		List<double[]> pts = new ArrayList<>();
		for (double dx : new double[]{-64, 64})
		{
			for (double dy : new double[]{-12, 12})
			{
				for (double z : new double[]{0, 160})
				{
					double x = cx + dx;
					double y = cy + dy;
					double rx = x * Math.cos(yaw) - y * Math.sin(yaw);
					double ry = x * Math.sin(yaw) + y * Math.cos(yaw);
					pts.add(new double[]{425 + SCALE * rx, 300 - SCALE * (ry * Math.sin(PITCH) + z * Math.cos(PITCH))});
				}
			}
		}
		return hull(pts);
	}

	static List<LandingArea.Landing> landings(double yaw)
	{
		List<LandingArea.Landing> out = new ArrayList<>();
		for (int[] l : LANDINGS)
		{
			out.add(new LandingArea.Landing(l[2], List.of(new LandingArea.Candidate(shelf(l, yaw), 1))));
		}
		return out;
	}

	private static double outside(Rectangle2D r, double x, double y)
	{
		double ox = Math.max(0, Math.max(r.getMinX() - x, x - r.getMaxX()));
		double oy = Math.max(0, Math.max(r.getMinY() - y, y - r.getMaxY()));
		return Math.hypot(ox, oy);
	}

	private static Polygon hull(List<double[]> pts)
	{
		Polygon p = new Polygon();
		for (double[] corner : LandingArea.hull(pts))
		{
			p.addPoint((int) Math.round(corner[0]), (int) Math.round(corner[1]));
		}
		return p;
	}

	/**
	 * Sweeps the yaw: how far the shown region's last centre, moved along with the shelves, ends up outside the region at
	 * worst (a hop), the mean coverage, and the yaw of the worst hop.
	 */
	static double[] sweep(double from, double to, double step)
	{
		Point2D last = null;
		long lastHits = 0;
		double[] prev = null;
		double[][] prevShelves = null;
		double worst = 0;
		double worstYaw = Double.NaN;
		double sumCoverage = 0;
		int frames = 0;
		for (double yaw = from; step > 0 ? yaw <= to : yaw >= to; yaw += step)
		{
			LandingArea.Result r = LandingArea.solve(landings(yaw));
			LandingArea.Pick pick = r.pick(last, lastHits);
			last = pick.getAim();
			lastHits = pick.getLandings();
			Rectangle2D b = pick.getRegion().getBounds2D();
			double[] c = {b.getCenterX(), b.getCenterY()};
			double[][] shelves = new double[LANDINGS.length][];
			for (int i = 0; i < LANDINGS.length; i++)
			{
				Rectangle2D s = shelf(LANDINGS[i], yaw).getBounds2D();
				shelves[i] = new double[]{s.getCenterX(), s.getCenterY()};
			}
			if (prev != null)
			{
				// Where the last centre went with the scene; growing around it is no hop.
				double dx = 0;
				double dy = 0;
				for (int i = 0; i < shelves.length; i++)
				{
					dx += (shelves[i][0] - prevShelves[i][0]) / shelves.length;
					dy += (shelves[i][1] - prevShelves[i][1]) / shelves.length;
				}
				double jump = outside(b, prev[0] + dx, prev[1] + dy);
				if (jump > worst)
				{
					worst = jump;
					worstYaw = yaw;
				}
			}
			prevShelves = shelves;
			prev = c;
			sumCoverage += pick.getCoverage();
			frames++;
		}
		return new double[]{worst, sumCoverage / frames, worstYaw};
	}
}
