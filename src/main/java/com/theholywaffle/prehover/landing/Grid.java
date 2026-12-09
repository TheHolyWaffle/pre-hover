package com.theholywaffle.prehover.landing;

import java.awt.Rectangle;
import java.awt.geom.Area;
import java.awt.geom.Point2D;

/** A raster over a screen rectangle, with a chamfer distance transform to find the point furthest from an edge. */
final class Grid
{
	private static final int STRAIGHT = 3;
	private static final int DIAGONAL = 4;

	private final int x0;
	private final int y0;
	private final int cell;
	private final int width;
	private final int height;

	private Grid(int x0, int y0, int cell, int width, int height)
	{
		this.x0 = x0;
		this.y0 = y0;
		this.cell = cell;
		this.width = width;
		this.height = height;
	}

	static Grid over(Rectangle r, int cell)
	{
		return new Grid(r.x, r.y, cell, Math.max(1, (r.width + cell - 1) / cell), Math.max(1, (r.height + cell - 1) / cell));
	}

	int size()
	{
		return width * height;
	}

	/** Centre of cell {@code i}. */
	double x(int i)
	{
		return x0 + (i % width + 0.5) * cell;
	}

	double y(int i)
	{
		return y0 + (i / width + 0.5) * cell;
	}

	/**
	 * Centre of the marked cell furthest from any unmarked cell or the grid's edge; among equals, the one nearest the
	 * marked cells' centroid. Null when nothing is marked.
	 */
	Point2D pole(boolean[] marked)
	{
		int[] d = distances(marked);
		double cx = 0;
		double cy = 0;
		int n = 0;
		for (int i = 0; i < marked.length; i++)
		{
			if (marked[i])
			{
				cx += x(i);
				cy += y(i);
				n++;
			}
		}
		if (n == 0)
		{
			return null;
		}
		cx /= n;
		cy /= n;
		int best = -1;
		for (int i = 0; i < marked.length; i++)
		{
			if (!marked[i])
			{
				continue;
			}
			if (best < 0 || d[i] > d[best]
				|| d[i] == d[best] && Point2D.distanceSq(x(i), y(i), cx, cy) < Point2D.distanceSq(x(best), y(best), cx, cy))
			{
				best = i;
			}
		}
		return new Point2D.Double(x(best), y(best));
	}

	/** Two-pass 3-4 chamfer distance to the nearest unmarked cell, counting outside the grid as unmarked. */
	private int[] distances(boolean[] marked)
	{
		int[] d = new int[marked.length];
		for (int y = 0; y < height; y++)
		{
			for (int x = 0; x < width; x++)
			{
				int i = y * width + x;
				if (!marked[i])
				{
					continue;
				}
				d[i] = Math.min(Math.min(at(d, x - 1, y) + STRAIGHT, at(d, x, y - 1) + STRAIGHT),
					Math.min(at(d, x - 1, y - 1) + DIAGONAL, at(d, x + 1, y - 1) + DIAGONAL));
			}
		}
		for (int y = height - 1; y >= 0; y--)
		{
			for (int x = width - 1; x >= 0; x--)
			{
				int i = y * width + x;
				if (!marked[i])
				{
					continue;
				}
				d[i] = Math.min(d[i], Math.min(Math.min(at(d, x + 1, y) + STRAIGHT, at(d, x, y + 1) + STRAIGHT),
					Math.min(at(d, x + 1, y + 1) + DIAGONAL, at(d, x - 1, y + 1) + DIAGONAL)));
			}
		}
		return d;
	}

	private int at(int[] d, int x, int y)
	{
		return x < 0 || y < 0 || x >= width || y >= height ? 0 : d[y * width + x];
	}

	/** The marked cells as one shape, built from horizontal runs. */
	Area area(boolean[] marked)
	{
		Area a = new Area();
		for (int y = 0; y < height; y++)
		{
			int x = 0;
			while (x < width)
			{
				if (!marked[y * width + x])
				{
					x++;
					continue;
				}
				int start = x;
				while (x < width && marked[y * width + x])
				{
					x++;
				}
				a.add(new Area(new Rectangle(x0 + start * cell, y0 + y * cell, (x - start) * cell, cell)));
			}
		}
		return a;
	}
}
