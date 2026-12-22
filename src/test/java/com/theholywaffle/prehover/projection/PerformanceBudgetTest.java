package com.theholywaffle.prehover.projection;

import com.theholywaffle.prehover.landing.LandingArea;
import com.theholywaffle.prehover.landing.Walkable;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import static org.junit.Assert.assertTrue;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

/**
 * Time budgets for the work redone on every camera move during a transition, at the size of real targets. They sit
 * well above today's times, so a busy machine passes, and well below the code before it was sped up (1.4 ms per
 * clickbox, 150 ms per jumped-camera recompute), so going back fails. Skipped on CI, where timings aren't reliable.
 */
public class PerformanceBudgetTest
{
	private static final FocalPointModel MODEL = new FocalPointModel(1.25, -164);
	private static final CameraState NOW = Cameras.settledOn(MODEL, 7104, 7104, -200, 0.834f, 0.9f, 566);
	private static final PlacedModel ALTAR = Meshes.placedAltar(7104 + 640, 7104 + 256, -200);
	/** A Digsite pendant-sized landing area: 5 by 5 tiles. */
	private static final int TILES = 5;

	@Before
	public void notOnCi()
	{
		Assume.assumeTrue("timings aren't reliable on CI", System.getenv("CI") == null);
	}

	/** Median ms of {@code task} once warmed up. */
	private static double medianMs(Supplier<?> task)
	{
		for (int i = 0; i < 5; i++)
		{
			task.get();
		}
		double[] ms = new double[9];
		for (int i = 0; i < ms.length; i++)
		{
			long start = System.nanoTime();
			task.get();
			ms[i] = (System.nanoTime() - start) / 1e6;
		}
		Arrays.sort(ms);
		return ms[ms.length / 2];
	}

	private static void assertWithin(double budgetMs, Supplier<?> task)
	{
		double ms = medianMs(task);
		System.out.printf("%.2f ms (budget %.1f ms)%n", ms, budgetMs);
		assertTrue(String.format("took %.2f ms, budget %.1f ms", ms, budgetMs), ms <= budgetMs);
	}

	/** One overlap per tile while the camera eases, or one projection when the camera jumps. */
	private static LandingArea.Result solve(boolean jumped)
	{
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (int tx = 0; tx < TILES; tx++)
		{
			for (int ty = 0; ty < TILES; ty++)
			{
				CameraState first = NOW.translate(tx * 128, ty * 128, 0);
				List<CameraState> cameras = jumped ? List.of(first)
					: List.of(first, first.translate(20, 0, 0), first.translate(40, 0, 0));
				Shape box = Clickbox.overlap(cameras, camera -> Clickbox.of(camera, ALTAR));
				landings.add(new LandingArea.Landing(1,
					box == null ? List.of() : List.of(new LandingArea.Candidate(box, 1))));
			}
		}
		return LandingArea.solve(landings);
	}

	private static Shape recompute(boolean jumped)
	{
		LandingArea.Result result = solve(jumped);
		return result.safeRegion(result.getAim());
	}

	@Test
	public void altarClickbox()
	{
		assertWithin(0.5, () -> Clickbox.of(NOW, ALTAR));
	}

	@Test
	public void recomputeWithAJumpedCamera()
	{
		assertWithin(20, () -> recompute(true));
	}

	@Test
	public void spreadDisplayWithAnEasingCamera()
	{
		// What a recompute adds for drawing a spread-out landing area: the stacked targets and the least-travel spot.
		LandingArea.Result result = solve(false);
		assertWithin(25, () -> List.of(result.copies(), result.leastTravel()));
	}

	@Test
	public void recomputeWithAnEasingCamera()
	{
		assertWithin(50, () -> recompute(false));
	}

	@Test
	public void theCountdownsOutlineRoundALargeObject()
	{
		// Every frame of the last 3 ticks, at its farthest out: the most to join.
		Shape close = Clickbox.of(Cameras.settledOn(MODEL, 7104, 7104, -200, 0.834f, 0.9f, 1400),
			Meshes.placedAltar(7104 + 200, 7104 + 256, -200));
		assertWithin(12, () -> Clickbox.grown(close, 47));
	}

	@Test
	public void theWalkUpToAnObstacleAcrossTheScene()
	{
		// Once a tick with the countdown on, over the whole scene at worst: the far corner is reached last.
		int[][] flags = new int[104][104];
		assertWithin(5, () -> Walkable.steps(flags, 0, 0, List.of(new int[]{103, 103})));
	}
}
