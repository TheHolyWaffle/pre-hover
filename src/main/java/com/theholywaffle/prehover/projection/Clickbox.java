package com.theholywaffle.prehover.projection;

import java.awt.BasicStroke;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.runelite.api.geometry.RectangleUnion;
import net.runelite.api.geometry.Shapes;
import net.runelite.api.geometry.SimplePolygon;
import net.runelite.api.model.Jarvis;

/** {@code Perspective.getClickbox} on a {@link CameraState}. */
public final class Clickbox
{
	private static final int FACE_RADIUS = 5;
	/** Above this many pixels, joining the face boxes as strips would cost more than it saves. */
	private static final long MAX_STRIP_CELLS = 4_000_000;

	/** How far a corner of {@link #grown} may be off from round, in px. */
	private static final double CORNER_FLATNESS = 2;

	private Clickbox()
	{
	}

	/** The square standing in for an object behind the camera, in px. */
	private static final int BEHIND_SIZE = 10;

	/** Where the object stays clickable through the sampled camera ease. */
	public static Shape overlap(List<CameraState> cameras, Function<CameraState, Shape> project)
	{
		Shape first = project.apply(cameras.get(0));
		if (first == null || cameras.size() == 1)
		{
			return first;
		}
		Area overlap = null;
		// Check the settled view first. If it's disjoint, the other samples cannot make an overlap.
		for (int i = cameras.size() - 1; i > 0; i--)
		{
			Shape next = project.apply(cameras.get(i));
			Shape sofar = overlap == null ? first : overlap;
			if (next == null || !sofar.getBounds2D().intersects(next.getBounds2D()))
			{
				return null;
			}
			if (overlap == null)
			{
				overlap = new Area(first);
			}
			overlap.intersect(new Area(next));
			if (overlap.isEmpty())
			{
				return null;
			}
		}
		return overlap;
	}

	/** The union of the non-null {@code shapes}; null when there are none. */
	public static Shape union(List<Shape> shapes)
	{
		Shape only = null;
		Area union = null;
		for (Shape s : shapes)
		{
			if (s == null)
			{
				continue;
			}
			if (only == null)
			{
				only = s;
			}
			else
			{
				if (union == null)
				{
					union = new Area(only);
				}
				union.add(new Area(s));
			}
		}
		return union != null ? union : only;
	}

	/** Null when nothing of the model is on screen. */
	public static Shape of(CameraState camera, PlacedModel placed)
	{
		SimplePolygon bounds = boundingBox(camera, placed);
		if (bounds == null)
		{
			return null;
		}
		if (placed.getGeometry().isBoundingBoxOnly())
		{
			return bounds;
		}
		Shapes<SimplePolygon> faces = faceBounds(camera, placed);
		if (faces == null)
		{
			return null;
		}
		for (SimplePolygon poly : faces.getShapes())
		{
			poly.intersectWithConvex(bounds);
		}
		return faces;
	}

	/**
	 * Where an object off the edge of the view is, for its label to point at: the model's projected bounding box, on
	 * screen or not; behind the camera, a small square far beyond the view's edge in its direction.
	 */
	public static Shape offScreen(CameraState camera, PlacedModel placed)
	{
		SimplePolygon box = boundingBox(camera, placed, true);
		if (box != null)
		{
			return box;
		}
		int[] c = placed.getAabbCenter();
		double[] d = Projector.direction(camera, placed.getX() + c[0], placed.getY() + c[2], placed.getZ() + c[1]);
		double length = Math.hypot(d[0], d[1]);
		double far = 2.0 * (camera.getViewportWidth() + camera.getViewportHeight());
		double ux = length == 0 ? 0 : d[0] / length;
		double uy = length == 0 ? 1 : d[1] / length;
		int x = (int) Math.round(camera.getViewportX() + camera.getViewportWidth() / 2.0 + ux * far);
		int y = (int) Math.round(camera.getViewportY() + camera.getViewportHeight() / 2.0 + uy * far);
		return new Rectangle(x - BEHIND_SIZE / 2, y - BEHIND_SIZE / 2, BEHIND_SIZE, BEHIND_SIZE);
	}

	private static SimplePolygon boundingBox(CameraState camera, PlacedModel placed)
	{
		return boundingBox(camera, placed, false);
	}

	/** {@code whole}: null unless every corner is in front of the camera. */
	private static SimplePolygon boundingBox(CameraState camera, PlacedModel placed, boolean whole)
	{
		int[] c = placed.getAabbCenter();
		int[] e = placed.getAabbExtreme();
		// Model Y is height: it goes into the projector's z slot.
		float x1 = c[0] - e[0];
		float x2 = c[0] + e[0];
		float y1 = c[2] - e[2];
		float y2 = c[2] + e[2];
		float z1 = c[1] - e[1];
		float z2 = c[1] + e[1];
		float[] xs = {x1, x2, x1, x2, x1, x2, x1, x2};
		float[] ys = {y1, y1, y2, y2, y1, y1, y2, y2};
		float[] zs = {z1, z1, z1, z1, z2, z2, z2, z2};
		int[] x2d = new int[8];
		int[] y2d = new int[8];
		Projector.project(camera, 8, placed.getX(), placed.getY(), placed.getZ(), 0, xs, ys, zs, x2d, y2d);
		for (int i = 0; whole && i < 8; i++)
		{
			if (x2d[i] == Projector.CLIPPED)
			{
				return null;
			}
		}
		return Jarvis.convexHull(x2d, y2d);
	}

