package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

/** Recorded sessions replayed through the tracker and the route book: where arrivals go and what's predicted. */
public class RouteReplayTest
{
	private static final Tile WEST = new Tile(2850, 3936, 0);
	private static final Tile EAST = new Tile(2852, 3936, 0);
	private static final Tile KALPHITE = new Tile(3251, 3095, 0);
	private static final Tile LIBRARY = new Tile(1639, 3868, 0);

	@Test
	public void theBoulderCrossedEachWayIsADestinationPerDirection() throws Exception
	{
		Replay r = Replay.of("transition-boulder.json");
		Destination east = r.recorded.get(0);
		Destination west = r.recorded.get(1);
		assertNotSame(east, west);
		assertEquals(Set.of(EAST.key()), east.getLandings().keySet());
		assertEquals(Set.of(WEST.key()), west.getLandings().keySet());
		for (int i = 0; i < r.landed.size(); i++)
		{
			assertSame(r.landed.get(i).getLanding().equals(EAST) ? east : west, r.recorded.get(i));
		}
		// From the second crossing each way on, the side the player clicks from picks the direction.
		assertEquals(Map.of(145, east, 146, west, 148, east, 149, west, 152, west, 153, east),
			Map.of(145, r.predictedAfterClick.get(145), 146, r.predictedAfterClick.get(146),
				148, r.predictedAfterClick.get(148), 149, r.predictedAfterClick.get(149),
				152, r.predictedAfterClick.get(152), 153, r.predictedAfterClick.get(153)));
	}

	/** A new place has the fewest landings, so a full store would drop it before it could get its first target. */
	@Test
	public void aPlaceJustLandedOnStaysInAFullStoreAndCanGetATarget() throws Exception
	{
		Gson gson = new Gson();
		RouteBook book = new RouteBook();
		ClickKey known = new ClickKey(ClickKey.Kind.ITEM, 1, "Teleport", null);
		for (int i = 0; i < 3; i++)
		{
			book.record(List.of(known), null, null, new Tile(2000, 3000, 0), 3);
		}
		Replay r = Replay.of(book, "transition-ectophial.json");
		Destination landedAt = r.learner.getLandedAt();

		book.toJson(gson, 10);
		assertSame(landedAt, r.learner.getLandedAt());
		assertEquals(List.of(landedAt), book.getDestinations());

		book.addManual(landedAt, "Ectofuntus", List.of(new ObjectSnapshot(16648, r.learner.getLastLanded().getLanding())));
		RouteBook loaded = RouteBook.fromJson(gson, book.toJson(gson, 10));
		assertEquals(1, loaded.targetsOf(loaded.destination(landedAt.getId())).size());
	}

	@Test
	public void aPlaceThePlayerRemovedAfterLandingThereGetsNoTargets() throws Exception
	{
		Replay r = Replay.of("transition-ectophial.json");
		r.book.forget(r.learner.getLandedAt());
		assertNull(r.learner.getLandedAt());
	}

	@Test
	public void rocksClimbedEachWayAreADestinationPerDirection() throws Exception
	{
		Replay r = Replay.of("transition-troll-rocks.json");
		Destination east = destinationAt(r, new Tile(2844, 3693, 0));
		Destination west = destinationAt(r, new Tile(2838, 3693, 0));
		assertNotSame(east, west);
		assertEquals(3, east.arrivals());
		assertEquals(2, west.arrivals());
	}

	@Test
	public void aLadderClimbedUpAndDownIsADestinationPerDirection() throws Exception
	{
		Replay r = Replay.of("transition-rope-ladder.json");
		Tile top = new Tile(1232, 3755, 1);
		Tile foot = new Tile(1233, 3755, 0);
		Destination up = destinationAt(r, top);
		Destination down = destinationAt(r, foot);
		assertNotSame(up, down);
		assertEquals(2, r.book.getDestinations().size());
		for (int i = 0; i < r.landed.size(); i++)
		{
			assertSame(r.landed.get(i).getLanding().equals(top) ? up : down, r.recorded.get(i));
		}
		assertEquals(r.landed.size(), up.arrivals() + down.arrivals());
		assertTrue(up.arrivals() >= 4 && down.arrivals() >= 4);
	}

