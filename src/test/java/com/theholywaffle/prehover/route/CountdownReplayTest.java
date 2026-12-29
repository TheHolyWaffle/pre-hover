package com.theholywaffle.prehover.route;

import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** Recorded sessions replayed: the free tick expected after each tick and click against the one the game gave. */
public class CountdownReplayTest
{
	@Test
	public void aWallWalkedUpToCountsDownToTheRealFreeTick() throws Exception
	{
		// The third lap's walk back takes 20 ticks.
		assertEquals(1, check(Replay.of("countdown-seers-laps.json"), "Climb-up"));
	}

	@Test
	public void aTightropeCountsDownToTheRealFreeTick() throws Exception
	{
		assertEquals(1, check(Replay.of("countdown-seers-laps.json"), "Cross"));
	}

	@Test
	public void roofGapsAndEdgesCountDownToTheRealFreeTick() throws Exception
	{
		assertEquals(4, check(Replay.of("countdown-seers-laps.json"), "Jump"));
	}

	@Test
	public void aLadderCountsDownToTheRealFreeTick() throws Exception
	{
		Replay r = Replay.of("countdown-rope-ladder.json");
		assertEquals(3, check(r, "Climb-up"));
		assertEquals(3, check(r, "Climb-down"));
	}

	@Test
	public void aClimbTimedWrongWhileTheClientHungGetsItsCountdownBack() throws Exception
	{
		// Told nothing about the hangs: the counts that come out of them have to wear out by themselves.
		Replay r = Replay.of("countdown-troll-rocks-hangs.json");
		List<Integer> took = new ArrayList<>();
		List<Integer> off = new ArrayList<>();
		for (Arrival a : r.arrived)
		{
			if (a.getTrigger().get(0).getLocation().equals(new Tile(2839, 3693, 0)))
			{
				int free = r.freedOn.stream().filter(t -> t >= a.getTick()).findFirst().orElseThrow(AssertionError::new);
				int expected = r.expectedAfterTick.get(a.getTick());
				took.add(free - a.getTick());
				off.add(expected == -1 ? null : expected - free);
			}
		}
		assertEquals(List.of(6, 2, 5, 6, 6, 6, 5, 6, 6, 6), took);
		// Back after two that were timed right. The hang in the seventh cut that one short, and hides one more.
		assertEquals(Arrays.asList(null, null, null, null, null, 0, 1, null, 0, 0), off);
	}

	@Test
	public void aTeleportCountsDownToTheRealFreeTick() throws Exception
	{
		assertEquals(4, check(Replay.of("countdown-teleport-house.json"), "Cast Teleport to House"));
		assertEquals(2, check(Replay.of("transition-diary-cape-walk-clicks.json"), "Karamja (Shilo)"));
	}

	@Test
	public void aFairyRingCountsDownToTheTickAfterItsLanding() throws Exception
	{
		// Not to the end of its arrival animation, 3 ticks later: the game lets go before.
		Replay r = Replay.of("countdown-fairy-ring-zanaris.json");
		// Recorded without a collision map, so the walk up to the ring has no estimate here: counted from the ring's
		// animation, 3 ticks before landing. Each way in is timed on its first two trips.
		Map<String, Integer> seen = new HashMap<>();
		List<String> wrong = new ArrayList<>();
		int counted = 0;
		for (Arrival a : r.arrived)
		{
			String option = a.getTrigger().get(0).getOption();
			if (!option.startsWith("Ring-") || seen.merge(option, 1, Integer::sum) <= FreeTicks.MIN_COUNT)
			{
				continue;
			}
			counted++;
			assertTrue(r.freedOn.contains(a.getTick() + 1));
			for (int t = a.getTick() - 3; t <= a.getTick(); t++)
			{
				if (r.expectedAfterTick.get(t) != a.getTick() + 1)
				{
					wrong.add(option + " tick " + t + ": " + r.expectedAfterTick.get(t));
				}
			}
		}
		assertEquals(List.of(), wrong);
		// Zanaris twice, AJP once.
		assertEquals(3, counted);
	}