	private static Shapes<SimplePolygon> faceBounds(CameraState camera, PlacedModel placed)
	{
		ModelGeometry m = placed.getGeometry();
		int[] x2d = new int[m.getVertexCount()];
		int[] y2d = new int[m.getVertexCount()];
		Projector.project(camera, m.getVertexCount(), placed.getX(), placed.getY(), placed.getZ(),
			placed.getOrientation(), m.getVerticesX(), m.getVerticesZ(), m.getVerticesY(), x2d, y2d);

		int vpX1 = camera.getViewportX();
		// Perspective uses the x offset here too; copied so the shapes match.
		int vpY1 = camera.getViewportX();
		int vpX2 = vpX1 + camera.getViewportWidth();
		int vpY2 = vpY1 + camera.getViewportHeight();
		int[][] faces = {m.getFaces1(), m.getFaces2(), m.getFaces3()};
		int[] colors = m.getFaceColors3();

		List<int[]> rects = new ArrayList<>(m.getFaceCount());
		nextFace:
		for (int f = 0; f < m.getFaceCount(); f++)
		{
			if (colors[f] == ModelGeometry.HIDDEN_FACE)
			{
				continue;
			}
			int minX = Integer.MAX_VALUE;
			int minY = Integer.MAX_VALUE;
			int maxX = Integer.MIN_VALUE;
			int maxY = Integer.MIN_VALUE;
			for (int[] corner : faces)
			{
				int v = corner[f];
				int sx = x2d[v];
				int sy = y2d[v];
				if (sx == Projector.CLIPPED || sy == Projector.CLIPPED)
				{
					continue nextFace;
				}
				minX = Math.min(minX, sx);
				maxX = Math.max(maxX, sx);
				minY = Math.min(minY, sy);
				maxY = Math.max(maxY, sy);
			}
			minX -= FACE_RADIUS;
			minY -= FACE_RADIUS;
			maxX += FACE_RADIUS;
			maxY += FACE_RADIUS;
			if (vpX1 > maxX || vpX2 < minX || vpY1 > maxY || vpY2 < minY)
			{
				continue;
			}
			rects.add(new int[]{minX, minY, maxX, maxY});
		}
		return RectangleUnion.union(strips(rects));
	}

	/**
	 * The area {@code rects} ({minX, minY, maxX, maxY}) cover, as disjoint strips: far fewer than a model's faces, so
	 * the union that follows is cheap. Falls back to the rectangles themselves when they span a huge area.
	 */
	static List<RectangleUnion.Rectangle> strips(List<int[]> rects)
	{
		int x0 = Integer.MAX_VALUE;
		int y0 = Integer.MAX_VALUE;
		int x1 = Integer.MIN_VALUE;
		int y1 = Integer.MIN_VALUE;
		for (int[] r : rects)
		{
			x0 = Math.min(x0, r[0]);
			y0 = Math.min(y0, r[1]);
			x1 = Math.max(x1, r[2]);
			y1 = Math.max(y1, r[3]);
		}
		List<RectangleUnion.Rectangle> out = new ArrayList<>();
		long width = (long) x1 - x0 + 1;
		long height = (long) y1 - y0;
		if (rects.isEmpty() || width * height > MAX_STRIP_CELLS)
		{
			for (int[] r : rects)
			{
				out.add(new RectangleUnion.Rectangle(r[0], r[1], r[2], r[3]));
			}
			return out;
		}
		int w = (int) width;
		int h = (int) height;
		// Per row, +1 where a rectangle starts and -1 where it ends; a running sum above 0 is covered.
		int[] edges = new int[w * h];
		for (int[] r : rects)
		{
			for (int y = r[1]; y < r[3]; y++)
			{
				int row = (y - y0) * w;
				edges[row + r[0] - x0]++;
				edges[row + r[2] - x0]--;
			}
		}
		// Runs of each row; a run that repeats on the next row grows its strip downwards.
		List<int[]> open = new ArrayList<>();
		for (int y = 0; y <= h; y++)
		{
			List<int[]> runs = new ArrayList<>();
			if (y < h)
			{
				int depth = 0;
				int start = 0;
				for (int x = 0; x < w; x++)
				{
					int was = depth;
					depth += edges[y * w + x];
					if (was == 0 && depth > 0)
					{
						start = x;
					}
					else if (was > 0 && depth == 0)
					{
						runs.add(new int[]{start, x});
					}
				}
			}
			List<int[]> next = new ArrayList<>();
			for (int[] run : runs)
			{
				int[] strip = null;
				for (int[] o : open)
				{
					if (o[0] == run[0] && o[2] == run[1])
					{
						strip = o;
						break;
					}
				}
				next.add(strip != null ? strip : new int[]{run[0], y, run[1]});
			}
			for (int[] o : open)
			{
				if (!next.contains(o))
				{
					out.add(new RectangleUnion.Rectangle(x0 + o[0], y0 + o[1], x0 + o[2], y0 + y));
				}
			}
			open = next;
		}
		return out;
	}

	/** The outline {@code gap} px outside {@code shape} all round, also between its parts and in its hollows. */
	public static Shape grown(Shape shape, double gap)
	{
		// Round the area: a clickbox's own path ends where it starts without closing, which leaves a notch there.
		Area out = new Area(shape);
		Shape stroke = new BasicStroke((float) (2 * gap), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND)
			.createStrokedShape(out);
		// Its round corners as straight pieces: joining curves takes up to 100 ms on a large object, this a few at most.
		Path2D band = new Path2D.Double();
		band.append(stroke.getPathIterator(null, CORNER_FLATNESS), false);
		out.add(new Area(band));
		return out;
	}
}