	@Test
	public void everyWayToOneFairyRingCodeIsOneDestination() throws Exception
	{
		Replay r = Replay.of("route-fairy-ring-codes.json");
		Destination biq = destinationAt(r, KALPHITE);
		Destination cis = destinationAt(r, LIBRARY);
		assertEquals(Set.of("OBJECT:29229:Fairy ring BIQ@1964,7043,2"), biq.getTriggers().keySet());
		// The travel log, Ring-configure straight to the last destination, and the last destination.
		assertEquals(Set.of("OBJECT:29229:Fairy ring CIS@1964,7043,2", "OBJECT:29229:Ring-configure@1964,7043,2"),
			cis.getTriggers().keySet());
		assertEquals(3, cis.arrivals());
		Set<Destination> atLibrary = new HashSet<>();
		for (int i = 0; i < r.landed.size(); i++)
		{
			if (r.landed.get(i).getLanding().equals(LIBRARY))
			{
				atLibrary.add(r.recorded.get(i));
			}
		}
		assertEquals(Set.of(cis), atLibrary);
		assertSame(cis, r.predictedAfterClick.get(245));
		assertSame(cis, r.predictedAfterClick.get(277));
		assertSame(cis, r.predictedAfterClick.get(300));
	}

	@Test
	public void choosingACodePredictsEachCodeClickedAndNothingBefore() throws Exception
	{
		RouteBook book = Replay.of("route-fairy-ring-codes.json").book;
		Destination biq = destinationAt(book, KALPHITE);
		Destination cis = destinationAt(book, LIBRARY);
		Replay r = Replay.of(book, "route-fairy-ring-choosing.json");

		// Ring-configure: the last destination it went straight to, until the dialog opens.
		assertSame(cis, r.predictedAfterClick.get(478));
		for (int tick = 479; tick <= 516; tick++)
		{
			assertNull("tick " + tick, r.predictedAfterTick.get(tick));
		}
		assertEquals(List.of(biq, cis, biq, cis, cis), List.of(r.predictedAfterClick.get(517),
			r.predictedAfterClick.get(521), r.predictedAfterClick.get(524), r.predictedAfterClick.get(527),
			r.predictedAfterClick.get(530)));
		assertEquals(List.of(biq, cis, biq, biq), List.of(r.predictedAfterClick.get(582),
			r.predictedAfterClick.get(586), r.predictedAfterClick.get(588), r.predictedAfterClick.get(590)));
		assertSame(cis, recordedAt(r, 534));
		assertSame(biq, recordedAt(r, 594));
	}

	@Test
	public void teleportToHouseWithOrWithoutItsWarningIsOneRoute() throws Exception
	{
		Replay r = Replay.of("route-house-warning.json");
		Tile house = new Tile(1922, 7051, 2);
		Destination d = destinationAt(r, house);
		for (int i = 0; i < r.landed.size(); i++)
		{
			if (r.landed.get(i).getLanding().equals(house))
			{
				assertSame(d, r.recorded.get(i));
			}
		}
		assertEquals(Set.of("TAB:14286882:Cast Teleport to House",
			"TAB:14286882:Cast Teleport to House > PICK:219:Cast teleport anyway"), d.getTriggers().keySet());
		// Warned at 43 and 46, plain at 55 and 66: each predicts the house once both have been seen.
		for (int tick : new int[]{43, 46, 55, 66})
		{
			assertSame("tick " + tick, d, r.predictedAfterClick.get(tick));
		}
	}

	@Test
	public void aNexusMenuPredictsNothingUntilItsPickByKeyOrMouse() throws Exception
	{
		Replay r = Replay.of("route-nexus-picks.json");
		Destination catherby = destinationAt(r, new Tile(2802, 3449, 0));
		assertEquals(Set.of("OBJECT:33410:Teleport Menu@1948,7108,2 > PICK:17:Catherby"),
			catherby.getTriggers().keySet());
		assertSame(catherby, recordedAt(r, 81));
		assertSame(catherby, recordedAt(r, 100));
		assertNull(r.predictedAfterClick.get(91));
		assertSame(catherby, r.predictedAfterClick.get(100));
	}

	@Test
	public void theStileCrossedEachWayIsADestinationPerDirection() throws Exception
	{
		Replay r = Replay.of("transition-stile.json");
		Destination west = r.recorded.get(0);
		Destination east = r.recorded.get(1);
		assertNotSame(west, east);
		assertSame(west, r.recorded.get(2));
		assertSame(west, r.predictedAfterClick.get(274));
	}

	private static Destination destinationAt(Replay r, Tile landing)
	{
		return destinationAt(r.book, landing);
	}

	private static Destination destinationAt(RouteBook book, Tile landing)
	{
		return book.getDestinations().stream().filter(d -> d.getLandings().containsKey(landing.key())).findFirst()
			.orElseThrow();
	}

	private static Destination recordedAt(Replay r, int tick)
	{
		for (int i = 0; i < r.landed.size(); i++)
		{
			if (r.landed.get(i).getTick() == tick)
			{
				return r.recorded.get(i);
			}
		}
		throw new AssertionError("nothing landed at " + tick);
	}
}
