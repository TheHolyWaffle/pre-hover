package com.theholywaffle.prehover.route;

import java.util.List;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class TransitionTrackerTest
{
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
		r.tracker.animationStarted(102, false);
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
		r.tracker.animationStarted(101, false);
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
		r.tracker.animationStarted(101, true);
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
