package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.Fixtures;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class TransitionTrackerTest
{
	private static final ClickKey EDGE = new ClickKey(ClickKey.Kind.OBJECT, 14931, "Jump", new Tile(3205, 3200, 1));

	private static String trigger(Arrival a)
	{
		return RouteBook.chainKey(a.getTrigger());
	}

	@Test
	public void ladderArrivesOnThePlaneChange() throws Exception
	{
		Replay r = Replay.of("transition-ladder.json");
		assertEquals(2, r.landed.size());
		Arrival up = r.landed.get(0);
		assertEquals(Arrival.Reason.PLANE, up.getReason());
		assertEquals(new Tile(1232, 3755, 1), up.getLanding());
		assertEquals(new Tile(1233, 3755, 0), up.getFrom());
		assertTrue(trigger(up), trigger(up).startsWith("OBJECT:34477:Climb-up@"));
		assertEquals(3, up.getTailTicks());
		assertNull(up.getStandIn());
		assertEquals(new Tile(1233, 3755, 0), r.landed.get(1).getLanding());
	}

	@Test
	public void houseLandingIsTheTileAfterTheSettle() throws Exception
	{
		Replay r = Replay.of("transition-spirit-tree-house.json");
		assertEquals(1, r.arrived.size());
		assertEquals(1, r.landed.size());
		Arrival a = r.landed.get(0);
		assertEquals(Arrival.Reason.LOADING, a.getReason());
		assertEquals(280, a.getTick());
		assertEquals(new Tile(1948, 7044, 2), r.arrived.get(0).getLanding());
		assertEquals(new Tile(1947, 7053, 3), a.getLanding());
		assertTrue(trigger(a).startsWith("OBJECT:33733:Your house@"));
		assertArrayEquals(new int[]{1, -9}, a.getStandIn());
		assertEquals(List.of(true), r.settlingOnArrival);
		assertEquals(List.of(false), r.settlingOnLanding);
	}

	@Test
	public void fairyRingChainKeepsTheCodeAndIgnoresTheSameTileEndOnTheLoadTick() throws Exception
	{
		Replay r = Replay.of("transition-fairy-ring.json");
		assertEquals(1, r.landed.size());
		Arrival a = r.landed.get(0);
		assertEquals(Arrival.Reason.LOADING, a.getReason());
		assertEquals(new Tile(1302, 3762, 0), a.getLanding());
		assertEquals("WIDGET:24969296:Use code C I R > WIDGET:26083354:Confirm", trigger(a));
	}

	@Test
	public void rockClimbLandsWhereTheHopsEnd() throws Exception
	{
		Replay r = Replay.of("transition-rock-climb.json");
		List<Arrival> landed = r.landed;
		assertEquals(2, landed.size());
		assertEquals(Arrival.Reason.JUMP, landed.get(0).getReason());
		// The 2-tile step after the first climb's animation could be a minimap click: it isn't followed.
		assertEquals(new Tile(1324, 3785, 0), landed.get(0).getLanding());
		assertEquals(new Tile(1324, 3795, 0), landed.get(1).getLanding());
		assertTrue(trigger(landed.get(1)).startsWith("OBJECT:34396:Climb@"));
	}

	@Test
	public void aHopOverAnObstacleIsAJumpButARunIsNot()
	{
		List<Arrival> landed = new ArrayList<>();
		TransitionTracker t = new TransitionTracker(new TransitionTracker.Listener()
		{
			@Override
			public void arrived(Arrival arrival)
			{
			}

			@Override
			public void landed(Arrival arrival)
			{
				landed.add(arrival);
			}
		});
		ClickKey boulder = new ClickKey(ClickKey.Kind.OBJECT, 33312, "Cross", new Tile(2851, 3936, 0));
		Tile from = new Tile(2850, 3936, 0);
		Tile over = new Tile(2852, 3936, 0);
		t.tick(1, from, from);
		t.click(boulder, 2);
		t.tick(2, over, over, TickSignals.NONE);
		t.tick(3, over, over);
		assertTrue(landed.isEmpty());

		t.click(boulder, 10);
		t.tick(10, from, from, TickSignals.blocked());
		t.tick(11, from, from);
		assertEquals(1, landed.size());
		assertEquals(Arrival.Reason.JUMP, landed.get(0).getReason());
		assertEquals(from, landed.get(0).getLanding());
		assertEquals(over, landed.get(0).getFrom());
	}

	@Test
	public void aDoubleClickInOneTickCrossesThereAndBack()
	{
		List<Arrival> arrived = new ArrayList<>();
		TransitionTracker t = new TransitionTracker(new TransitionTracker.Listener()
		{
			@Override
			public void arrived(Arrival arrival)
			{
				arrived.add(arrival);
			}

			@Override
			public void landed(Arrival arrival)
			{
			}
		});
		ClickKey boulder = new ClickKey(ClickKey.Kind.OBJECT, 33312, "Cross", new Tile(2851, 3936, 0));
		Tile west = new Tile(2850, 3936, 0);
		Tile east = new Tile(2852, 3936, 0);
		t.tick(46, west, west);
		t.click(boulder, 47);
		t.click(boulder, 47);
		t.tick(47, east, east, TickSignals.blocked());
		assertEquals(List.of(boulder), t.getPending());
		t.tick(48, west, west, TickSignals.blocked());
		t.tick(49, west, west);
		assertEquals(2, arrived.size());
		assertEquals(west, arrived.get(1).getLanding());
		assertTrue(t.getPending().isEmpty());

		// A double click that only moves the player once leaves nothing behind.
		t.click(boulder, 60);
		t.click(boulder, 60);
		t.tick(60, east, east, TickSignals.blocked());
		t.tick(63, east, east);
		assertTrue(t.getPending().isEmpty());
	}

	private static final class Recorder implements TransitionTracker.Listener
	{
		final List<Arrival> arrived = new ArrayList<>();
		final List<Arrival> landed = new ArrayList<>();

		@Override
		public void arrived(Arrival arrival)
		{
			arrived.add(arrival);
		}

		@Override
		public void landed(Arrival arrival)
		{
			landed.add(arrival);
		}
	}

	@Test
	public void aLongWalkUpToTheObjectKeepsItsClick()
	{
		Recorder r = new Recorder();
		TransitionTracker t = new TransitionTracker(r);
		Tile ladder = new Tile(3200, 3200, 0);
		ClickKey climb = new ClickKey(ClickKey.Kind.OBJECT, 16683, "Climb-up", ladder);
		t.tick(1, new Tile(3200, 3250, 0), new Tile(3200, 3250, 0));
		t.click(climb, 2);
		// Walking one tile a tick: 49 ticks to get there.
		for (int i = 1; i < 50; i++)
		{
			Tile at = new Tile(3200, 3250 - i, 0);
			t.tick(2 + i, at, at);
		}
		assertEquals(List.of(climb), t.getPending());
		Tile up = new Tile(3200, 3201, 1);
		t.tick(60, up, up);
		assertEquals(1, r.arrived.size());
		assertEquals(Arrival.Reason.PLANE, r.arrived.get(0).getReason());
	}

	@Test
	public void standingStillLetsAClickGoStale()
	{
		TransitionTracker t = new TransitionTracker(new Recorder());
		Tile here = new Tile(3200, 3250, 0);
		t.tick(1, here, here);
		t.click(new ClickKey(ClickKey.Kind.OBJECT, 16683, "Climb-up", new Tile(3200, 3200, 0)), 2);
		for (int tick = 3; tick <= 2 + TransitionTracker.CHAIN_TIMEOUT_TICKS + 1; tick++)
		{
			t.tick(tick, here, here);
		}
		assertTrue(t.getPending().isEmpty());
	}

	@Test
	public void aMenuTheChainOpenedKeepsItWhileOpen()
	{
		TransitionTracker t = new TransitionTracker(new Recorder());
		Tile here = new Tile(3200, 3250, 0);
		ClickKey ring = new ClickKey(ClickKey.Kind.OBJECT, 29560, "Configure", new Tile(3201, 3250, 0));
		ClickKey confirm = new ClickKey(ClickKey.Kind.WIDGET, 26083354, "Confirm", null);
		t.tick(1, here, here);
		t.click(ring, 2);
		t.interfaceOpened(398, 3);
		for (int tick = 3; tick <= 80; tick++)
		{
			t.tick(tick, here, here);
		}
		t.click(confirm, 80);
		assertEquals(List.of(ring, confirm), t.getPending());

		// Closed: stale as usual.
		t.interfaceClosed(398);
		for (int tick = 81; tick <= 80 + TransitionTracker.CHAIN_TIMEOUT_TICKS + 1; tick++)
		{
			t.tick(tick, here, here);
		}
		assertTrue(t.getPending().isEmpty());
	}

	@Test
	public void anOverlayThatLoadsLaterDoesntKeepTheChain()
	{
		TransitionTracker t = new TransitionTracker(new Recorder());
		Tile here = new Tile(3200, 3250, 0);
		t.tick(1, here, here);
		t.click(new ClickKey(ClickKey.Kind.OBJECT, 16683, "Climb-up", new Tile(3201, 3250, 0)), 2);
		t.interfaceOpened(400, 2 + TransitionTracker.CHAIN_STEP_TICKS + 1);
		for (int tick = 3; tick <= 2 + TransitionTracker.CHAIN_TIMEOUT_TICKS + 1; tick++)
		{
			t.tick(tick, here, here);
		}
		assertTrue(t.getPending().isEmpty());
	}

	@Test
	public void anAnimationAfterWalkingUpBelongsToTheClick()
	{
		Recorder r = new Recorder();
		TransitionTracker t = new TransitionTracker(r);
		Tile rocks = new Tile(3200, 3200, 0);
		ClickKey climb = new ClickKey(ClickKey.Kind.OBJECT, 34397, "Climb", rocks);
		t.tick(1, new Tile(3200, 3220, 0), new Tile(3200, 3220, 0));
		t.click(climb, 2);
		for (int i = 1; i <= 19; i++)
		{
			Tile at = new Tile(3200, 3220 - i, 0);
			t.tick(2 + i, at, at);
		}
		// 20 ticks after the click, right after reaching the rocks.
		t.animationStarted(22, false, -1);
		t.tick(22, new Tile(3200, 3201, 0), new Tile(3200, 3201, 0));
		assertTrue(t.getPending().containsAll(List.of(climb)));
	}

	@Test
	public void forcedMovementIsFollowedWhileItPlaysHoweverLong()
	{
		Recorder r = new Recorder();
		TransitionTracker t = new TransitionTracker(r);
		ClickKey log = new ClickKey(ClickKey.Kind.OBJECT, 23145, "Walk-across", new Tile(2474, 3435, 0));
		Tile start = new Tile(2474, 3436, 0);
		t.tick(1, start, start);
		t.click(log, 2);
		// A jump onto the obstacle, then a tile a tick over tiles walking can't reach, then still playing as the last
		// step lands.
		Tile on = new Tile(2474, 3433, 0);
		t.tick(3, on, on, TickSignals.drawn(false, 0, 384));
		for (int i = 4; i <= 13; i++)
		{
			Tile at = new Tile(2474, 3436 - i, 0);
			t.tick(i, at, at, TickSignals.drawn(false, 0, 64));
		}
		Tile end = new Tile(2474, 3423, 0);
		t.tick(15, end, end, TickSignals.drawn(true, 0, 96));
		t.tick(16, end, end, TickSignals.drawn(true, 0, 0));
		assertEquals(1, r.arrived.size());
		assertEquals(1, r.landed.size());
		assertEquals(end, r.landed.get(0).getLanding());
	}

	@Test
	public void boulderHopsBothWaysAreEachAnArrival() throws Exception
	{
		Replay r = Replay.of("transition-boulder.json");
		Tile west = new Tile(2850, 3936, 0);
		Tile east = new Tile(2852, 3936, 0);
		// Every hop in the recording, including the second of each same-tick double click and the one followed by a
		// walk click in its own tick.
		assertEquals(List.of(137, 140, 145, 146, 148, 149, 150, 152, 153),
			r.arrivalTicks());
		for (Arrival a : r.arrived)
		{
			assertEquals(Arrival.Reason.JUMP, a.getReason());
			assertEquals(a.getFrom().equals(west) ? east : west, a.getLanding());
		}
		// Landed where each hop put the player, not where a walk clicked in the same tick took them next.
		for (Arrival a : r.landed)
		{
			assertTrue(a.toString(), a.getLanding().equals(west) || a.getLanding().equals(east));
		}
	}

	@Test
	public void aLongWalkUpToTheBoulderKeepsItsClick() throws Exception
	{
		Replay r = Replay.of("transition-boulder-long-walk.json");
		assertEquals(1, r.arrived.size());
		assertEquals(229, r.arrived.get(0).getTick());
		assertTrue(trigger(r.arrived.get(0)).startsWith("OBJECT:33312:Cross@"));
	}

	@Test
	public void spamCastingTeleportToHouseLandsOnceWhereThePohSettles() throws Exception
	{
		Replay r = Replay.of("transition-house-spam-cast.json");
		List<Arrival> casts = r.landed.stream().filter(a -> trigger(a).startsWith("TAB:14286882"))
			.collect(Collectors.toList());
		assertEquals(1, casts.size());
		assertEquals(new Tile(1922, 7051, 2), casts.get(0).getLanding());
		assertArrayEquals(new int[]{1, -1}, casts.get(0).getStandIn());
	}

	@Test
	public void aFairyRingCodeReadForAMinuteKeepsItsChain() throws Exception
	{
		Replay r = Replay.of("transition-fairy-ring-slow.json");
		assertEquals(1, r.arrived.size());
		Arrival a = r.arrived.get(0);
		assertEquals(Arrival.Reason.LOADING, a.getReason());
		assertEquals(367, a.getTick());
		assertEquals("[OBJECT:29229:Ring-configure@1964,7043,2, WIDGET:24969358:Use code B I Q,"
			+ " WIDGET:26083354:Confirm]", a.getTrigger().toString());
		assertEquals(new Tile(3251, 3095, 0), r.landed.get(0).getLanding());
	}

	@Test
	public void theLastFairyRingCodePickedIsTheRoute() throws Exception
	{
		Replay r = Replay.of("transition-fairy-ring-codes.json");
		assertEquals(1, r.arrived.size());
		assertEquals("OBJECT:29229:Fairy ring CIS@1964,7043,2", trigger(r.arrived.get(0)));
		assertEquals(new Tile(1639, 3868, 0), r.landed.get(0).getLanding());
	}

	@Test
	public void climbingRocksClickedFromAfarArriveAfterTheRunUp() throws Exception
	{
		Replay r = Replay.of("transition-rocks-walk-up.json");
		assertEquals(1, r.landed.size());
		Arrival a = r.landed.get(0);
		assertEquals(Arrival.Reason.JUMP, a.getReason());
		assertEquals(239, a.getTick());
		assertEquals(new Tile(2946, 3439, 0), a.getFrom());
		assertEquals(new Tile(2943, 3439, 0), a.getLanding());
	}

	@Test
	public void aStileIsCrossedOnItsAnimationNotOnAMapReloadOnTheWay() throws Exception
	{
		Replay r = Replay.of("transition-stile.json");
		// The map reloaded at 254 as the player ran up to it: no arrival, and the run isn't followed.
		assertEquals(List.of(262, 269, 275), r.arrivalTicks());
		for (Arrival a : r.arrived)
		{
			assertEquals(Arrival.Reason.JUMP, a.getReason());
		}
		assertEquals(List.of(new Tile(2916, 3438, 0), new Tile(2919, 3438, 0), new Tile(2916, 3438, 0)),
			r.landed.stream().map(Arrival::getLanding).collect(Collectors.toList()));
	}

	/**
	 * Every recorded transition lands where the player first comes to rest after it: drawn on their tile with no
	 * animation playing. New recordings are checked too, so a rule fitted to one course shows up on another.
	 */
	@Test
	public void everyRecordedLandingIsWhereThePlayerFirstComesToRest() throws Exception
	{
		int checked = 0;
		for (String fixture : Fixtures.names("transition-"))
		{
			Replay r = Replay.of(fixture);
			JsonArray events = Fixtures.json(fixture).getAsJsonArray("events");
			for (int i = 0; i < r.landed.size(); i++)
			{
				Arrival a = r.landed.get(i);
				int next = i + 1 < r.arrived.size() ? r.arrived.get(i + 1).getTick() : Integer.MAX_VALUE;
				Tile rest = restAfter(events, a.getTick(), next);
				if (rest != null)
				{
					assertEquals(fixture + " at " + a.getTick(), rest, a.getLanding());
					checked++;
				}
			}
		}
		assertTrue("checked " + checked, checked >= 12);
	}

	/**
	 * The game drops clicks made before the player is free again, so none of them started the transition that came next:
	 * the click made again after it did. One right before the free tick may just have worked.
	 */
	@Test
	public void noRecordedTransitionIsCountedFromAClickTheGameDropped() throws Exception
	{
		List<String> fixtures = new ArrayList<>(Fixtures.names("transition-"));
		fixtures.addAll(Fixtures.names("countdown-"));
		int checked = 0;
		for (String fixture : fixtures)
		{
			Replay r = Replay.of(fixture);
			for (int i = 1; i < r.arrived.size(); i++)
			{
				int before = r.arrived.get(i - 1).getTick();
				int at = r.arrived.get(i).getTick();
				int clicked = r.clickedOn.get(i);
				int free = r.freedOn.stream().filter(t -> t >= before && t < at).findFirst().orElse(before);
				assertTrue(fixture + " at " + at + ": clicked on " + clicked + ", free on " + free,
					clicked >= free);
				checked++;
			}
		}
		assertTrue("checked " + checked, checked >= 100);
	}

	@Test
	public void aClickTheGameDroppedIsCountedFromWhereItIsMadeAgain()
	{
		TransitionTracker t = jumpedAndFreeOn13();
		Tile roof = new Tile(3200, 3200, 1);
		t.click(EDGE, 12);
		t.tick(13, roof, roof);
		assertEquals(13, t.getFreeTick());
		t.click(EDGE, 14);
		assertEquals(14, t.getPendingProgress().getClickTick());
	}

	@Test
	public void aDroppedClickIsNotCountedFromThoughTheGroundClickedNextMovesThePlayer()
	{
		TransitionTracker t = jumpedAndFreeOn13();
		Tile roof = new Tile(3200, 3200, 1);
		Tile walked = new Tile(3201, 3200, 1);
		t.click(EDGE, 12);
		t.tick(13, roof, roof);
		t.tick(14, walked, walked);
		t.click(EDGE, 15);
		assertEquals(15, t.getPendingProgress().getClickTick());
	}

	@Test
	public void aClickRightBeforeTheFreeTickThatSetsThePlayerOffKeepsCounting()
	{
		TransitionTracker t = jumpedAndFreeOn13();
		Tile roof = new Tile(3200, 3200, 1);
		Tile walked = new Tile(3201, 3200, 1);
		t.click(EDGE, 13);
		t.tick(13, roof, roof);
		t.tick(14, walked, walked);
		t.click(EDGE, 15);
		assertEquals(13, t.getPendingProgress().getClickTick());
	}

	/** Jumped onto a roof on tick 10, with a landing animation that ends on tick 13. */
	private static TransitionTracker jumpedAndFreeOn13()
	{
		TransitionTracker t = new TransitionTracker(new Recorder());
		Tile ground = new Tile(3200, 3200, 0);
		Tile roof = new Tile(3200, 3200, 1);
		t.tick(8, ground, ground);
		t.click(new ClickKey(ClickKey.Kind.OBJECT, 14927, "Climb-up", ground), 9);
		t.tick(9, ground, ground);
		t.animationStarted(10, false, -1);
		for (int tick = 10; tick < 13; tick++)
		{
			t.tick(tick, roof, roof);
		}
		t.animationEnded(13);
		return t;
	}

	/**
	 * The key tile of the first tick in ({@code after}, {@code before}) drawn on its tile with no animation; null when a
	 * walk clicked on that tick moves the player first, before they're drawn at rest.
	 */
	private static Tile restAfter(JsonArray events, int after, int before)
	{
		boolean animating = false;
		int walkClickTick = -1;
		JsonArray last = null;
		for (JsonElement el : events)
		{
			JsonObject e = el.getAsJsonObject();
			String type = e.get("type").getAsString();
			if (type.equals("anim"))
			{
				animating = e.get("id").getAsInt() != -1;
			}
			if (type.equals("click") && e.get("action").getAsString().equals("WALK"))
			{
				walkClickTick = e.get("tick").getAsInt();
			}
			if (!type.equals("tick") || !e.has("drawn"))
			{
				continue;
			}
			int tick = e.get("tick").getAsInt();
			JsonArray world = e.getAsJsonArray("world");
			boolean walkedOff = tick == walkClickTick && last != null && !world.equals(last)
				&& e.get("walkable").getAsBoolean();
			last = world;
			if (tick <= after || tick >= before)
			{
				continue;
			}
			if (walkedOff)
			{
				return null;
			}
			JsonArray drawn = e.getAsJsonArray("drawn");
			if (!animating && drawn.get(0).getAsInt() == 0 && drawn.get(1).getAsInt() == 0)
			{
				JsonArray key = e.getAsJsonArray("key");
				return new Tile(key.get(0).getAsInt(), key.get(1).getAsInt(), key.get(2).getAsInt());
			}
		}
		return null;
	}

	@Test
	public void aTightropeArrivesOnItsFirstLongStepAndMovesThePlayerOnForTicks() throws Exception
	{
		Replay r = Replay.of("transition-seers-tightrope.json");
		assertEquals(1, r.landed.size());
		Arrival a = r.landed.get(0);
		assertEquals(111, a.getTick());
		assertEquals(1, a.getTailTicks());
		assertEquals(7, a.getMoveTicks());
		// Its last step, off the rope, is one walking could make.
		assertEquals(new Tile(2710, 3480, 2), a.getLanding());
	}

	@Test
	public void aTightropeClickedAgainWhileWalkingUpIsOneCrossing() throws Exception
	{
		Replay r = Replay.of("transition-seers-tightrope-spam.json");
		assertEquals(1, r.landed.size());
		assertEquals(new Tile(2710, 3480, 2), r.landed.get(0).getLanding());
	}

	@Test
	public void rocksClimbedWithoutAnAnimationAreACrossing() throws Exception
	{
		Replay r = Replay.of("transition-troll-rocks.json");
		List<String> crossings = new ArrayList<>();
		for (Arrival a : r.landed)
		{
			crossings.add(a.getTrigger() + " " + a.getFrom() + " > " + a.getLanding());
		}
		String east = "[OBJECT:16464:Climb@2839,3693,0] 2839,3693,0 > 2844,3693,0";
		String west = "[OBJECT:16464:Climb@2843,3693,0] 2844,3693,0 > 2838,3693,0";
		assertEquals(List.of(east, west, east, west, east), crossings);
	}

	@Test
	public void aWalkClickedDuringAClimbDoesNotLandItBetweenPlanes() throws Exception
	{
		Replay r = Replay.of("transition-seers-wall-walk-clicks.json");
		assertEquals(1, r.landed.size());
		assertEquals(new Tile(2729, 3491, 3), r.landed.get(0).getLanding());
	}

	@Test
	public void clicksWorkAgainOnceTheTransitionsAnimationAndForcedMovesAreOver() throws Exception
	{
		Replay r = Replay.of("transition-seers-laps-click-spam.json");
		// Each the tick before the first click the game took: spam clicks before it were ignored. The fixture starts
		// mid-tightrope, too far from it for a crossing; the jump at 345 isn't seen: a walk clicked as it started
		// drops it.
		assertEquals(List.of(175, 184, 190, 217, 228, 241, 248, 257, 264, 291, 306, 322, 334, 356), r.freedOn);
	}

	@Test
	public void aGapClickedTwiceInATickIsOneJumpThroughItsPlaneChange() throws Exception
	{
		Replay r = Replay.of("transition-seers-laps-click-spam.json");
		for (Arrival a : r.landed)
		{
			assertNotEquals("landed mid-jump at " + a.getTick(), new Tile(2710, 3474, 2), a.getLanding());
		}
	}

	@Test
	public void aWallClickedTwiceInATickIsOneClimbThroughBothPlaneChanges() throws Exception
	{
		Replay r = Replay.of("transition-seers-wall-double-click.json");
		assertEquals(1, r.landed.size());
		assertEquals(new Tile(2729, 3489, 0), r.landed.get(0).getFrom());
		assertEquals(new Tile(2729, 3491, 3), r.landed.get(0).getLanding());
	}

	@Test
	public void runningThroughALagSpikeFarFromTheObjectClickedIsNoTransition() throws Exception
	{
		Replay r = Replay.of("transition-seers-wall-lag-spike.json");
		assertEquals(1, r.landed.size());
		assertEquals(new Tile(2729, 3489, 0), r.landed.get(0).getFrom());
		assertEquals(new Tile(2729, 3491, 3), r.landed.get(0).getLanding());
	}

	@Test
	public void clicksOnlyWorkAfterTheStepOffTheLastRock() throws Exception
	{
		Replay r = Replay.of("transition-troll-rocks-down-step-off.json");
		assertEquals(new Tile(2838, 3693, 0), r.landed.get(0).getLanding());
		// Still on the last rock at 865, off it at 866 and held through that: clicks before 867 do nothing.
		assertEquals(List.of(867), r.freedOn);
	}

	@Test
	public void aWalkClickedAsTheGameStepsThePlayerOffTheLastRockDoesntFreeThemEarly() throws Exception
	{
		// The worst case for telling a walk off from forced movement: the step off is one a walk could make, after a
		// still tick, and towards where the player clicked just before it.
		JsonObject fixture = Fixtures.json("transition-troll-rocks-down-step-off.json");
		JsonArray events = new JsonArray();
		for (JsonElement el : fixture.getAsJsonArray("events"))
		{
			JsonObject e = el.getAsJsonObject();
			int tick = e.has("tick") ? e.get("tick").getAsInt() : -1;
			if (e.get("type").getAsString().equals("tick") && tick == 866)
			{
				JsonObject walk = new Gson().fromJson("{type: click, tick: 866, option: 'Walk here', target: '', action: WALK,"
					+ " id: 0, itemId: 0, param0: 0, param1: 0}", JsonObject.class);
				events.add(walk);
			}
			if (e.get("type").getAsString().equals("tick") && tick >= 866 && tick <= 868)
			{
				e.add("dest", new Gson().fromJson("[2835, 3693, 0]", JsonArray.class));
			}
			events.add(e);
		}
		fixture.add("events", events);
		Replay r = Replay.of(new RouteBook(), fixture);
		assertEquals(List.of(867), r.freedOn);
	}

	@Test
	public void aClickShowsAnAnimationLetsGoThoughItPlaysOn() throws Exception
	{
		Replay r = Replay.of("countdown-fairy-ring-zanaris.json");
		List<Integer> rings = new ArrayList<>();
		for (Arrival a : r.arrived)
		{
			if (a.getTrigger().get(0).getOption().startsWith("Ring-"))
			{
				rings.add(a.getTick());
			}
		}
		assertEquals(List.of(1490, 1524, 1549, 1576, 1602, 1624, 1646), rings);
		// The first time, the arrival animation still seemed to hold the player, until a walk clicked a tick
		// after landing moved them on the next: known a tick later still, once they walked on. From then on it lets go.
		assertTrue(r.freedOn.contains(1491));
		assertTrue(r.book.freesPlayer(3266));
		for (int ring : rings.subList(1, rings.size()))
		{
			assertTrue("ring at " + ring, r.freedOn.contains(ring + 1));
		}
	}

	@Test
	public void aWalkOffNeedsTheWalkFlag() throws Exception
	{
		// Recorded before the flag was: the first trip's walk off proves nothing, so the animation holds the player to its end.
		JsonObject fixture = Fixtures.json("countdown-fairy-ring-zanaris.json");
		for (JsonElement el : fixture.getAsJsonArray("events"))
		{
			el.getAsJsonObject().remove("dest");
		}
		Replay r = Replay.of(new RouteBook(), fixture);
		assertFalse(r.book.freesPlayer(3266));
		assertFalse(r.freedOn.contains(1491));
		assertTrue(r.freedOn.contains(1494));
	}

	@Test
	public void theRocksClickedTheTickAfterTheStepOffDoNothing() throws Exception
	{
		Replay r = Replay.of("transition-troll-rocks-down-click-after-step-off.json");
		assertEquals(new Tile(2838, 3693, 0), r.landed.get(0).getLanding());
		// Off the last rock at 101: the click before 102 did nothing, so the player was still held then.
		assertEquals(List.of(102), r.freedOn);
	}

	@Test
	public void rocksClimbedBackAndForthAreFreeWhenTheClickRightAfterWorks() throws Exception
	{
		Replay r = Replay.of("transition-troll-rocks-laps.json");
		assertEquals(10, r.landed.size());
		for (int i = 0; i < r.landed.size(); i++)
		{
			assertEquals(new Tile(i % 2 == 0 ? 2844 : 2838, 3693, 0), r.landed.get(i).getLanding());
		}
		// Up: as the climbing animation ends. Down: the tick after the step off the last rock. Each next climb was
		// clicked on the tick after, and every one worked.
		assertEquals(List.of(18, 27, 36, 45, 54, 63, 72, 81, 90, 100), r.freedOn);
	}

	@Test
	public void aTeleportTakesClicksFromTheTickItLands() throws Exception
	{
		// Walks clicked right after each landing moved the player on the next tick.
		Replay diary = Replay.of("transition-diary-cape-walk-clicks.json");
		assertEquals(List.of(760, 766, 772, 779), diary.arrivalTicks());
		assertEquals(List.of(760, 766, 772, 779), diary.freedOn);
		assertTrue(diary.tracker.isFreeingTeleport());

		// Landing on the tile it was cast from is only known once the player stays there after the animation.
		Replay cape = Replay.of("transition-cape-same-tile-walk-click.json");
		assertEquals(List.of(1126), cape.arrivalTicks());
		assertEquals(List.of(1126), cape.freedOn);
	}

	@Test
	public void aTeleportOntoTheSameTileIsNotHeldByTheAnimationOfTheNextClick() throws Exception
	{
		// Each cast's landing is only told as the next one's animation starts.
		Replay spam = Replay.of("transition-cape-spam.json");
		assertEquals(spam.arrivalTicks(), spam.freedOn);

		Recorder r = new Recorder();
		TransitionTracker t = new TransitionTracker(r);
		Tile here = new Tile(1248, 3726, 0);
		t.tick(1, here, here);
		t.click(new ClickKey(ClickKey.Kind.ITEM, 9810, "Teleport", null), 2);
		t.animationStarted(2, true, -1);
		t.tick(2, here, here);
		t.animationEnded(5);
		t.tick(5, here, here);
		t.click(new ClickKey(ClickKey.Kind.OBJECT, 409, "Pray-at", new Tile(1249, 3726, 0)), 6);
		t.tick(6, here, here);
		t.animationStarted(7, false, -1);
		assertEquals(1, r.landed.size());
		t.tick(7, here, here);
		assertEquals(7, t.getFreeTick());
	}

	@Test
	public void aTeleportThatMovesOrAnimatesThePlayerOnFreesThemAfterThat() throws Exception
	{
		// Refilling the ectophial starts the tick after landing.
		Replay ectophial = Replay.of("transition-ectophial.json");
		assertEquals(List.of(721), ectophial.arrivalTicks());
		assertEquals(List.of(723), ectophial.freedOn);
		assertFalse(ectophial.tracker.isFreeingTeleport());

		// The house moves the player again a tick after its load.
		Replay house = Replay.of("countdown-teleport-house.json");
		int landings = 0;
		for (Arrival a : house.arrived)
		{
			if (a.getTrigger().get(0).getKind() == ClickKey.Kind.TAB)
			{
				assertFalse(house.freedOn.contains(a.getTick()));
				assertTrue(house.freedOn.contains(a.getTick() + 1));
				landings++;
			}
		}
		assertEquals(6, landings);
	}

	@Test
	public void aRopeLadderTakesClicksFromItsChangeOfPlane() throws Exception
	{
		Replay r = Replay.of("transition-rope-ladder-quick.json");
		// The climb's animation plays on past each change of plane, yet the ladder clicked again right after it
		// climbed every time.
		assertEquals(List.of(1344, 1347, 1351, 1354, 1357, 1360, 1363, 1367, 1372, 1375), r.freedOn);
		for (Arrival a : r.landed)
		{
			assertEquals(a.getFrom().getPlane() == 0 ? new Tile(1232, 3755, 1) : new Tile(1233, 3755, 0), a.getLanding());
		}
	}

	@Test
	public void aWalkClickedDuringAJumpsSlideDoesNotLandItMidJump() throws Exception
	{
		Replay r = Replay.of("transition-seers-gap-walk-clicks.json");
		assertEquals(1, r.landed.size());
		assertEquals(new Tile(2713, 3494, 2), r.landed.get(0).getLanding());
	}

	@Test
	public void aWalkClickedAsATightropeStartsDoesNotDropTheCrossing() throws Exception
	{
		Replay r = Replay.of("transition-seers-tightrope-walk-start.json");
		Arrival crossing = r.landed.get(0);
		assertEquals("[OBJECT:14932:Cross@2710,3489,2]", crossing.getTrigger().toString());
		assertEquals(new Tile(2710, 3480, 2), crossing.getLanding());
	}

	@Test
	public void rocksClickedAgainWhileClimbingAreOneCrossing() throws Exception
	{
		Replay r = Replay.of("transition-troll-rocks-spam.json");
		assertEquals(1, r.landed.size());
		assertEquals(new Tile(2844, 3693, 0), r.landed.get(0).getFrom());
		assertEquals(new Tile(2838, 3693, 0), r.landed.get(0).getLanding());
	}

	@Test
	public void aJumpClickedAgainLandsAfterItsPlaneChange() throws Exception
	{
		Replay r = Replay.of("transition-seers-gap-jump-spam.json");
		Arrival jump = r.landed.stream()
			.filter(a -> a.getTrigger().toString().equals("[OBJECT:14929:Jump@2710,3476,2]"))
			.findFirst().orElseThrow();
		assertEquals(new Tile(2710, 3472, 3), jump.getLanding());
	}

	@Test
	public void aWalkClickedOnATightropeDoesNotEndTheCrossing() throws Exception
	{
		Replay r = Replay.of("transition-seers-tightrope-walk-click.json");
		Arrival crossing = r.landed.get(0);
		assertEquals("[OBJECT:14932:Cross@2710,3489,2]", crossing.getTrigger().toString());
		assertEquals(new Tile(2710, 3480, 2), crossing.getLanding());
		assertEquals(7, crossing.getMoveTicks());
	}

	@Test
	public void aDropOffARoofLandsTicksAfterItsPlaneChange() throws Exception
	{
		Replay r = Replay.of("transition-seers-gap-drop.json");
		assertEquals(1, r.landed.size());
		Arrival a = r.landed.get(0);
		assertEquals(Arrival.Reason.PLANE, a.getReason());
		assertEquals(49, a.getTick());
		assertEquals(new Tile(2713, 3494, 2), a.getLanding());
		assertEquals(2, a.getMoveTicks());
		assertEquals(List.of(53), r.landedOn);
	}

	@Test
	public void aJumpUpOntoARoofLandsAfterItsPlaneChange() throws Exception
	{
		Replay r = Replay.of("transition-seers-gap-climb.json");
		assertEquals(1, r.landed.size());
		assertEquals(161, r.landed.get(0).getTick());
		assertEquals(new Tile(2710, 3472, 3), r.landed.get(0).getLanding());
		assertEquals(List.of(165), r.landedOn);
	}

	@Test
	public void aHopOverABoulderMovesThePlayerOnlyOnItsArrival() throws Exception
	{
		Replay r = Replay.of("transition-boulder.json");
		for (Arrival a : r.landed)
		{
			assertEquals(0, a.getMoveTicks());
		}
	}

	@Test
	public void steppingIntoTheFairyRingIsNotTheArrival() throws Exception
	{
		Replay r = Replay.of("transition-fairy-ring-step-in.json");
		assertEquals(1, r.arrived.size());
		assertEquals(Arrival.Reason.LOADING, r.arrived.get(0).getReason());
		assertEquals(554, r.arrived.get(0).getTick());
	}

	@Test
	public void runningOffAfterAnArrivalIsNotFollowedThoughItIsDrawnBehind()
	{
		Recorder r = new Recorder();
		TransitionTracker t = new TransitionTracker(r);
		ClickKey rocks = new ClickKey(ClickKey.Kind.OBJECT, 53255, "Climb-up", new Tile(2946, 3439, 0));
		Tile start = new Tile(2946, 3439, 0);
		Tile top = new Tile(2943, 3439, 0);
		t.tick(1, start, start);
		t.click(rocks, 2);
		t.tick(2, top, top, TickSignals.drawn(true, 384, 0));
		// Running off by the minimap (no click): drawn up to 4 tiles behind, as the stile recording shows a run.
		Tile off = new Tile(2941, 3439, 0);
		t.tick(3, off, off, TickSignals.drawn(true, 512, 0));
		assertEquals(1, r.landed.size());
		assertEquals(top, r.landed.get(0).getLanding());
	}

	@Test
	public void caveExitThroughAFade() throws Exception
	{
		Replay r = Replay.of("transition-cave-exit.json");
		assertEquals(1, r.landed.size());
		assertEquals(Arrival.Reason.LOADING, r.landed.get(0).getReason());
		assertEquals(new Tile(1311, 3807, 0), r.landed.get(0).getLanding());
		assertEquals(2, r.landed.get(0).getTailTicks());
	}

	@Test
	public void capeSpamCountsEveryCastIncludingSameTileLandings() throws Exception
	{
		Replay r = Replay.of("transition-cape-spam.json");
		long sameTile = r.landed.stream().filter(a -> a.getReason() == Arrival.Reason.CAST_SAME_TILE).count();
		assertEquals(1, sameTile);
		for (Arrival a : r.landed)
		{
			assertEquals("TAB:25362448:Teleport Farming cape(t)", trigger(a));
			assertTrue(a.getLanding().toString(), a.getLanding().getX() >= 1247 && a.getLanding().getX() <= 1249);
			assertTrue(a.getLanding().getY() >= 3724 && a.getLanding().getY() <= 3726);
		}
		assertEquals(9, r.landed.size());
	}

	@Test
	public void castWhileWalkingLandsWhereTheTeleportPutsThePlayer() throws Exception
	{
		Replay r = Replay.of("transition-cape-while-walking.json");
		assertTrue(r.landed.size() >= 4);
		for (Arrival a : r.landed)
		{
			Tile t = a.getLanding();
			assertTrue(a.toString(), t.getX() >= 1247 && t.getX() <= 1249 && t.getY() >= 3724 && t.getY() <= 3726);
			assertEquals("TAB:25362448:Teleport Farming cape(t)", trigger(a));
		}
		assertEquals(70, r.landed.get(0).getTick());
		assertEquals(78, r.landed.get(1).getTick());
	}

	@Test
	public void aSpellAfterAnObjectClickStartsItsOwnChain()
	{
		Replay r = new Replay();
		ClickKey search = new ClickKey(ClickKey.Kind.OBJECT, 34506, "Search", new Tile(1246, 3733, 0));
		ClickKey cape = new ClickKey(ClickKey.Kind.TAB, 25362448, "Teleport Farming cape(t)", null);
		r.tracker.click(search, 100);
		r.tracker.click(cape, 104);
		assertEquals(List.of(cape), r.tracker.getPending());
	}

	@Test
	public void aMenuPickAfterAnObjectClickContinuesItsChain()
	{
		Replay r = new Replay();
		ClickKey tree = new ClickKey(ClickKey.Kind.OBJECT, 33733, "Travel", new Tile(1250, 3750, 0));
		ClickKey pick = new ClickKey(ClickKey.Kind.WIDGET, 12255235, "Continue", null);
		r.tracker.click(tree, 100);
		r.tracker.click(pick, 104);
		assertEquals(List.of(tree, pick), r.tracker.getPending());
	}

	@Test
	public void anAnimationThatEndsWithoutMovingIsNoTransition()
	{
		Replay r = new Replay();
		Tile pool = new Tile(1922, 7051, 1);
		ClickKey drink = new ClickKey(ClickKey.Kind.OBJECT, 29241, "Drink", new Tile(1967, 7040, 2));
		r.tracker.tick(100, pool, pool);
		r.tracker.click(drink, 101);
		r.tracker.animationStarted(102, false, -1);
		r.tracker.tick(102, pool, pool);
		r.tracker.animationEnded(104);
		r.tracker.tick(104, pool, pool);
		r.tracker.tick(105, pool, pool);
		r.tracker.tick(106, pool, pool);
		assertTrue(r.tracker.getPending().isEmpty());
		assertTrue(r.arrived.isEmpty());
	}

	@Test
	public void aSpellThatDoesNotStartIsDropped()
	{
		Replay r = new Replay();
		Tile here = new Tile(1922, 7051, 1);
		ClickKey cast = new ClickKey(ClickKey.Kind.TAB, 14286882, "Cast Teleport to House", null);
		r.tracker.tick(100, here, here);
		r.tracker.click(cast, 101);
		for (int t = 101; t <= 105; t++)
		{
			r.tracker.tick(t, here, here);
		}
		assertEquals(List.of(cast), r.tracker.getPending());
		r.tracker.tick(107, here, here);
		assertTrue(r.tracker.getPending().isEmpty());
	}

	@Test
	public void aStepRightAfterAnAnimationWithoutTeleportGraphicIsAWalk()
	{
		Replay r = new Replay();
		Tile patch = new Tile(1238, 3728, 0);
		ClickKey pick = new ClickKey(ClickKey.Kind.OBJECT, 33176, "Pick", new Tile(1238, 3729, 0));
		ClickKey next = new ClickKey(ClickKey.Kind.OBJECT, 33176, "Pick", new Tile(1240, 3729, 0));
		r.tracker.tick(100, patch, patch);
		r.tracker.click(pick, 100);
		r.tracker.animationStarted(101, false, -1);
		r.tracker.tick(101, patch, patch);
		r.tracker.click(next, 102);
		r.tracker.animationEnded(103);
		r.tracker.tick(103, new Tile(1239, 3728, 0), new Tile(1239, 3728, 0));
		assertTrue(r.arrived.isEmpty());
	}

	@Test
	public void aTeleportOneTileAwayArrives()
	{
		Replay r = new Replay();
		Tile here = new Tile(1248, 3726, 0);
		Tile there = new Tile(1249, 3725, 0);
		ClickKey cape = new ClickKey(ClickKey.Kind.TAB, 25362448, "Teleport Farming cape(t)", null);
		r.tracker.tick(100, here, here);
		r.tracker.click(cape, 100);
		r.tracker.animationStarted(101, true, -1);
		r.tracker.tick(101, here, here);
		r.tracker.animationEnded(104);
		r.tracker.tick(104, there, there);
		assertEquals(1, r.arrived.size());
		assertEquals(Arrival.Reason.CAST, r.arrived.get(0).getReason());
	}

	@Test
	public void aMenuPickMayComeAfterWalkingUpToTheMenu()
	{
		Replay r = new Replay();
		ClickKey tree = new ClickKey(ClickKey.Kind.OBJECT, 30920, "Use", new Tile(3764, 3880, 1));
		ClickKey pick = new ClickKey(ClickKey.Kind.PICK, 608, "Verdant Valley", null);
		ClickKey late = new ClickKey(ClickKey.Kind.WIDGET, 39845896, "Continue", null);
		r.tracker.click(tree, 100);
		r.tracker.click(pick, 113);
		assertEquals(List.of(tree, pick), r.tracker.getPending());
		r.tracker.click(tree, 200);
		r.tracker.click(late, 213);
		assertEquals(List.of(late), r.tracker.getPending());
	}
}
