package com.theholywaffle.prehover.landing;

import com.theholywaffle.prehover.route.Tile;
import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class LandingAreaTest
{
	private static LandingArea.Landing landing(double weight, Shape... shapes)
	{
		List<LandingArea.Candidate> c = new ArrayList<>();
		for (Shape s : shapes)
		{
			c.add(new LandingArea.Candidate(s, 1));
		}
		return new LandingArea.Landing(weight, c);
	}

	@Test
	public void oneClickboxAimsAtItsMiddle()
	{
		LandingArea.Result r = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 40, 20))));
		assertEquals(120, r.getAim().getX(), 2);
		assertEquals(110, r.getAim().getY(), 2);
		assertEquals(1, r.getCoverage(), 1e-9);
	}

	@Test
	public void aPickKeepsToTheSameLandingsAsTheCameraTurns()
	{
		// No spot hits from more than one landing, so the widest clickbox wins, and turning changes which that is.
		LandingArea.Result before = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 30, 60)),
			landing(1, new Rectangle(140, 100, 34, 60)), landing(1, new Rectangle(184, 100, 30, 60))));
		long middle = before.hitsAt(before.getAim());
		assertEquals(0b010, middle);
		LandingArea.Result after = LandingArea.solve(List.of(landing(1, new Rectangle(105, 100, 34, 60)),
			landing(1, new Rectangle(149, 100, 30, 60)), landing(1, new Rectangle(189, 100, 30, 60))));
		assertEquals(0b001, after.hitsAt(after.getAim()));

		LandingArea.Pick pick = after.pick(before.getAim(), middle);
		assertEquals(middle, pick.getLandings());
		assertEquals(middle, after.hitsAt(pick.getAim()));
	}

	@Test
	public void aPickDropsTheLeastLandedWhenTheyStopOverlapping()
	{
		LandingArea.Result before = LandingArea.solve(List.of(landing(3, new Rectangle(100, 100, 40, 60)),
			landing(1, new Rectangle(120, 100, 40, 60))));
		assertEquals(0b11, before.hitsAt(before.getAim()));
		LandingArea.Result after = LandingArea.solve(List.of(landing(3, new Rectangle(100, 100, 40, 60)),
			landing(1, new Rectangle(150, 100, 40, 60))));
		LandingArea.Pick pick = after.pick(before.getAim(), 0b11);
		assertEquals(0b01, pick.getLandings());
		assertEquals(0.75, pick.getCoverage(), 1e-9);
	}

	@Test
	public void aPickLetsGoOfLandingsMuchWorseThanTheBest()
	{
		LandingArea.Result r = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 30, 60)),
			landing(5, new Rectangle(140, 100, 30, 60))));
		assertEquals(0b10, r.pick(new Point2D.Double(115, 130), 0b01).getLandings());
	}

	@Test
	public void aShelfSeenFromNineLandingsDoesNotHopWhileTheCameraTurns()
	{
		for (double[] sweep : new double[][]{{0.3, 1.2, 0.01}, {1.2, 0.3, -0.01}, {-0.4, 1.2, 0.04}, {1.2, -0.4, -0.04}})
		{
			double[] r = TurningCameraSim.sweep(sweep[0], sweep[1], sweep[2]);
			assertTrue("jump " + r[0] + " at yaw " + r[2] + " sweeping " + sweep[2], r[0] < 8);
		}
	}

	@Test
	public void eachLandingGivesACopyAsStrongAsItsLikelyAndFadedTowardsTheEdge()
	{
		Rectangle middle = new Rectangle(200, 100, 20, 20);
		LandingArea.Result r = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 20, 20)),
			landing(1, middle), landing(1, new Rectangle(300, 100, 20, 20)), new LandingArea.Landing(1, List.of())));
		List<LandingArea.Copy> copies = r.copies();
		assertEquals(3, copies.size());
		assertEquals(middle, copies.get(1).getShape().getBounds());
		assertEquals(1, copies.get(1).getStrength(), 1e-9);
		assertEquals(0.1, copies.get(0).getStrength(), 1e-9);
		assertEquals(0.1, copies.get(2).getStrength(), 1e-9);
		// A landing half as likely as the likeliest is half as strong.
		LandingArea.Result uneven = LandingArea.solve(List.of(landing(2, middle), landing(1, middle)));
		assertEquals(0.5, uneven.copies().get(1).getStrength(), 1e-9);
	}

	@Test
	public void leastTravelIsBetweenTargetsThatDoNotOverlap()
	{
		// Three equally likely copies in a row: the middle one needs the least travel on average.
		LandingArea.Result r = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 20, 20)),
			landing(1, new Rectangle(200, 100, 20, 20)), landing(1, new Rectangle(300, 100, 20, 20))));
		Rectangle b = r.leastTravel().getBounds();
		assertTrue(b.toString(), new Rectangle(195, 95, 30, 30).contains(b));
		// Two far apart: anywhere on the line between them is as good, so it's wide, but stays between them.
		Rectangle two = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 20, 20)),
			landing(1, new Rectangle(300, 100, 20, 20)))).leastTravel().getBounds();
		assertTrue(two.toString(), two.x >= 100 && two.x + two.width <= 320 && two.width > 100);
	}

	@Test
	public void leastTravelIsInsideAnOverlapEveryLandingShares()
	{
		LandingArea.Result r = LandingArea.solve(List.of(landing(1, new Rectangle(100, 100, 40, 40)),
			landing(1, new Rectangle(120, 110, 40, 40))));
		Rectangle b = r.leastTravel().getBounds();
		// The overlap (120-140, 110-140), and the 2 px of mean travel around it.
		assertTrue(b.toString(), new Rectangle(114, 104, 32, 42).contains(b) && b.contains(new Rectangle(121, 111, 18, 28)));
	}

	@Test
	public void overlappingTilesAimInTheOverlap()
	{
		LandingArea.Result r = LandingArea.solve(List.of(
			landing(3, new Rectangle(100, 100, 40, 40)),
			landing(1, new Rectangle(120, 110, 40, 40))));
		Rectangle overlap = new Rectangle(120, 110, 20, 30);
		assertTrue(r.getAim().toString(), overlap.contains(r.getAim()));
		assertEquals(130, r.getAim().getX(), 2);
		assertEquals(1, r.getCoverage(), 1e-9);
	}

	@Test
	public void safeRegionIsTheExactOverlapWithoutMargin()
	{
		Polygon a = new Polygon(new int[]{100, 141, 141, 100}, new int[]{100, 100, 133, 133}, 4);
		LandingArea.Result r = LandingArea.solve(List.of(
			landing(1, a),
			landing(1, new Ellipse2D.Double(117.3, 104.1, 50, 40))));
		Shape safe = r.safeRegion(r.getAim());
		Area expected = new Area(a);
		expected.intersect(new Area(new Ellipse2D.Double(117.3, 104.1, 50, 40)));
		Area diff = new Area(safe);
		diff.exclusiveOr(expected);
		assertTrue(diff.isEmpty());
	}

	@Test
	public void safeRegionKeepsToTheLandingsTheAimHits()
	{
		Rectangle heavy = new Rectangle(100, 100, 30, 30);
		LandingArea.Result r = LandingArea.solve(List.of(
			landing(3, heavy),
			landing(1, new Rectangle(200, 100, 30, 30))));
		assertEquals(heavy, r.safeRegion(r.getAim()).getBounds());
	}

	@Test
	public void safeRegionLeavesOutWorseTargets()
	{
		Rectangle near = new Rectangle(100, 100, 30, 30);
		LandingArea.Result r = LandingArea.solve(List.of(new LandingArea.Landing(1, List.of(
			new LandingArea.Candidate(near, 1), new LandingArea.Candidate(new Rectangle(120, 100, 30, 30), 0.5)))));
		assertEquals(near, r.safeRegion(r.getAim()).getBounds());
	}

	@Test
	public void disjointTilesAimAtTheHeavierOne()
	{
		LandingArea.Result r = LandingArea.solve(List.of(
			landing(3, new Rectangle(100, 100, 30, 30)),
			landing(1, new Rectangle(200, 100, 30, 30))));
		assertTrue(new Rectangle(100, 100, 30, 30).contains(r.getAim()));
		assertEquals(0.75, r.getCoverage(), 1e-9);
	}

	@Test
	public void anyObjectOfAGroupCountsFromEachTile()
	{
		Rectangle boothA = new Rectangle(100, 100, 30, 30);
		Rectangle boothB = new Rectangle(140, 100, 30, 30);
		// From the first tile only booth A is on screen there; from the second, booth B shifted onto A's spot.
		LandingArea.Result r = LandingArea.solve(List.of(
			landing(1, boothA, boothB),
			landing(1, new Rectangle(110, 100, 30, 30), new Rectangle(150, 100, 30, 30))));
		assertEquals(1, r.getCoverage(), 1e-9);
	}

	@Test
	public void poleOfAnLShapeIsInItsThickPart()
	{
		Polygon l = new Polygon(new int[]{0, 100, 100, 20, 20, 0}, new int[]{0, 0, 60, 60, 200, 200}, 6);
		Point2D aim = LandingArea.solve(List.of(landing(1, l))).getAim();
		assertTrue(aim.toString(), aim.getY() < 60 && aim.getX() > 20);
	}

	@Test
	public void lowerUtilityLosesToTheNearestBooth()
	{
		Rectangle near = new Rectangle(100, 100, 30, 30);
		Rectangle far = new Rectangle(200, 100, 30, 30);
		LandingArea.Result r = LandingArea.solve(List.of(new LandingArea.Landing(1, List.of(
			new LandingArea.Candidate(near, 1), new LandingArea.Candidate(far, 0.5)))));
		assertTrue(near.contains(r.getAim()));
	}

	@Test
	public void nothingOnScreenIsNull()
	{
		assertNull(LandingArea.solve(List.of(new LandingArea.Landing(1, List.of()))));
	}

	@Test
	public void aRandomAreaIsEveryWalkableTileBetweenTheLandingsEquallyLikely()
	{
		Map<Tile, Double> w = LandingWeights.of(Map.of("1247,3725,0", 5, "1249,3724,0", 1, "1248,3726,0", 6),
			Set.of("1247,3724,0"), Set.of("1247,3724,0", "1248,3724,0", "1248,3725,0", "1249,3726,0"));
		assertEquals(1, w.get(new Tile(1247, 3725, 0)), 1e-9);
		assertEquals(1, w.get(new Tile(1249, 3724, 0)), 1e-9);
		assertEquals(1, w.get(new Tile(1248, 3724, 0)), 1e-9);
		assertEquals(1, w.get(new Tile(1249, 3726, 0)), 1e-9);
		assertTrue(!w.containsKey(new Tile(1247, 3724, 0)));
		// Not surveyed: unknown, maybe a wall.
		assertTrue(!w.containsKey(new Tile(1249, 3725, 0)));
	}

	@Test
	public void aStrayLandingFarFromAWellKnownAreaIsLeftOut()
	{
		Map<String, Integer> cape = Map.of("1247,3724,0", 3, "1249,3726,0", 3, "1241,3729,0", 1);
		Set<String> surveyed = new java.util.HashSet<>();
		for (int x = 1238; x <= 1252; x++)
		{
			for (int y = 3720; y <= 3732; y++)
			{
				surveyed.add(new Tile(x, y, 0).key());
			}
		}
		Map<Tile, Double> w = LandingWeights.of(cape, Set.of(), surveyed);
		assertEquals(9, w.size());
		assertTrue(!w.containsKey(new Tile(1241, 3729, 0)));
		// With little known yet, a far tile may just be the area's other corner.
		assertEquals(15, LandingWeights.of(Map.of("1247,3724,0", 1, "1251,3726,0", 1), Set.of(), surveyed).size());
	}

	@Test
	public void aMisreadLandingBesideAFixedOneDoesNotMakeItAnArea()
	{
		Set<String> surveyed = Set.of("1922,7051,2", "1923,7051,2", "1924,7052,2", "1923,7052,2", "1924,7051,2",
			"1922,7052,2");
		assertEquals(Map.of(new Tile(1922, 7051, 2), 1.0),
			LandingWeights.of(Map.of("1922,7051,2", 40, "1924,7052,2", 1), Set.of(), surveyed));
		// A random area's landings are spread out.
		assertEquals(6, LandingWeights.of(Map.of("1922,7051,2", 3, "1924,7052,2", 2), Set.of(), surveyed).size());
	}

	@Test
	public void aFixedLandingIsItsOneTile()
	{
		assertEquals(Map.of(new Tile(1922, 7051, 2), 1.0), LandingWeights.of(Map.of("1922,7051,2", 40), Set.of(),
			Set.of("1922,7051,2", "1923,7051,2")));
	}

	@Test
	public void utilityDropsWithExtraWalking()
	{
		Tile landing = new Tile(100, 100, 0);
		assertEquals(1, LandingWeights.utility(landing, new Tile(102, 100, 0), new Tile(102, 100, 0)), 1e-9);
		assertEquals(0.5, LandingWeights.utility(landing, new Tile(106, 100, 0), new Tile(102, 100, 0)), 1e-9);
	}
}
