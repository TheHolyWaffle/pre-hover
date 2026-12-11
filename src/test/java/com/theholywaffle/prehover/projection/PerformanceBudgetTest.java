package com.theholywaffle.prehover.projection;

import com.theholywaffle.prehover.landing.LandingArea;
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
	private static final int MOMENTS = 3;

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

	/**
	 * What one recompute does for the area: a clickbox per tile and click moment, then the solve and the region
	 * drawn. {@code jumped}: the camera jumps, so the moments are one landing per tile.
	 */
	private static Object recompute(boolean jumped)
	{
		List<LandingArea.Landing> landings = new ArrayList<>();
		for (int tx = 0; tx < TILES; tx++)
		{
			for (int ty = 0; ty < TILES; ty++)
			{
				// A jumped camera is the same at every moment: one landing with their weight, as the plugin builds it.
				int moments = jumped ? 1 : MOMENTS;
				for (int m = 0; m < moments; m++)
				{
					CameraState camera = NOW.translate(tx * 128 + m * 20, ty * 128, 0);
					landings.add(new LandingArea.Landing(1.0 / moments,
						List.of(new LandingArea.Candidate(Clickbox.of(camera, ALTAR), 1))));
				}
			}
		}
		LandingArea.Result result = LandingArea.solve(landings);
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
	public void recomputeWithAnEasingCamera()
	{
		assertWithin(50, () -> recompute(false));
	}
}
