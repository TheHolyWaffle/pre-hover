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
	public void priorCoversWalkableTilesBetweenLandingsButNotBlockedOnes()
	{
		Map<Tile, Double> w = LandingWeights.of(Map.of("1247,3725,0", 5, "1249,3724,0", 4, "1248,3726,0", 6),
			Set.of("1247,3724,0"), Set.of("1247,3724,0", "1248,3724,0", "1248,3725,0", "1249,3726,0"));
		assertEquals(5, w.get(new Tile(1247, 3725, 0)), 1e-9);
		assertEquals(LandingWeights.PRIOR, w.get(new Tile(1248, 3724, 0)), 1e-9);
		assertEquals(LandingWeights.PRIOR, w.get(new Tile(1249, 3726, 0)), 1e-9);
		assertTrue(!w.containsKey(new Tile(1247, 3724, 0)));
		// Not surveyed: unknown, maybe a wall.
		assertTrue(!w.containsKey(new Tile(1249, 3725, 0)));
	}

	@Test
	public void utilityDropsWithExtraWalking()
	{
		Tile landing = new Tile(100, 100, 0);
		assertEquals(1, LandingWeights.utility(landing, new Tile(102, 100, 0), new Tile(102, 100, 0)), 1e-9);
		assertEquals(0.5, LandingWeights.utility(landing, new Tile(106, 100, 0), new Tile(102, 100, 0)), 1e-9);
	}
}
