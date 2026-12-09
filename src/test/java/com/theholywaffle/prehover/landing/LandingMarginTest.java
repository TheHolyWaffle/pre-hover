package com.theholywaffle.prehover.landing;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import java.awt.Polygon;
import java.awt.Shape;
import java.awt.geom.Line2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LandingMarginTest
{
	@Test
	public void aimLeavesTheSliverForRoomInsideTheHeavierBox() throws Exception
	{
		List<LandingArea.Landing> landings = load("landing-sliver.json");
		LandingArea.Result r = LandingArea.solve(landings);
		assertClearOfEveryEdge(landings, r.getAim());
		assertEquals(0.75, r.getCoverage(), 1e-9);
	}

	@Test
	public void aimKeepsTheMarginInTheWideOverlap() throws Exception
	{
		List<LandingArea.Landing> landings = load("landing-shifted-shelves.json");
		LandingArea.Result r = LandingArea.solve(landings);
		assertClearOfEveryEdge(landings, r.getAim());
		assertEquals(0.9, r.getCoverage(), 1e-9);
	}

	@Test
	public void tinyClickboxesAreAimedAtAsTheyAre() throws Exception
	{
		List<LandingArea.Landing> landings = load("landing-tiny.json");
		LandingArea.Result r = LandingArea.solve(landings);
		assertEquals(1, r.getCoverage(), 1e-9);
	}

	@Test
	public void bigBoxesScoreOnlyInsideTheMarginTinyOnesAsTheyAre() throws Exception
	{
		List<LandingArea.Landing> big = load("landing-sliver.json").subList(0, 1);
		Rectangle2D b = big.get(0).getCandidates().get(0).getShape().getBounds2D();
		LandingArea.Result r = LandingArea.solve(big);
		for (double inside = 0.5; inside < LandingArea.MARGIN; inside += 0.5)
		{
			assertEquals(0, r.scoreAt(new Point2D.Double(b.getMinX() + inside, b.getCenterY())), 0);
			assertEquals(0, r.scoreAt(new Point2D.Double(b.getCenterX(), b.getMaxY() - inside)), 0);
		}
		assertEquals(3, r.scoreAt(new Point2D.Double(b.getMinX() + 2 * LandingArea.MARGIN, b.getCenterY())), 0);

		List<LandingArea.Landing> tiny = load("landing-tiny.json").subList(0, 1);
		Rectangle2D t = tiny.get(0).getCandidates().get(0).getShape().getBounds2D();
		assertEquals(2, LandingArea.solve(tiny).scoreAt(new Point2D.Double(t.getCenterX(), t.getCenterY())), 0);
	}

	/** The aim hits something, and is at least {@link LandingArea#MARGIN} from the edge of every shape it hits. */
	private static void assertClearOfEveryEdge(List<LandingArea.Landing> landings, Point2D aim)
	{
		int hits = 0;
		for (LandingArea.Landing l : landings)
		{
			for (LandingArea.Candidate c : l.getCandidates())
			{
				if (c.getShape().contains(aim))
				{
					hits++;
					double d = distanceToEdge(c.getShape(), aim);
					assertTrue(aim + " is " + d + " px from an edge", d >= LandingArea.MARGIN - 0.01);
				}
			}
		}
		assertTrue(aim.toString(), hits > 0);
	}

	private static double distanceToEdge(Shape s, Point2D p)
	{
		double best = Double.MAX_VALUE;
		double[] c = new double[6];
		double startX = 0;
		double startY = 0;
		double x = 0;
		double y = 0;
		for (PathIterator it = s.getPathIterator(null, 0.1); !it.isDone(); it.next())
		{
			switch (it.currentSegment(c))
			{
				case PathIterator.SEG_MOVETO:
					startX = x = c[0];
					startY = y = c[1];
					break;
				case PathIterator.SEG_LINETO:
					best = Math.min(best, Line2D.ptSegDist(x, y, c[0], c[1], p.getX(), p.getY()));
					x = c[0];
					y = c[1];
					break;
				case PathIterator.SEG_CLOSE:
					best = Math.min(best, Line2D.ptSegDist(x, y, startX, startY, p.getX(), p.getY()));
					x = startX;
					y = startY;
					break;
				default:
					break;
			}
		}
		return best;
	}

	private static List<LandingArea.Landing> load(String fixture) throws Exception
	{
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (JsonElement l : Fixtures.json(fixture).getAsJsonArray("landings"))
		{
			List<LandingArea.Candidate> candidates = new ArrayList<>();
			for (JsonElement c : l.getAsJsonObject().getAsJsonArray("candidates"))
			{
				Polygon shape = new Polygon();
				for (JsonElement point : c.getAsJsonObject().getAsJsonArray("points"))
				{
					JsonArray xy = point.getAsJsonArray();
					shape.addPoint(xy.get(0).getAsInt(), xy.get(1).getAsInt());
				}
				candidates.add(new LandingArea.Candidate(shape, c.getAsJsonObject().get("utility").getAsDouble()));
			}
			landings.add(new LandingArea.Landing(l.getAsJsonObject().get("weight").getAsDouble(), candidates));
		}
		return landings;
	}
}
