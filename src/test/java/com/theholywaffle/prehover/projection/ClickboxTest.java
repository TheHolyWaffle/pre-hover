package com.theholywaffle.prehover.projection;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.runelite.api.geometry.RectangleUnion;
import java.util.Arrays;
import net.runelite.api.geometry.SimplePolygon;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class ClickboxTest
{
	private static final FocalPointModel MODEL = new FocalPointModel(1.25, -40);
	private static final CameraState CAMERA = Cameras.settledOn(MODEL, 7104, 6848, -100, 1.0f, 0.4f, 512);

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

	@Test
	public void farToTheSideItHasNoClickboxButStillAPlaceOffScreen()
	{
		double[] f = CAMERA.forward();
		// In front of the camera, far off to its side.
		int x = (int) (CAMERA.getX() + 1500 * f[0] + 6000 * f[1]);
		int y = (int) (CAMERA.getY() + 1500 * f[1] - 6000 * f[0]);
		PlacedModel side = placed(box(false, false), x, y, (int) CAMERA.getZ() + 1000);
		assertNull(Clickbox.of(CAMERA, side));
		Rectangle where = Clickbox.offScreen(CAMERA, side).getBounds();
		Rectangle view = new Rectangle(CAMERA.getViewportX(), CAMERA.getViewportY(), CAMERA.getViewportWidth(),
			CAMERA.getViewportHeight());
		assertTrue(where + " outside " + view, !view.intersects(where));
	}

	@Test
	public void behindTheCameraItsPlaceIsFarBeyondTheViewOnItsSide()
	{
		double[] f = CAMERA.forward();
		// Behind the camera and to its right.
		Rectangle where = Clickbox.offScreen(CAMERA, placed(box(true, false),
			(int) (CAMERA.getX() - 600 * f[0] - 400 * f[1]), (int) (CAMERA.getY() - 600 * f[1] + 400 * f[0]),
			(int) CAMERA.getZ() + 100)).getBounds();
		Rectangle view = new Rectangle(CAMERA.getViewportX(), CAMERA.getViewportY(), CAMERA.getViewportWidth(),
			CAMERA.getViewportHeight());
		assertTrue(where + " outside " + view, !view.intersects(where));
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

	/** The face boxes of a model as {@link Clickbox} builds them, without the faces it leaves out. */
	private static List<int[]> faceBoxes(CameraState camera, PlacedModel placed)
	{
		ModelGeometry m = placed.getGeometry();
		int[] x2d = new int[m.getVertexCount()];
		int[] y2d = new int[m.getVertexCount()];
		Projector.project(camera, m.getVertexCount(), placed.getX(), placed.getY(), placed.getZ(),
			placed.getOrientation(), m.getVerticesX(), m.getVerticesZ(), m.getVerticesY(), x2d, y2d);
		List<int[]> boxes = new ArrayList<>();
		for (int f = 0; f < m.getFaceCount(); f++)
		{
			int a = m.getFaces1()[f];
			int b = m.getFaces2()[f];
			int c = m.getFaces3()[f];
			boxes.add(new int[]{Math.min(x2d[a], Math.min(x2d[b], x2d[c])) - 5,
				Math.min(y2d[a], Math.min(y2d[b], y2d[c])) - 5, Math.max(x2d[a], Math.max(x2d[b], x2d[c])) + 5,
				Math.max(y2d[a], Math.max(y2d[b], y2d[c])) + 5});
		}
		return boxes;
	}

	private static Area directUnion(List<int[]> boxes)
	{
		List<RectangleUnion.Rectangle> rects = new ArrayList<>();
		for (int[] r : boxes)
		{
			rects.add(new RectangleUnion.Rectangle(r[0], r[1], r[2], r[3]));
		}
		return new Area(RectangleUnion.union(rects));
	}

	private static void assertSameArea(List<int[]> boxes)
	{
		Area difference = directUnion(boxes);
		difference.exclusiveOr(new Area(RectangleUnion.union(Clickbox.strips(boxes))));
		assertTrue(difference.isEmpty());
	}

	@Test
	public void stripsCoverExactlyWhatTheFaceBoxesCover()
	{
		Random random = new Random(11);
		for (int trial = 0; trial < 50; trial++)
		{
			List<int[]> boxes = new ArrayList<>();
			for (int i = 0; i < 1 + random.nextInt(40); i++)
			{
				int x = random.nextInt(200) - 100;
				int y = random.nextInt(200) - 100;
				boxes.add(new int[]{x, y, x + 1 + random.nextInt(60), y + 1 + random.nextInt(60)});
			}
			assertSameArea(boxes);
		}
		assertSameArea(faceBoxes(CAMERA, Meshes.placedAltar(7360, 7104, -100)));
	}

	/** Guards the speed of {@link Clickbox#of}: the union it calls must get a few strips, not thousands of boxes. */
	@Test
	public void aDenseModelBecomesFewStrips()
	{
		List<int[]> boxes = faceBoxes(CAMERA, Meshes.placedAltar(7360, 7104, -100));
		int strips = Clickbox.strips(boxes).size();
		assertTrue(strips + " strips for " + boxes.size() + " faces", strips * 10 < boxes.size());
	}

	@Test
	public void theOutlineStaysOutsideEveryPartOfTheHighlight()
	{
		assertEquals(new Rectangle(95, 195, 60, 60), Clickbox.grown(new Rectangle(100, 200, 50, 50), 5)
			.getBounds());

		// The game's own shape, whose path ends in its first corner without closing.
		SimplePolygon box = new SimplePolygon(new int[]{100, 150, 150, 100}, new int[]{200, 200, 250, 250}, 4);
		Shape round = Clickbox.grown(box, 20);
		for (int[] corner : new int[][]{{88, 188}, {162, 188}, {162, 262}, {88, 262}})
		{
			assertTrue(round.contains(corner[0], corner[1]));
		}

		Area parts = new Area(new Rectangle(0, 0, 100, 100));
		parts.add(new Area(new Rectangle(200, 0, 100, 100)));
		parts.add(new Area(new Rectangle(0, 80, 300, 20)));
		Shape outline = Clickbox.grown(parts, 5);
		// In the hollow between them: 5 px off each.
		assertTrue(outline.contains(104, 40));
		assertFalse(outline.contains(106, 40));
		assertFalse(outline.contains(194, 40));
		assertTrue(outline.contains(196, 40));
		assertFalse(outline.contains(150, 74));
		assertTrue(outline.contains(150, 76));
	}
}
