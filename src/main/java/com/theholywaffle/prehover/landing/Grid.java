package com.theholywaffle.prehover.landing;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;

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

	/** The cells of this grid that cover {@code r}, as a grid of their own. */
	Grid within(Rectangle r)
	{
		int cx0 = clamp(Math.floorDiv(r.x - x0, cell), width - 1);
		int cy0 = clamp(Math.floorDiv(r.y - y0, cell), height - 1);
		int cx1 = clamp(Math.floorDiv(r.x + r.width - x0 + cell - 1, cell), width);
		int cy1 = clamp(Math.floorDiv(r.y + r.height - y0 + cell - 1, cell), height);
		return new Grid(x0 + cx0 * cell, y0 + cy0 * cell, cell, Math.max(1, cx1 - cx0), Math.max(1, cy1 - cy0));
	}

	private static int clamp(int v, int max)
	{
		return Math.max(0, Math.min(max, v));
	}

	int size()
	{
		return width * height;
	}

	Rectangle bounds()
	{
		return new Rectangle(x0, y0, width * cell, height * cell);
	}

	int cellSize()
	{
		return cell;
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

	/** The cell that holds (x, y), or -1 when it's off the grid. */
	int index(double x, double y)
	{
		int cx = (int) Math.floor((x - x0) / cell);
		int cy = (int) Math.floor((y - y0) / cell);
		return cx < 0 || cy < 0 || cx >= width || cy >= height ? -1 : cy * width + cx;
	}

	/** The cells whose centre is inside {@code s}; when none is, the one at the middle of its bounds. */
	boolean[] mask(Shape s)
	{
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setColor(Color.WHITE);
		g.scale(1.0 / cell, 1.0 / cell);
		g.translate(-x0, -y0);
		g.fill(s);
		g.dispose();
		byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
		boolean[] marked = new boolean[pixels.length];
		boolean any = false;
		for (int i = 0; i < pixels.length; i++)
		{
			marked[i] = pixels[i] != 0;
			any |= marked[i];
		}
		if (!any)
		{
			// Thinner than a cell: any point of it will do.
			Rectangle b = s.getBounds();
			int i = index(b.getCenterX(), b.getCenterY());
			if (i >= 0)
			{
				marked[i] = true;
			}
		}
		return marked;
	}

	/** The marked cells at least {@code margin} px from any unmarked one; all of them when none is. */
	boolean[] inset(boolean[] marked, int margin)
	{
		// The edge lies somewhere between the last marked cell centre and the first unmarked one.
		int min = STRAIGHT * ((margin + cell - 1) / cell + 1);
		int[] d = distances(marked);
		boolean[] out = new boolean[marked.length];
		boolean any = false;
		for (int i = 0; i < out.length; i++)
		{
			out[i] = d[i] >= min;
			any |= out[i];
		}
		return any ? out : marked;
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

	/** The marked cells as one shape, built from horizontal runs in one pass. */
	Area area(boolean[] marked)
	{
		Path2D.Float runs = new Path2D.Float(Path2D.WIND_NON_ZERO);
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
				runs.append(new Rectangle(x0 + start * cell, y0 + y * cell, (x - start) * cell, cell), false);
			}
		}
		return new Area(runs);
	}
}
