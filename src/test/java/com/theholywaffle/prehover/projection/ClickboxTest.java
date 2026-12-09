package com.theholywaffle.prehover.projection;

import java.awt.Rectangle;
import java.awt.Shape;
import java.util.Arrays;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ClickboxTest
{
	private static final FocalPointModel MODEL = new FocalPointModel(1.25, -40);
	private static final CameraState CAMERA = Cameras.looking(MODEL.focusAt(7104, 6848, -100, 512), 1.0f, 0.4f, 512,
		MODEL.distance(1.0f));

	/** A box 128 wide and 200 tall standing on the ground, as 12 triangles. */
	private static ModelGeometry box(boolean boundingBoxOnly, boolean hidden)
	{
		float[] x = {-64, 64, -64, 64, -64, 64, -64, 64};
		float[] y = {0, 0, 0, 0, -200, -200, -200, -200};
		float[] z = {-64, -64, 64, 64, -64, -64, 64, 64};
		int[][] quads = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
		int[] f1 = new int[12];
		int[] f2 = new int[12];
		int[] f3 = new int[12];
		for (int q = 0; q < 6; q++)
		{
			int[] v = quads[q];
			f1[2 * q] = v[0];
			f2[2 * q] = v[1];
			f3[2 * q] = v[2];
			f1[2 * q + 1] = v[0];
			f2[2 * q + 1] = v[2];
			f3[2 * q + 1] = v[3];
		}
		int[] colors = new int[12];
		Arrays.fill(colors, hidden ? ModelGeometry.HIDDEN_FACE : 0);
		return new ModelGeometry(8, x, y, z, 12, f1, f2, f3, colors, boundingBoxOnly);
	}

	private static PlacedModel placed(ModelGeometry geometry, int x, int y, int z)
	{
		return new PlacedModel(geometry, 0, new int[]{0, -100, 0}, new int[]{64, 100, 64}, x, y, z);
	}

	private static Rectangle cornerBounds(CameraState camera, int x, int y, int z)
	{
		Rectangle r = null;
		for (int dx = -64; dx <= 64; dx += 128)
		{
			for (int dy = -64; dy <= 64; dy += 128)
			{
				for (int h = -200; h <= 0; h += 200)
				{
					int[] p = Projector.project(camera, x + dx, y + dy, z + h);
					if (r == null)
					{
						r = new Rectangle(p[0], p[1], 0, 0);
					}
					else
					{
						r.add(p[0], p[1]);
					}
				}
			}
		}
		return r;
	}

	@Test
	public void boundingBoxOnlyIsTheHullOfTheCorners()
	{
		Shape shape = Clickbox.of(CAMERA, placed(box(true, false), 7360, 7104, -100));
		assertEquals(cornerBounds(CAMERA, 7360, 7104, -100), shape.getBounds());
	}

	@Test
	public void facesAreClippedToTheBoundingBox()
	{
		Shape shape = Clickbox.of(CAMERA, placed(box(false, false), 7360, 7104, -100));
		Rectangle hull = cornerBounds(CAMERA, 7360, 7104, -100);
		hull.grow(1, 1);
		Rectangle bounds = shape.getBounds();
		assertTrue(hull + " contains " + bounds, hull.contains(bounds));
		int[] centre = Projector.project(CAMERA, 7360, 7104, -200);
		assertTrue(shape.contains(centre[0], centre[1]));
	}

	@Test
	public void hiddenFacesAreNotClickable()
	{
		assertNull(Clickbox.of(CAMERA, placed(box(false, true), 7360, 7104, -100)));
	}

	@Test
	public void behindTheCameraHasNoClickbox()
	{
		double[] f = CAMERA.forward();
		Shape shape = Clickbox.of(CAMERA, placed(box(true, false), (int) (CAMERA.getX() - 600 * f[0]),
			(int) (CAMERA.getY() - 600 * f[1]), (int) (CAMERA.getZ() - 600 * f[2]) + 100));
		assertNull(shape);
	}

	/** The clickbox from a landing tile is today's clickbox of the object moved the opposite way. */
	@Test
	public void clickboxFromALandingTile()
	{
		CameraState there = MODEL.cameraAt(CAMERA, 7104 + 256, 6848 + 384, -164);
		Rectangle predicted = Clickbox.of(there, placed(box(false, false), 7360, 7104, -164)).getBounds();
		Rectangle equivalent = Clickbox.of(CAMERA, placed(box(false, false), 7360 - 256, 7104 - 384, -100)).getBounds();
		assertEquals(equivalent.getMinX(), predicted.getMinX(), 1);
		assertEquals(equivalent.getMinY(), predicted.getMinY(), 1);
		assertEquals(equivalent.getMaxX(), predicted.getMaxX(), 1);
		assertEquals(equivalent.getMaxY(), predicted.getMaxY(), 1);
	}
}
