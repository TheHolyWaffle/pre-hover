package com.theholywaffle.prehover.projection;

import java.awt.Shape;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.Perspective;
import net.runelite.api.geometry.SimplePolygon;
import net.runelite.api.model.Jarvis;

/**
 * An object's shape kept for when its scene isn't loaded: a few of its vertices in local units, z being height (negative
 * up). Their convex hull on screen approximates the clickbox.
 */
public final class Snapshot
{
	/** Directions to keep the furthest vertex in; their hull is close to the full model's from any view. */
	public static final int DIRECTIONS = 48;

	private Snapshot()
	{
	}

	/** Every vertex of {@code models}, rotated and placed in the scene as {@link Projector} does it. */
	public static List<float[]> localPoints(List<PlacedModel> models)
	{
		List<float[]> out = new ArrayList<>();
		for (PlacedModel m : models)
		{
			ModelGeometry g = m.getGeometry();
			float sin = Perspective.SINE[m.getOrientation()] / 65536.0f;
			float cos = Perspective.COSINE[m.getOrientation()] / 65536.0f;
			for (int i = 0; i < g.getVertexCount(); i++)
			{
				float x = g.getVerticesX()[i];
				float y = g.getVerticesZ()[i];
				if (m.getOrientation() != 0)
				{
					float x0 = x;
					x = x0 * cos + y * sin;
					y = y * cos - x0 * sin;
				}
				out.add(new float[]{m.getX() + x, m.getY() + y, m.getZ() + g.getVerticesY()[i]});
			}
		}
		return out;
	}

	/** The furthest point in each of {@code directions} directions spread over a sphere, without repeats. */
	public static List<float[]> extremePoints(List<float[]> points, int directions)
	{
		if (points.isEmpty())
		{
			return points;
		}
		double[] centre = new double[3];
		for (float[] p : points)
		{
			for (int a = 0; a < 3; a++)
			{
				centre[a] += p[a] / points.size();
			}
		}
		Set<Integer> keep = new LinkedHashSet<>();
		double golden = Math.PI * (3 - Math.sqrt(5));
		for (int d = 0; d < directions; d++)
		{
			// Fibonacci sphere: evenly spread unit vectors.
			double z = 1 - 2 * (d + 0.5) / directions;
			double r = Math.sqrt(1 - z * z);
			double[] dir = {r * Math.cos(golden * d), r * Math.sin(golden * d), z};
			int best = 0;
			double bestDot = Double.NEGATIVE_INFINITY;
			for (int i = 0; i < points.size(); i++)
			{
				float[] p = points.get(i);
				double dot = (p[0] - centre[0]) * dir[0] + (p[1] - centre[1]) * dir[1] + (p[2] - centre[2]) * dir[2];
				if (dot > bestDot)
				{
					bestDot = dot;
					best = i;
				}
			}
			keep.add(best);
		}
		List<float[]> out = new ArrayList<>(keep.size());
		for (int i : keep)
		{
			out.add(points.get(i));
		}
		return out;
	}

	/** Convex hull of the points on screen; null when none is in front of the camera. */
	public static Shape hull(CameraState camera, List<float[]> points)
	{
		int n = points.size();
		float[] xs = new float[n];
		float[] ys = new float[n];
		float[] zs = new float[n];
		for (int i = 0; i < n; i++)
		{
			xs[i] = points.get(i)[0];
			ys[i] = points.get(i)[1];
			zs[i] = points.get(i)[2];
		}
		int[] x2d = new int[n];
		int[] y2d = new int[n];
		Projector.project(camera, n, 0, 0, 0, 0, xs, ys, zs, x2d, y2d);
		int[] vx = new int[n];
		int[] vy = new int[n];
		int visible = 0;
		for (int i = 0; i < n; i++)
		{
			if (x2d[i] != Projector.CLIPPED)
			{
				vx[visible] = x2d[i];
				vy[visible] = y2d[i];
				visible++;
			}
		}
		if (visible == 0)
		{
			return null;
		}
		SimplePolygon hull = Jarvis.convexHull(java.util.Arrays.copyOf(vx, visible), java.util.Arrays.copyOf(vy, visible));
		return hull;
	}

	/**
	 * Moves snapshot points so today's camera shows them as they'll look after a teleport to a tile whose centre is
	 * ({@code landingX}, {@code landingY}) in the snapshot's frame, with ground height {@code landingGround}. A
	 * teleport snaps the camera onto the landing tile, so that's today's focal point plus the offset from the
	 * landing's focal point.
	 */
	public static List<float[]> seenFrom(List<float[]> points, CameraState now, FocalPointModel model, double landingX,
		double landingY, double landingGround)
	{
		double[] focus = model.focus(now);
		double[] there = model.focusAt(landingX, landingY, landingGround, now.getScale());
		List<float[]> out = new ArrayList<>(points.size());
		for (float[] p : points)
		{
			out.add(new float[]{(float) (focus[0] + p[0] - there[0]), (float) (focus[1] + p[1] - there[1]),
				(float) (focus[2] + p[2] - there[2])});
		}
		return out;
	}
}
