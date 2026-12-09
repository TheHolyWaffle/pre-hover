package com.theholywaffle.prehover.projection;

import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class SnapshotTest
{
	private static final FocalPointModel MODEL = new FocalPointModel(1.25, -164);

	/** A lumpy blob of 2000 points, about a tile wide and 300 tall, standing at (x, y) on ground z. */
	private static List<float[]> blob(float x, float y, float z)
	{
		Random random = new Random(7);
		List<float[]> points = new ArrayList<>();
		for (int i = 0; i < 2000; i++)
		{
			double a = random.nextDouble() * 2 * Math.PI;
			double h = random.nextDouble();
			double r = 64 * (0.6 + 0.4 * random.nextDouble()) * (1 - 0.5 * h);
			points.add(new float[]{(float) (x + r * Math.cos(a)), (float) (y + 1.5 * r * Math.sin(a)),
				(float) (z - 300 * h)});
		}
		return points;
	}

	private static double iou(Shape a, Shape b)
	{
		Area i = new Area(a);
		i.intersect(new Area(b));
		Area u = new Area(a);
		u.add(new Area(b));
		return area(i) / area(u);
	}

	private static double area(Area a)
	{
		Rectangle r = a.getBounds();
		int in = 0;
		for (int x = r.x; x <= r.x + r.width; x++)
		{
			for (int y = r.y; y <= r.y + r.height; y++)
			{
				in += a.contains(x + 0.5, y + 0.5) ? 1 : 0;
			}
		}
		return in;
	}

	@Test
	public void extremePointsKeepTheHullFromEveryView()
	{
		List<float[]> all = blob(7104, 7104, -160);
		List<float[]> kept = Snapshot.extremePoints(all, Snapshot.DIRECTIONS);
		assertTrue(kept.size() <= Snapshot.DIRECTIONS);
		for (float yaw = 0; yaw < 6.2f; yaw += 0.7f)
		{
			for (float pitch : new float[]{0.4f, 0.9f, 1.4f})
			{
				CameraState camera = Cameras.looking(MODEL.focusAt(7104 - 300, 7104 + 200, -160, 600), pitch, yaw,
					600, MODEL.distance(pitch));
				double iou = iou(Snapshot.hull(camera, kept), Snapshot.hull(camera, all));
				assertTrue("yaw " + yaw + " pitch " + pitch + ": " + iou, iou > 0.95);
			}
		}
	}

	/** Seen from a scene far away, the snapshot looks as the object will once the teleport has landed. */
	@Test
	public void seenFromMatchesTheViewAfterLanding()
	{
		// The object 3 tiles east and 2 north of the landing tile, on ground 40 higher than the landing.
		double landingX = 3200 * 128 + 64;
		double landingY = 3600 * 128 + 64;
		double landingGround = -200;
		List<float[]> object = Snapshot.extremePoints(blob((float) landingX + 384, (float) landingY + 256, -240),
			Snapshot.DIRECTIONS);
		// Today the player is somewhere else entirely.
		CameraState now = Cameras.looking(MODEL.focusAt(7104, 6848, -100, 700), 1.0f, 2.2f, 700, MODEL.distance(1.0f));
		Shape predicted = Snapshot.hull(now, Snapshot.seenFrom(object, now, MODEL, landingX, landingY, landingGround));

		CameraState after = Cameras.looking(MODEL.focusAt(landingX, landingY, landingGround, 700), 1.0f, 2.2f, 700,
			MODEL.distance(1.0f));
		Shape actual = Snapshot.hull(after, object);
		Rectangle p = predicted.getBounds();
		Rectangle a = actual.getBounds();
		assertEquals(a.x, p.x, 1);
		assertEquals(a.y, p.y, 1);
		assertEquals(a.width, p.width, 1);
		assertEquals(a.height, p.height, 1);
	}

	@Test
	public void localPointsRotateLikeTheProjector()
	{
		ModelGeometry g = new ModelGeometry(1, new float[]{100}, new float[]{-50}, new float[]{0}, 0, new int[0],
			new int[0], new int[0], new int[0], false);
		// Orientation 512 is a quarter turn.
		PlacedModel placed = new PlacedModel(g, 512, new int[3], new int[3], 1000, 2000, -10);
		float[] p = Snapshot.localPoints(List.of(placed)).get(0);
		assertEquals(1000, p[0], 0.5);
		assertEquals(2000 - 100, p[1], 0.5);
		assertEquals(-60, p[2], 0.01);
	}
}