	@Test
	public void timingsFromBeforeAnAnimationWasKnownToLetGoDontKeepTheCountdownAway() throws Exception
	{
		// An existing profile: every trip timed to the end of the arrival animation, as before walk offs were seen.
		JsonObject before = Fixtures.json("countdown-fairy-ring-zanaris.json");
		before.getAsJsonArray("events").forEach(e -> e.getAsJsonObject().remove("dest"));
		RouteBook book = new RouteBook();
		Replay.of(book, before);
		assertEquals(false, book.freesPlayer(3266));
		Replay r = Replay.of(book, "countdown-fairy-ring-zanaris.json");
		// The first trip replaces the old timings, so the third counts down, as on a route never timed before.
		assertEquals(Integer.valueOf(1550), r.expectedAfterTick.get(1548));
		assertEquals(Integer.valueOf(1577), r.expectedAfterTick.get(1575));
	}

	@Test
	public void theNextCastCountsDownAfterOneThatLandedWhereItWasCast() throws Exception
	{
		// Landing on the same tile is only told as the next cast's animation starts.
		Replay r = Replay.of("transition-cape-spam.json");
		int i = 0;
		while (r.arrived.get(i).getReason() != Arrival.Reason.CAST_SAME_TILE)
		{
			i++;
		}
		int next = r.arrived.get(i + 1).getTick();
		for (int t = r.arrived.get(i).getTick(); t < next; t++)
		{
			assertEquals("tick " + t, Integer.valueOf(next), r.expectedAfterTick.get(t));
		}
	}

	@Test
	public void aHopOverInATickHasNoCountdown() throws Exception
	{
		Replay r = Replay.of("transition-boulder.json");
		assertTrue(r.expectedAfterClick.values().stream().allMatch(t -> t == -1));
		// But for the last tick of one clicked a tick before the game got to it, which is too short to show.
		r.expectedAfterTick.forEach((tick, expected) -> assertTrue(expected == -1
			|| expected == tick + 1 && r.freedOn.contains(expected)));
	}

	/**
	 * Holds every transition whose first click was {@code option} to its real free tick, and returns how many had been
	 * timed before. After a tick: exact. After the click: at most a tick early, for one the server got a tick later.
	 * The first two times nothing is expected.
	 */
	private static int check(Replay r, String option)
	{
		Map<String, Integer> seen = new HashMap<>();
		int counted = 0;
		int previousFree = 0;
		for (int i = 0; i < r.arrived.size(); i++)
		{
			Arrival a = r.arrived.get(i);
			int free = r.freedOn.stream().filter(t -> t >= a.getTick()).findFirst().orElseThrow(AssertionError::new);
			int before = seen.merge(RouteBook.chainKey(a.getTrigger()), 1, Integer::sum) - 1;
			if (a.getTrigger().get(0).getOption().equals(option))
			{
				// Clicked while the one before still held the player, it counts from later on.
				int click = Math.max(r.clickedOn.get(i), previousFree + 1);
				List<String> wrong = new ArrayList<>();
				for (int t = click; t <= a.getTick(); t++)
				{
					if (r.expectedAfterClick.containsKey(t))
					{
						int expected = r.expectedAfterClick.get(t);
						if (before < FreeTicks.MIN_COUNT ? expected != -1 : expected != free && expected != free - 1)
						{
							wrong.add("click " + t + ": " + expected);
						}
					}
				}
				for (int t = click; t < free; t++)
				{
					int expected = r.expectedAfterTick.get(t);
					if (expected != (before < FreeTicks.MIN_COUNT ? -1 : free))
					{
						wrong.add("tick " + t + ": " + expected);
					}
				}
				assertEquals("freed on " + free, List.of(), wrong);
				counted += before < FreeTicks.MIN_COUNT ? 0 : 1;
			}
			previousFree = free;
		}
		return counted;
	}
}
