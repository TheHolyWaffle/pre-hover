package com.theholywaffle.prehover.projection;

import java.awt.Shape;
import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.geometry.RectangleUnion;
import net.runelite.api.geometry.Shapes;
import net.runelite.api.geometry.SimplePolygon;
import net.runelite.api.model.Jarvis;

/** {@code Perspective.getClickbox} on a {@link CameraState}. */
public final class Clickbox
{
	private static final int FACE_RADIUS = 5;

	private Clickbox()
	{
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

	private static SimplePolygon boundingBox(CameraState camera, PlacedModel placed)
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

		List<RectangleUnion.Rectangle> rects = new ArrayList<>(m.getFaceCount());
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
			rects.add(new RectangleUnion.Rectangle(minX, minY, maxX, maxY));
		}
		return RectangleUnion.union(rects);
	}
}
