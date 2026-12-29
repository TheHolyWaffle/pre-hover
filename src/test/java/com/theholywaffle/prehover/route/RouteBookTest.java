package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.Test;

public class RouteBookTest
{
	private static final ClickKey CAPE = new ClickKey(ClickKey.Kind.WIDGET, 25362448, "Teleport Farming cape(t)", null);
	private static final ClickKey RUB = new ClickKey(ClickKey.Kind.ITEM, 2552, "Rub", null);
	private static final ClickKey HOUSE = new ClickKey(ClickKey.Kind.TAB, 14286882, "Cast Teleport to House", null);
	private static final ClickKey FEROX = new ClickKey(ClickKey.Kind.DIALOG, 14352385, "Continue#3", null);
	private static final ClickKey CASTLE_WARS = new ClickKey(ClickKey.Kind.DIALOG, 14352385, "Continue#2", null);

	@Test
	public void randomLandingsShareOneDestination()
	{
		RouteBook book = new RouteBook();
		Destination a = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		Destination b = book.record(List.of(CAPE), null, null, new Tile(1249, 3724, 0), 3);
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		assertSame(a, b);
		assertEquals(1, book.getDestinations().size());
		assertEquals(Integer.valueOf(2), a.getLandings().get("1248,3726,0"));
		assertEquals(3, a.arrivals());
	}

	@Test
	public void otherPlaneOrFarAwayIsAnotherDestination()
	{
		RouteBook book = new RouteBook();
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 1), 3);
		book.record(List.of(CAPE), null, null, new Tile(1260, 3726, 0), 3);
		assertEquals(3, book.getDestinations().size());
	}

	@Test
	public void aResetDestinationTakesTheNextLandingAndKeepsItsTargets()
	{
		RouteBook book = new RouteBook();
		Destination cape = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		Target shelves = book.addManual(cape, "Shelves", List.of(new ObjectSnapshot(34506, new Tile(1246, 3733, 0))));
		book.resetLandings(cape);
		assertEquals(0, cape.getTriggers().get(RouteBook.chainKey(List.of(CAPE))).getCount());
		// The same chain landing somewhere else doesn't take it there.
		assertNotEquals(cape, book.record(List.of(CAPE), null, null, new Tile(1300, 3724, 0), 3));
		assertSame(cape, book.record(List.of(CAPE), null, null, new Tile(1249, 3724, 0), 3));
		assertEquals(List.of(shelves), book.targetsAt(cape));
	}

	@Test
	public void eachWayInIsItsOwnDestination()
	{
		ClickKey portal = new ClickKey(ClickKey.Kind.OBJECT, 28822, "Home", new Tile(1740, 3515, 0));
		RouteBook book = new RouteBook();
		Tile house = new Tile(1922, 7051, 2);
		Destination bySpell = book.record(List.of(HOUSE), null, null, house, 4);
		Destination byPortal = book.record(List.of(portal), null, null, house, 2);
		assertNotEquals(bySpell, byPortal);
		assertSame(bySpell, book.record(List.of(HOUSE), null, null, new Tile(1923, 7051, 2), 4));
		assertEquals(List.of(bySpell, byPortal), book.destinationsNear(house));
		assertSame(byPortal, book.predict(List.of(portal), null, 1).getDestination());
	}

	@Test
	public void olderStoresGetADestinationPerWayInWithCopiesOfTheTargets()
	{
		RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":21,\"name\":\"House\","
			+ "\"landings\":{\"1922,7051,2\":3},\"triggers\":{"
			+ "\"TAB:14286882:Cast Teleport to House\":{\"count\":2,\"landings\":{\"1922,7051,2\":2}},"
			+ "\"OBJECT:28822:Home@1740,3515,0\":{\"count\":1,\"landings\":{\"1922,7051,2\":1}}}}],"
			+ "\"targets\":[{\"id\":22,\"destinationId\":21,\"name\":\"Altar\",\"enabled\":true,"
			+ "\"objects\":[{\"objectId\":29150,\"location\":{\"x\":1924,\"y\":7052,\"plane\":2}}]}]}");
		assertEquals(2, book.getDestinations().size());
		Destination spell = book.destination(21);
		Destination portal = book.getDestinations().get(1);
		assertEquals(Set.of("TAB:14286882:Cast Teleport to House"), spell.getTriggers().keySet());
		assertEquals(Map.of("1922,7051,2", 2), spell.getLandings());
		assertEquals(Set.of("OBJECT:28822:Home@1740,3515,0"), portal.getTriggers().keySet());
		assertEquals(Map.of("1922,7051,2", 1), portal.getLandings());
		assertEquals("Home", portal.getName());
		Target copy = book.targetsAt(portal).get(0);
		assertEquals("Altar", copy.getName());
		assertNotEquals(22, copy.getId());
		assertEquals(22, book.targetsAt(spell).get(0).getId());
	}

	@Test
	public void destinationsWithoutLandingsAreNotPredicted()
	{
		RouteBook book = new RouteBook();
		Destination old = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		book.resetLandings(old);
		// As stores reset before the fix have it: a second destination took the landings since.
		Destination fresh = new Destination();
		fresh.setId(99);
		fresh.getLandings().put("1249,3724,0", 1);
		fresh.getTriggers().put(RouteBook.chainKey(List.of(CAPE)), new Destination.TriggerStats());
		fresh.getTriggers().values().iterator().next().setCount(1);
		book.getDestinations().add(fresh);
		assertSame(fresh, book.predict(List.of(CAPE), null, 1).getDestination());
	}

	@Test
	public void dialogChainsPredictOnceThePickIsMade()
	{
		RouteBook book = new RouteBook();
		Destination ferox = book.record(List.of(RUB, FEROX), null, null, new Tile(3150, 3635, 0), 4);
		Destination castleWars = book.record(List.of(RUB, CASTLE_WARS), null, null, new Tile(2440, 3090, 0), 4);
		// Rub alone leads to both, so it predicts nothing yet.
		assertNull(book.predict(List.of(RUB), null, 1));
		assertSame(ferox, book.predict(List.of(RUB, FEROX), null, 1).getDestination());
		assertSame(castleWars, book.predict(List.of(RUB, CASTLE_WARS), null, 1).getDestination());
	}

	@Test
	public void aMenuPredictsNothingUntilItsPickEvenWithOnePickRecorded()
	{
		ClickKey nexus = new ClickKey(ClickKey.Kind.OBJECT, 33410, "Teleport Menu", new Tile(1948, 7108, 2));
		ClickKey weiss = new ClickKey(ClickKey.Kind.PICK, 17, "Weiss", null);
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(nexus, weiss), null, null, new Tile(2846, 3940, 0), 4);
		assertNull(book.predict(List.of(nexus), null, 1));
		assertSame(d, book.predict(List.of(nexus, weiss), null, 1).getDestination());
	}

	@Test
	public void anArrivalWhosePickWentUnseenIsFiledWithThePickedOne()
	{
		ClickKey nexus = new ClickKey(ClickKey.Kind.OBJECT, 33410, "Teleport Menu", new Tile(1948, 7108, 2));
		ClickKey weiss = new ClickKey(ClickKey.Kind.PICK, 17, "Weiss", null);
		ClickKey catherby = new ClickKey(ClickKey.Kind.PICK, 17, "Catherby", null);
		RouteBook book = new RouteBook();
		Destination w = book.record(List.of(nexus, weiss), null, null, new Tile(2846, 3940, 0), 4);
		Destination c = book.record(List.of(nexus, catherby), null, null, new Tile(2800, 3450, 0), 4);
		assertSame(w, book.destinationFor(List.of(nexus), new Tile(2845, 3941, 0)));
		assertSame(w, book.record(List.of(nexus), null, null, new Tile(2845, 3941, 0), 4));
		assertSame(c, book.record(List.of(nexus), null, null, new Tile(2801, 3450, 0), 4));
		assertEquals(Set.of(RouteBook.chainKey(List.of(nexus, weiss))), w.getTriggers().keySet());
		assertEquals(2, w.arrivals());
		assertEquals(2, book.getDestinations().size());

		// Even beside one recorded before picks were seen.
		Destination old = new Destination();
		old.setId(99);
		old.getLandings().put("2846,3940,0", 5);
		old.getTriggers().put(RouteBook.chainKey(List.of(nexus)), new Destination.TriggerStats());
		book.getDestinations().add(0, old);
		assertSame(w, book.destinationFor(List.of(nexus), new Tile(2845, 3941, 0)));
	}

	@Test
	public void anOptionalPickKeepsTheWayInWithoutItWhenNoMenuWasShown()
	{
		ClickKey anyway = new ClickKey(ClickKey.Kind.PICK, 219, "Cast teleport anyway", null);
		Tile house = new Tile(1922, 7051, 2);
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(HOUSE, anyway), null, null, house, 4);
		assertNull(book.predict(List.of(HOUSE), null, 1));

		assertSame(d, book.record(List.of(HOUSE), null, null, house, 4, null, false));
		assertEquals(Set.of(RouteBook.chainKey(List.of(HOUSE, anyway)), RouteBook.chainKey(List.of(HOUSE))),
			d.getTriggers().keySet());
		assertSame(d, book.predict(List.of(HOUSE), null, 1).getDestination());
		assertSame(d, book.predict(List.of(HOUSE, anyway), null, 1).getDestination());
		assertSame(d, book.record(List.of(HOUSE, anyway), null, null, house, 4, null, true));
		assertEquals(2, d.getTriggers().size());
	}

	@Test
	public void anObstacleCrossedBothWaysIsTwoDestinationsPickedByTheSideThePlayerIsOn()
	{
		ClickKey boulder = new ClickKey(ClickKey.Kind.OBJECT, 33312, "Cross", new Tile(2851, 3936, 0));
		Tile west = new Tile(2850, 3936, 0);
		Tile east = new Tile(2852, 3936, 0);
		RouteBook book = new RouteBook();
		Destination toEast = book.record(List.of(boulder), null, west, east, 0);
		Destination toWest = book.record(List.of(boulder), null, east, west, 0);
		assertNotSame(toEast, toWest);
		assertSame(toEast, book.record(List.of(boulder), null, west, east, 0));
		assertSame(toWest, book.record(List.of(boulder), null, east, west, 0));
		assertEquals(Map.of("2852,3936,0", 2), toEast.getLandings());

		assertSame(toEast, book.predict(List.of(boulder), null, 1, new Tile(2846, 3939, 0)).getDestination());
		assertSame(toWest, book.predict(List.of(boulder), null, 1, new Tile(2856, 3937, 0)).getDestination());
		assertNull(book.predict(List.of(boulder), null, 1));
	}

	@Test
	public void aJumpThatLandsInLineWithItsStartPredictsTheLandingOfTheNearestStart()
	{
		ClickKey gap = new ClickKey(ClickKey.Kind.OBJECT, 14929, "Jump", new Tile(2710, 3476, 2));
		RouteBook book = new RouteBook();
		for (int i = 0; i < 3; i++)
		{
			book.record(List.of(gap), null, new Tile(2710, 3477, 2), new Tile(2710, 3472, 3), 2);
		}
		for (int i = 0; i < 2; i++)
		{
			book.record(List.of(gap), null, new Tile(2712, 3477, 2), new Tile(2712, 3472, 3), 2);
		}
		book.record(List.of(gap), null, new Tile(2714, 3477, 2), new Tile(2714, 3472, 3), 2);
		// Landed another way from there: starts that don't all land alike tell only once known apart.
		book.record(List.of(gap), null, new Tile(2716, 3477, 2), new Tile(2716, 3471, 3), 2);

		assertEquals(Set.of("2712,3472,3"), book.predict(List.of(gap), null, 1, new Tile(2712, 3480, 2))
			.getLandings().keySet());
		assertEquals(Set.of("2710,3472,3"), book.predict(List.of(gap), null, 1, new Tile(2709, 3481, 2))
			.getLandings().keySet());
		// From there once: not yet known apart.
		assertEquals(4, book.predict(List.of(gap), null, 1, new Tile(2714, 3480, 2)).getLandings().size());
		assertEquals(4, book.predict(List.of(gap), null, 1).getLandings().size());
	}

	@Test
	public void startsThatAllLandTheSameWayPredictTheLandingOfTheStartInLineWithThePlayer()
	{
		ClickKey gap = new ClickKey(ClickKey.Kind.OBJECT, 14929, "Jump", new Tile(2710, 3476, 2));
		RouteBook book = new RouteBook();
		book.record(List.of(gap), null, new Tile(2713, 3477, 2), new Tile(2713, 3472, 3), 2);
		book.record(List.of(gap), null, new Tile(2710, 3477, 2), new Tile(2710, 3472, 3), 2);
		book.record(List.of(gap), null, new Tile(2711, 3477, 2), new Tile(2711, 3472, 3), 2);

		// Never started from 2712: its row's tile in line with the player, moved the way every start landed.
		assertEquals(Set.of("2712,3472,3"), book.predict(List.of(gap), null, 1, new Tile(2712, 3479, 2))
			.getLandings().keySet());
		// Off the row's end: its nearest tile.
		assertEquals(Set.of("2713,3472,3"), book.predict(List.of(gap), null, 1, new Tile(2716, 3480, 2))
			.getLandings().keySet());
	}

	@Test
	public void aRandomLandingIsNotNarrowedByWhereItStarts()
	{
		RouteBook book = new RouteBook();
		ClickKey ring = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-last-destination (BIQ)", FAIRY_TREE);
		Tile a = new Tile(1963, 7043, 2);
		Tile b = new Tile(1965, 7043, 2);
		book.record(List.of(ring), null, a, new Tile(3251, 3095, 0), 4);
		book.record(List.of(ring), null, a, new Tile(3252, 3095, 0), 4);
		book.record(List.of(ring), null, b, new Tile(3251, 3095, 0), 4);
		book.record(List.of(ring), null, b, new Tile(3252, 3096, 0), 4);
		assertEquals(3, book.predict(List.of(ring), null, 1, a).getLandings().size());
	}

	@Test
	public void aLadderClimbedAgainIsTheSameDestination()
	{
		ClickKey up = new ClickKey(ClickKey.Kind.OBJECT, 34477, "Climb-up", new Tile(1233, 3755, 0));
		Tile foot = new Tile(1233, 3755, 0);
		Tile top = new Tile(1232, 3755, 1);
		RouteBook book = new RouteBook();
		Destination first = book.record(List.of(up), null, foot, top, 1);
		assertSame(first, book.record(List.of(up), null, foot, top, 1));
		assertEquals(1, book.getDestinations().size());
	}

	private static final Tile FAIRY_TREE = new Tile(1964, 7043, 2);
	private static final ClickKey CONFIGURE = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-configure", FAIRY_TREE);
	private static final ClickKey USE_BIQ = new ClickKey(ClickKey.Kind.WIDGET, 24969358, "Use code B I Q", null);
	private static final ClickKey CONFIRM = new ClickKey(ClickKey.Kind.WIDGET, 26083354, "Confirm", null);
	private static final ClickKey LAST_BIQ = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-last-destination (BIQ)",
		FAIRY_TREE);
	private static final Tile KALPHITE = new Tile(3251, 3095, 0);

	@Test
	public void aFairyRingCodeIsOneRouteFromTheTravelLogOrAsLastDestination()
	{
		RouteBook book = new RouteBook();
		Destination biq = book.record(List.of(CONFIGURE, USE_BIQ, CONFIRM), null, FAIRY_TREE, KALPHITE, 4);
		assertSame(biq, book.predict(List.of(LAST_BIQ), null, 1).getDestination());
		assertSame(biq, book.record(List.of(LAST_BIQ), null, FAIRY_TREE, KALPHITE, 4));
		assertEquals(1, biq.getTriggers().size());
		// Picking the code is enough; before it any code may follow.
		assertSame(biq, book.predict(List.of(CONFIGURE, USE_BIQ), null, 1).getDestination());
		assertNull(book.predict(List.of(CONFIGURE), null, 1));

		// The last destination follows what was dialled since.
		ClickKey lastCir = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-last-destination (CIR)", FAIRY_TREE);
		assertNull(book.predict(List.of(lastCir), null, 1));
	}

	@Test
	public void aRingClickWithoutACodeJoinsTheCodeItLandsOn()
	{
		ClickKey configure = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-configure", FAIRY_TREE);
		RouteBook book = new RouteBook();
		Destination biq = book.record(List.of(LAST_BIQ), null, FAIRY_TREE, KALPHITE, 4);
		// Straight to the last destination, no dialog: where it lands names the code.
		assertSame(biq, book.record(List.of(configure), null, FAIRY_TREE, KALPHITE, 4));
		assertEquals(Set.of("OBJECT:29229:Fairy ring BIQ@1964,7043,2", "OBJECT:29229:Ring-configure@1964,7043,2"),
			biq.getTriggers().keySet());
		assertSame(biq, book.predict(List.of(configure), null, 1).getDestination());
		// Elsewhere it's another code's.
		Tile elsewhere = new Tile(1639, 3868, 0);
		assertNotSame(biq, book.record(List.of(configure), null, FAIRY_TREE, elsewhere, 4));

		// Learned the other way round: the code joins the destination learned without it.
		RouteBook other = new RouteBook();
		Destination first = other.record(List.of(configure), null, FAIRY_TREE, KALPHITE, 4);
		assertSame(first, other.record(List.of(LAST_BIQ), null, FAIRY_TREE, KALPHITE, 4, null, true));
		assertEquals(2, first.getTriggers().size());

		Gson gson = new Gson();
		RouteBook loaded = RouteBook.fromJson(gson, gson.toJson(book));
		assertEquals(2, loaded.getDestinations().size());
	}

	@Test
	public void aStoredRingRouteWithoutACodeJoinsTheCodeWithItsTargets()
	{
		RouteBook book = new RouteBook();
		Destination configured = new Destination();
		configured.setId(1);
		configured.getLandings().put(KALPHITE.key(), 1);
		configured.getTriggers().put("OBJECT:29229:Ring-configure@1964,7043,2", new Destination.TriggerStats());
		Destination last = new Destination();
		last.setId(2);
		last.getLandings().put(KALPHITE.key(), 2);
		last.getTriggers().put("OBJECT:29229:Ring-last-destination (BIQ)@1964,7043,2", new Destination.TriggerStats());
		book.getDestinations().add(configured);
		book.getDestinations().add(last);
		Target crystal = book.addManual(configured, "Arcane crystal", List.of(new ObjectSnapshot(27886, KALPHITE)));

		Gson gson = new Gson();
		RouteBook loaded = RouteBook.fromJson(gson, gson.toJson(book));
		assertEquals(1, loaded.getDestinations().size());
		Destination d = loaded.getDestinations().get(0);
		assertEquals(2, d.getId());
		assertEquals(2, d.getTriggers().size());
		assertEquals(crystal.getId(), loaded.targetsAt(d).get(0).getId());
	}

	@Test
	public void storedFairyRingRoutesToOneCodeAreJoinedWithTheirTargets()
	{
		Gson gson = new Gson();
		RouteBook book = new RouteBook();
		Destination configured = new Destination();
		configured.setId(1);
		configured.getLandings().put(KALPHITE.key(), 2);
		Destination.TriggerStats viaLog = new Destination.TriggerStats();
		viaLog.setCount(2);
		configured.getTriggers().put("OBJECT:29229:Ring-configure@1964,7043,2 > WIDGET:24969358:Use code B I Q"
			+ " > WIDGET:26083354:Confirm", viaLog);
		Destination last = new Destination();
		last.setId(2);
		last.getLandings().put(KALPHITE.key(), 1);
		Destination.TriggerStats viaLast = new Destination.TriggerStats();
		viaLast.setCount(1);
		last.getTriggers().put("OBJECT:29229:Ring-last-destination (BIQ)@1964,7043,2", viaLast);
		book.getDestinations().add(last);
		book.getDestinations().add(configured);
		Target cactus = book.addManual(configured, "Kharidian cactus", List.of(new ObjectSnapshot(1, KALPHITE)));

		RouteBook loaded = RouteBook.fromJson(gson, gson.toJson(book));
		assertEquals(1, loaded.getDestinations().size());
		Destination d = loaded.getDestinations().get(0);
		assertEquals(Set.of("OBJECT:29229:Fairy ring BIQ@1964,7043,2"), d.getTriggers().keySet());
		assertEquals(3, d.arrivals());
		assertEquals(List.of(cactus.getId()),
			loaded.targetsAt(d).stream().map(Target::getId).collect(java.util.stream.Collectors.toList()));
	}

	@Test
	public void theStoredBookLeavesOutPicturesAndUnusedSurveysAndFitsTheSyncLimit()
	{
		Gson gson = new Gson();
		RouteBook book = new RouteBook();
		Destination kept = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		kept.getGround().put("1248,3726,0", -200);
		kept.setIcon("picture");
		Target shelves = book.addManual(kept, "Shelves", List.of(new ObjectSnapshot(34506, new Tile(1246, 3733, 0))));
		shelves.setIcon("picture");
		for (int i = 0; i < 50; i++)
		{
			Destination unused = book.record(List.of(new ClickKey(ClickKey.Kind.ITEM, 1000 + i, "Teleport", null)),
				null, null, new Tile(2000 + 20 * i, 3000, 0), 3);
			for (int t = 0; t < 30; t++)
			{
				unused.getGround().put((2000 + 20 * i + t) + ",3000,0", -100);
			}
			if (i < 10)
			{
				book.record(List.of(new ClickKey(ClickKey.Kind.ITEM, 1000 + i, "Teleport", null)), null, null,
					new Tile(2000 + 20 * i, 3000, 0), 3);
			}
		}
		String json = book.toJson(gson, 6000);
		assertTrue(json.length() <= 6000);
		assertTrue(!json.contains("picture") && !json.contains("-100"));
		RouteBook loaded = RouteBook.fromJson(gson, json);
		assertEquals(Map.of("1248,3726,0", -200), loaded.destination(kept.getId()).getGround());
		assertEquals(1, loaded.getTargets().size());
		// The least landed on went first.
		assertTrue(loaded.getDestinations().size() < 51);
		for (int i = 0; i < 10; i++)
		{
			assertNotNull(loaded.destinationFor(List.of(new ClickKey(ClickKey.Kind.ITEM, 1000 + i, "Teleport", null)),
				new Tile(2000 + 20 * i, 3000, 0)));
		}
	}

	@Test
	public void fightsAreNotKeptAsRoutes()
	{
		Gson gson = new Gson();
		RouteBook book = RouteBook.fromJson(gson, "{\"destinations\":[{\"id\":1,\"landings\":{\"3200,3200,0\":2},"
			+ "\"triggers\":{\"NPC:7278:Attack\":{\"count\":2}}},{\"id\":2,\"landings\":{\"3300,3200,0\":1},"
			+ "\"triggers\":{\"NPC:7411:Cast Blood Burst\":{\"count\":1}}},{\"id\":3,\"landings\":{\"3400,3200,0\":1},"
			+ "\"triggers\":{\"NPC:2687:Pay\":{\"count\":1}}}],\"targets\":[]}");
		assertEquals(List.of(3), book.getDestinations().stream().map(Destination::getId)
			.collect(java.util.stream.Collectors.toList()));
	}

	@Test
	public void anOptionalPickStaysOneDestinationWhenLoaded()
	{
		ClickKey anyway = new ClickKey(ClickKey.Kind.PICK, 219, "Cast teleport anyway", null);
		Tile house = new Tile(1922, 7051, 2);
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(HOUSE, anyway), null, null, house, 4);
		book.record(List.of(HOUSE), null, null, house, 4, null, false);
		Gson gson = new Gson();
		RouteBook loaded = RouteBook.fromJson(gson, gson.toJson(book));
		assertEquals(1, loaded.getDestinations().size());
		assertEquals(d.getTriggers().keySet(), loaded.getDestinations().get(0).getTriggers().keySet());
	}

	@Test
	public void aPickSeenLaterGoesToTheDestinationRecordedWithoutIt()
	{
		ClickKey nexus = new ClickKey(ClickKey.Kind.OBJECT, 33410, "Teleport Menu", new Tile(1948, 7108, 2));
		ClickKey weiss = new ClickKey(ClickKey.Kind.PICK, 17, "Weiss", null);
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(nexus), null, null, new Tile(2846, 3940, 0), 4);
		assertSame(d, book.record(List.of(nexus, weiss), null, null, new Tile(2845, 3941, 0), 4));
		assertEquals(Set.of(RouteBook.chainKey(List.of(nexus, weiss))), d.getTriggers().keySet());
		assertEquals(2, d.getTriggers().values().iterator().next().getCount());
	}

	@Test
	public void oneDestinationMustDominate()
	{
		RouteBook book = new RouteBook();
		Tile here = new Tile(1248, 3726, 0);
		Tile there = new Tile(3000, 3000, 0);
		for (int i = 0; i < 4; i++)
		{
			book.record(List.of(CAPE), null, null, here, 3);
		}
		book.record(List.of(CAPE), null, null, there, 3);
		RouteBook.Route r = book.predict(List.of(CAPE), null, 1);
		assertNotNull(r);
		assertEquals(here.key(), r.getDestination().getLandings().keySet().iterator().next());
		book.record(List.of(CAPE), null, null, there, 3);
		assertNull(book.predict(List.of(CAPE), null, 1));
	}

	@Test
	public void predictsOnlyAfterMinimumArrivalsAndAveragesTheTail()
	{
		RouteBook book = new RouteBook();
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		assertNull(book.predict(List.of(CAPE), null, 2));
		book.record(List.of(CAPE), null, null, new Tile(1248, 3725, 0), 4);
		assertEquals(3.5, book.predict(List.of(CAPE), null, 2).getTailTicks(), 1e-9);
	}

	@Test
	public void remembersWhereTheTransitionStarts()
	{
		RouteBook book = new RouteBook();
		ClickKey ladder = new ClickKey(ClickKey.Kind.OBJECT, 34478, "Climb-down", new Tile(1233, 3755, 1));
		book.record(List.of(ladder), null, null, new Tile(1233, 3755, 0), 2);
		assertNull(book.predict(List.of(ladder), null, 1).getDeparture());
		book.record(List.of(ladder), null, new Tile(1232, 3755, 1), new Tile(1233, 3755, 0), 2);
		assertEquals(new Tile(1232, 3755, 1), book.predict(List.of(ladder), null, 1).getDeparture());
	}

	private static final Tile GUILD = new Tile(1248, 3726, 0);
	private static final ClickKey BOOTH = new ClickKey(ClickKey.Kind.OBJECT, 10355, "Bank", new Tile(1253, 3741, 0));

	/** Arrives at the guild by cape and clicks the booth first; returns what that learned. */
	private static Target arriveAndClickBooth(RouteBook book, boolean suggest, long now)
	{
		Destination d = book.record(List.of(CAPE), null, null, GUILD, 3);
		return book.firstClick(d, BOOTH, BOOTH.getId(), "Bank booth", suggest, now);
	}

	@Test
	public void sameFirstClickAfterThreeArrivalsIsSuggestedNotShown()
	{
		RouteBook book = new RouteBook();
		assertNull(arriveAndClickBooth(book, true, 0));
		assertNull(arriveAndClickBooth(book, true, 0));
		Target t = arriveAndClickBooth(book, true, 0);
		assertNotNull(t);
		assertEquals(Target.Source.LEARNED, t.getSource());
		assertEquals(Target.State.SUGGESTED, t.getState());
		Destination d = book.destination(t.getDestinationId());
		assertTrue(book.targetsAt(d).isEmpty());
		assertEquals(List.of(t), book.suggestions());
		for (int i = 0; i < 3; i++)
		{
			assertNull(arriveAndClickBooth(book, true, 0));
		}
		assertEquals(1, book.getTargets().size());
		assertEquals(List.of(new ObjectSnapshot(10355, new Tile(1253, 3741, 0))), t.getObjects());
	}

	@Test
	public void showRightAwayLearnsATargetThatsOn()
	{
		RouteBook book = new RouteBook();
		arriveAndClickBooth(book, false, 0);
		arriveAndClickBooth(book, false, 0);
		Target t = arriveAndClickBooth(book, false, 0);
		assertEquals(Target.State.ON, t.getState());
		assertEquals(List.of(t), book.targetsAt(book.destination(t.getDestinationId())));
	}

	@Test
	public void clicksCountOncePerArrival()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(CAPE), null, null, GUILD, 3);
		for (int i = 0; i < 5; i++)
		{
			assertNull(book.firstClick(d, BOOTH, BOOTH.getId(), "Bank booth", true, 0));
		}
	}

	@Test
	public void onlyRecentArrivalsCount()
	{
		RouteBook book = new RouteBook();
		arriveAndClickBooth(book, true, 0);
		arriveAndClickBooth(book, true, 0);
		for (int i = 0; i < RouteBook.LEARN_WINDOW - 1; i++)
		{
			book.record(List.of(CAPE), null, null, GUILD, 3);
		}
		assertNull(arriveAndClickBooth(book, true, 0));
		assertNull(arriveAndClickBooth(book, true, 0));
		assertNotNull(arriveAndClickBooth(book, true, 0));
	}

	@Test
	public void aHiddenObjectIsNeverSuggestedAgainButADeletedOneCanBe()
	{
		RouteBook book = new RouteBook();
		Target t = null;
		while (t == null)
		{
			t = arriveAndClickBooth(book, true, 0);
		}
		t.setState(Target.State.HIDDEN);
		for (int i = 0; i < 10; i++)
		{
			assertNull(arriveAndClickBooth(book, true, 0));
		}
		book.remove(t);
		assertNull(arriveAndClickBooth(book, true, 0));
		assertNull(arriveAndClickBooth(book, true, 0));
		assertNotNull(arriveAndClickBooth(book, true, 0));
	}

	@Test
	public void aMutedDestinationSuggestsNothing()
	{
		RouteBook book = new RouteBook();
		book.record(List.of(CAPE), null, null, GUILD, 3).setMuted(true);
		for (int i = 0; i < 5; i++)
		{
			assertNull(arriveAndClickBooth(book, true, 0));
		}
	}

	@Test
	public void aHiddenDestinationDrawsAndSuggestsNothing()
	{
		RouteBook book = new RouteBook();
		Target suggested = null;
		while (suggested == null)
		{
			suggested = arriveAndClickBooth(book, true, 0);
		}
		Destination d = book.destination(suggested.getDestinationId());
		Target shelves = book.addManual(d, "Shelves", List.of(new ObjectSnapshot(1, GUILD)));
		d.setHidden(true);
		assertTrue(book.targetsAt(d).isEmpty());
		assertTrue(book.suggestions().isEmpty());
		assertTrue(!book.hasUnseenSuggestions());
		suggested.setState(Target.State.ON);
		book.remove(suggested);
		for (int i = 0; i < 5; i++)
		{
			assertNull(arriveAndClickBooth(book, true, 0));
		}
		d.setHidden(false);
		assertEquals(List.of(shelves), book.targetsAt(d));
	}

	@Test
	public void suggestionsLeftAloneExpire()
	{
		RouteBook book = new RouteBook();
		arriveAndClickBooth(book, true, 0);
		arriveAndClickBooth(book, true, 0);
		Target t = arriveAndClickBooth(book, true, 1000);
		for (int i = 0; i < RouteBook.SUGGESTION_ARRIVALS - 1; i++)
		{
			book.record(List.of(CAPE), null, null, GUILD, 3);
		}
		assertTrue(!book.expireSuggestions(1000) && book.getTargets().contains(t));
		assertTrue(book.expireSuggestions(1000 + RouteBook.SUGGESTION_MS));
		assertTrue(book.getTargets().isEmpty());

		t = null;
		while (t == null)
		{
			t = arriveAndClickBooth(book, true, 0);
		}
		for (int i = 0; i < RouteBook.SUGGESTION_ARRIVALS; i++)
		{
			book.record(List.of(CAPE), null, null, GUILD, 3);
		}
		Target kept = book.addManual(book.destination(t.getDestinationId()), "Pool",
			List.of(new ObjectSnapshot(1, GUILD)));
		assertTrue(book.expireSuggestions(0));
		assertEquals(List.of(kept), book.getTargets());
	}

	@Test
	public void setsOnlyEverHideTheirTargets()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(CAPE), null, null, GUILD, 3);
		Target always = book.addManual(d, "Shelves", List.of(new ObjectSnapshot(1, GUILD)));
		Target both = book.addManual(d, "Bank booth", List.of(new ObjectSnapshot(2, GUILD)));
		Target bossing = book.addManual(d, "Altar", List.of(new ObjectSnapshot(3, GUILD)));
		TargetSet a = book.addSet("Bossing");
		TargetSet b = book.addSet("Skilling");
		both.getSets().add(a.getId());
		both.getSets().add(b.getId());
		bossing.getSets().add(a.getId());
		assertEquals(List.of(always, both, bossing), book.targetsAt(d));

		a.setOn(false);
		assertEquals(List.of(always, both), book.targetsAt(d));
		b.setOn(false);
		assertEquals(List.of(always), book.targetsAt(d));

		book.removeSet(a);
		assertEquals(List.of(always, bossing), book.targetsAt(d));
		bossing.setState(Target.State.OFF);
		assertEquals(List.of(always), book.targetsAt(d));
	}

	@Test
	public void setsSurviveJsonAndLoseDeletedOnes()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(CAPE), null, null, GUILD, 3);
		Target t = book.addManual(d, "Shelves", List.of(new ObjectSnapshot(1, GUILD)));
		TargetSet s = book.addSet("Bossing");
		s.setOn(false);
		t.getSets().add(s.getId());
		t.getSets().add(999);
		Gson gson = new Gson();
		RouteBook copy = RouteBook.fromJson(gson, gson.toJson(book));
		assertEquals(Set.of(s.getId()), copy.getTargets().get(0).getSets());
		assertEquals(List.of(s), copy.getSets());
		assertTrue(copy.targetsAt(copy.destination(d.getId())).isEmpty());
		assertNotEquals(s.getId(), copy.addSet("Skilling").getId());
	}

	@Test
	public void storesFromBeforeSuggestionsStillLoad()
	{
		RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":3,\"landings\":{\"1248,3726,0\":2},"
			+ "\"firstClicks\":{\"OBJECT:10355:Bank@1253,3741,0|Bank booth\":2}}],\"targets\":["
			+ "{\"id\":4,\"destinationId\":3,\"enabled\":true,\"source\":\"LEARNED\",\"objects\":[{\"objectId\":1,"
			+ "\"location\":{\"x\":1,\"y\":2,\"plane\":0}}]}]}");
		Target t = book.getTargets().get(0);
		assertEquals(Target.State.ON, t.getState());
		assertTrue(t.getSets().isEmpty());
		assertTrue(book.getSets().isEmpty());
		assertEquals(List.of(t), book.targetsAt(book.destination(3)));
		assertTrue(book.destination(3).getFirstClickArrivals().isEmpty());
	}

	@Test
	public void originNamesThePlaceAnObjectWayInStartsAt()
	{
		RouteBook book = new RouteBook();
		ClickKey valley = new ClickKey(ClickKey.Kind.OBJECT, 30920, "Use", new Tile(3760, 3758, 0));
		ClickKey hill = new ClickKey(ClickKey.Kind.OBJECT, 30920, "Use", new Tile(3764, 3879, 1));
		ClickKey meadow = new ClickKey(ClickKey.Kind.PICK, 0, "Mushroom Meadow", null);
		ClickKey toValley = new ClickKey(ClickKey.Kind.PICK, 0, "Verdant Valley", null);
		book.record(List.of(hill, toValley), null, null, new Tile(3758, 3756, 0), 2)
			.setName("Magic Mushtree > Verdant Valley");
		Destination pendant = book.record(List.of(new ClickKey(ClickKey.Kind.OBJECT, 33417, "Fossil Island",
			new Tile(1950, 7051, 0))), null, null, new Tile(3764, 3880, 1), 1);
		pendant.setName("Digsite Pendant (Fossil Island)");
		Destination fromValley = book.record(List.of(valley, meadow), null, null, new Tile(3676, 3871, 0), 2);
		Destination fromHill = book.record(List.of(hill, meadow), null, null, new Tile(3676, 3872, 0), 2);
		assertNotSame(fromValley, fromHill);
		assertEquals("Verdant Valley", book.origin(fromValley));
		assertEquals("Digsite Pendant (Fossil Island)", book.origin(fromHill));
		// A place a pick named beats one with more arrivals.
		book.record(List.of(valley, new ClickKey(ClickKey.Kind.PICK, 0, "House on the Hill", null)), null, null,
			new Tile(3764, 3878, 1), 2).setName("Magic Mushtree > House on the Hill");
		assertEquals("House on the Hill", book.origin(fromHill));
		assertNull(book.origin(pendant));
	}

	@Test
	public void manualGroupsAndRemoval()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		Target row = book.addManual(d, "Bank booth", List.of(new ObjectSnapshot(10355, new Tile(1253, 3741, 0)),
			new ObjectSnapshot(10355, new Tile(1254, 3741, 0))));
		assertSame(row, book.targetWith(d, 10355, new Tile(1254, 3741, 0)));
		assertNull(book.targetWith(d, 10355, new Tile(1255, 3741, 0)));
		book.remove(row);
		assertTrue(book.targetsAt(d).isEmpty());
	}

	@Test
	public void survivesJson()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(RUB, FEROX), null, null, new Tile(3150, 3635, 0), 4);
		ClickKey booth = new ClickKey(ClickKey.Kind.OBJECT, 26711, "Bank", new Tile(3130, 3631, 0));
		for (int i = 0; i < RouteBook.LEARN_AFTER; i++)
		{
			d = book.record(List.of(RUB, FEROX), null, null, new Tile(3150, 3635, 0), 4);
			book.firstClick(d, booth, booth.getId(), "Bank chest", true, 0);
		}
		Gson gson = new Gson();
		RouteBook copy = gson.fromJson(gson.toJson(book), RouteBook.class);
		assertSame(copy.destination(d.getId()), copy.predict(List.of(RUB, FEROX), null, 1).getDestination());
		assertEquals(book.getTargets(), copy.getTargets());
		assertEquals(5, copy.record(List.of(RUB, FEROX), null, null, new Tile(3151, 3635, 0), 4).arrivals());
		// The next ID survives too; destinations and targets share it.
		assertEquals(3, copy.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3).getId());
	}

	@Test
	public void capsDestinationsKeepingTheNewOne()
	{
		RouteBook book = new RouteBook();
		for (int i = 0; i <= RouteBook.MAX_DESTINATIONS; i++)
		{
			Tile t = new Tile(i * 100, 0, 0);
			book.record(List.of(CAPE), null, null, t, 3);
			if (i > 0)
			{
				book.record(List.of(CAPE), null, null, t, 3);
			}
		}
		assertEquals(RouteBook.MAX_DESTINATIONS, book.getDestinations().size());
		assertTrue(book.destinationsNear(new Tile(0, 0, 0)).isEmpty());
	}

	@Test
	public void theCapDropsAPlaceWithTargetsOrAPlayersChoiceLast()
	{
		RouteBook book = new RouteBook();
		Destination kept = book.record(List.of(CAPE), null, null, new Tile(0, 0, 0), 3);
		book.addManual(kept, "Shelves", List.of(new ObjectSnapshot(34506, new Tile(1, 1, 0))));
		Destination muted = book.record(List.of(CAPE), null, null, new Tile(100, 0, 0), 3);
		muted.setMuted(true);
		for (int i = 2; i <= RouteBook.MAX_DESTINATIONS; i++)
		{
			Tile t = new Tile(i * 100, 0, 0);
			book.record(List.of(CAPE), null, null, t, 3);
			book.record(List.of(CAPE), null, null, t, 3);
		}
		assertEquals(RouteBook.MAX_DESTINATIONS, book.getDestinations().size());
		assertSame(kept, book.destination(kept.getId()));
		assertSame(muted, book.destination(muted.getId()));
		assertEquals(1, book.getTargets().size());
	}

	@Test
	public void loadingDropsChainsThatCanNoLongerHappen()
	{
		RouteBook book = new RouteBook();
		ClickKey search = new ClickKey(ClickKey.Kind.OBJECT, 34506, "Search", new Tile(1246, 3733, 0));
		book.record(List.of(search, CAPE), null, null, new Tile(1248, 3726, 0), 3);
		book.record(List.of(RUB, FEROX), null, null, new Tile(3150, 3635, 0), 4);
		Gson gson = new Gson();
		book = RouteBook.fromJson(gson, gson.toJson(book));
		assertNull(book.predict(List.of(search), null, 1));
		assertNotNull(book.predict(List.of(RUB, FEROX), null, 1));
	}

	private static RouteBook learned()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(RUB, FEROX), null, new Tile(3100, 3500, 0), new Tile(3150, 3635, 0), 4);
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3).setName("Farming Guild");
		ClickKey chest = new ClickKey(ClickKey.Kind.OBJECT, 26711, "Bank", new Tile(3130, 3631, 0));
		for (int i = 0; i < RouteBook.LEARN_AFTER; i++)
		{
			d = book.record(List.of(RUB, FEROX), null, new Tile(3100, 3500, 0), new Tile(3150, 3635, 0), 4);
			book.firstClick(d, chest, chest.getId(), "Bank chest", false, 0);
		}
		book.addManual(d, "Pool", List.of(new ObjectSnapshot(29241, new Tile(3129, 3636, 0))));
		d.getGround().put("3150,3635,0", -120);
		d.getBlocked().add("3151,3635,0");
		d.setName("Ferox");
		return book;
	}

	@Test
	public void exportImportRoundTrips()
	{
		Gson gson = new Gson();
		RouteBook book = learned();
		String exported = gson.toJson(book);
		RouteBook imported = RouteBook.fromJson(gson, exported);
		assertEquals(exported, gson.toJson(imported));
		assertEquals(book.getTargets(), imported.getTargets());
		assertEquals("Ferox", imported.getDestinations().get(0).getName());
	}

	@Test
	public void importRejectsGarbage()
	{
		Gson gson = new Gson();
		String[] garbage = {
			"", "hello", "[]", "42", "{}", "{\"foo\":1}", "{\"destinations\":[]", "{\"destinations\":3,\"targets\":[]}",
			"{\"destinations\":[null],\"targets\":[]}",
			"{\"destinations\":[{\"id\":1,\"landings\":{\"nope\":1}}],\"targets\":[]}",
			"{\"destinations\":[{\"id\":1,\"landings\":{\"1,2\":1}}],\"targets\":[]}",
			"{\"destinations\":[{\"id\":1,\"landings\":{\"1,2,0\":null}}],\"targets\":[]}",
			"{\"destinations\":[{\"id\":1,\"landings\":{}},{\"id\":1,\"landings\":{}}],\"targets\":[]}",
			"{\"destinations\":[],\"targets\":[{\"destinationId\":1,\"objects\":[{\"objectId\":3}]}]}",
		};
		for (String json : garbage)
		{
			try
			{
				RouteBook.fromJson(gson, json);
				fail("accepted " + json);
			}
			catch (IllegalArgumentException expected)
			{
				// Rejected, as it should be.
			}
		}
	}

	@Test
	public void importFillsInWhatAnOlderStoreLeftOut()
	{
		RouteBook book = RouteBook.fromJson(new Gson(),
			"{\"destinations\":[{\"id\":7,\"landings\":{\"1248,3726,0\":2}}],\"targets\":[]}");
		Destination d = book.destination(7);
		assertEquals("Destination 7", d.getName());
		assertTrue(d.getGround().isEmpty() && d.getBlocked().isEmpty() && d.getTriggers().isEmpty());
		// New destinations don't reuse an imported ID.
		assertEquals(8, book.record(List.of(CAPE), null, null, new Tile(3000, 3000, 0), 3).getId());
	}

	@Test
	public void itemOnObjectChainsFromOlderStoresAreDropped()
	{
		RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":["
			+ "{\"id\":31,\"landings\":{\"1248,3726,0\":2},\"triggers\":{"
			+ "\"TAB:25362448:Teleport Farming cape(t)\":{\"count\":2},"
			+ "\"WIDGET:54:Use Bottomless compost bucket -> Ranarr weed\":{\"count\":1}}},"
			+ "{\"id\":48,\"landings\":{\"3677,3870,0\":1},\"triggers\":{"
			+ "\"WIDGET:39:Use Potato seed -> Redwood birdhouse (empty)\":{\"count\":1}}}],\"targets\":[]}");
		assertEquals(Set.of("TAB:25362448:Teleport Farming cape(t)"), book.destination(31).getTriggers().keySet());
		assertNull(book.destination(48));
	}

	@Test
	public void targetIdsAreUniqueAndNeverReused()
	{
		RouteBook book = learned();
		int pool = book.getTargets().get(1).getId();
		assertNotEquals(book.getTargets().get(0).getId(), pool);
		assertSame(book.getTargets().get(1), book.target(pool));
		book.remove(book.target(pool));
		assertNull(book.target(pool));
		Target again = book.addManual(book.getDestinations().get(0), "Pool", List.of());
		assertNotEquals(pool, again.getId());
	}

	@Test
	public void importGivesTargetsWithoutAnIdOne()
	{
		RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":4,\"landings\":{}}],\"targets\":["
			+ "{\"destinationId\":4,\"objects\":[{\"objectId\":1,\"location\":{\"x\":1,\"y\":2,\"plane\":0}}]},"
			+ "{\"destinationId\":4,\"objects\":[{\"objectId\":2,\"location\":{\"x\":1,\"y\":2,\"plane\":0}}]}]}");
		int a = book.getTargets().get(0).getId();
		int b = book.getTargets().get(1).getId();
		assertTrue(a > 4 && b > 4 && a != b);
	}

	@Test
	public void landingsArePerTriggerAndPerWayInWhenThoseNeverOverlap()
	{
		ClickKey exit = new ClickKey(ClickKey.Kind.OBJECT, 4525, "Enter", new Tile(1924, 7051, 2));
		ClickKey outside = new ClickKey(ClickKey.Kind.TAB, 14286882, "Outside Teleport to House", null);
		String viaPortal = "OBJECT:28822:Home@1740,3515,0";
		String viaSpell = "TAB:14286882:Cast Teleport to House";
		RouteBook book = new RouteBook();
		Tile west = new Tile(1742, 3517, 0);
		Tile east = new Tile(1743, 3517, 0);
		for (int i = 0; i < 2; i++)
		{
			book.record(List.of(exit), viaPortal, null, west, 0);
			book.record(List.of(exit), viaSpell, null, east, 0);
			book.record(List.of(outside), null, null, east, 4);
		}
		assertEquals(Map.of(west.key(), 2), book.predict(List.of(exit), viaPortal, 1).getLandings());
		assertEquals(Map.of(east.key(), 2), book.predict(List.of(exit), viaSpell, 1).getLandings());
		assertEquals(Map.of(west.key(), 2, east.key(), 2), book.predict(List.of(exit), null, 1).getLandings());
		assertEquals(Map.of(east.key(), 2), book.predict(List.of(outside), null, 1).getLandings());

		// A random landing area: two ways in that hit the same tile land alike.
		book.record(List.of(CAPE), viaPortal, null, new Tile(1248, 3726, 0), 3);
		book.record(List.of(CAPE), viaPortal, null, new Tile(1249, 3725, 0), 3);
		book.record(List.of(CAPE), viaSpell, null, new Tile(1249, 3725, 0), 3);
		book.record(List.of(CAPE), viaSpell, null, new Tile(1247, 3724, 0), 3);
		assertEquals(3, book.predict(List.of(CAPE), viaPortal, 1).getLandings().size());
	}

	@Test
	public void storesFromBeforeFreeTicksStillLoadAndStoredOnesSurvive()
	{
		Gson gson = new Gson();
		RouteBook book = learned();
		String key = book.getDestinations().get(0).getTriggers().keySet().iterator().next();
		String old = book.toJson(gson);
		assertFalse(old.contains("freeTicks"));
		RouteBook loaded = RouteBook.fromJson(gson, old);
		Destination.TriggerStats stats = loaded.getDestinations().get(0).getTriggers().get(key);
		assertNull(stats.getFreeTicks());

		FreeTicks free = new FreeTicks();
		free.add(new Progress(10, new Tile(1, 2, 0), 9, false, 11, 14), 15, true, -1);
		stats.setFreeTicks(free);
		RouteBook again = RouteBook.fromJson(gson, loaded.toJson(gson));
		assertEquals(free, again.getDestinations().get(0).getTriggers().get(key).getFreeTicks());
	}

	@Test
	public void brokenFreeTicksAreFilledInOrDropped()
	{
		RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":1,\"landings\":{\"1,2,0\":1},"
			+ "\"triggers\":{\"TAB:1:Cast\":{\"count\":1,\"freeTicks\":{\"counts\":{\"LATER\":{\"1\":2},\"ARRIVAL\":{\"1\":2,"
			+ "\"2\":-4}}}}}}],\"targets\":[]}");
		FreeTicks free = book.destination(1).getTriggers().get("TAB:1:Cast").getFreeTicks();
		assertEquals(Map.of(FreeTicks.From.ARRIVAL, Map.of(1, 2)), free.getCounts());
		assertEquals(Set.of(), free.getStarts());

		book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":1,\"landings\":{\"1,2,0\":1},"
			+ "\"triggers\":{\"TAB:1:Cast\":{\"count\":1,\"freeTicks\":{\"starts\":[null,\"1,2\",\"a,b,c\",\"3,4,0\"]}}}}],"
			+ "\"targets\":[]}");
		assertEquals(Set.of("3,4,0"), book.destination(1).getTriggers().get("TAB:1:Cast").getFreeTicks().getStarts());
	}

	@Test
	public void aTooBigStoreWithOnlyTargetsGivesUpTimingsBeforeItsRoutes()
	{
		Gson gson = new Gson();
		RouteBook book = new RouteBook();
		for (int count = 1; count <= 2; count++)
		{
			ClickKey cape = new ClickKey(ClickKey.Kind.ITEM, 1000 + count, "Teleport", null);
			Tile landing = new Tile(2000 + 100 * count, 3000, 0);
			Destination d = null;
			for (int i = 0; i < count; i++)
			{
				d = book.record(List.of(cape), null, null, landing, 3);
			}
			book.addManual(d, "Shelves", List.of(new ObjectSnapshot(34506, landing)));
			FreeTicks free = new FreeTicks();
			free.add(new Progress(10, landing, 9, false, 11, 14), 14, false, -1);
			d.getTriggers().get(RouteBook.chainKey(List.of(cape))).setFreeTicks(free);
		}
		int size = book.toJson(gson).length();

		RouteBook kept = RouteBook.fromJson(gson, book.toJson(gson, size - 1));
		assertEquals(List.of(false, true), timed(kept));
		// All timings, but never a route with a target.
		kept = RouteBook.fromJson(gson, book.toJson(gson, 10));
		assertEquals(List.of(false, false), timed(kept));
		assertEquals(2, kept.getTargets().size());
	}

	@Test
	public void aTooBigStoreGivesUpTimingsBeforeAPlaceThePlayerHidOrMuted()
	{
		Gson gson = new Gson();
		RouteBook book = new RouteBook();
		List<Destination> places = new ArrayList<>();
		for (int i = 0; i < 4; i++)
		{
			ClickKey cape = new ClickKey(ClickKey.Kind.ITEM, 1000 + i, "Teleport", null);
			Tile landing = new Tile(2000 + 100 * i, 3000, 0);
			// The one with a target is landed on most.
			for (int n = 0; n <= i; n++)
			{
				book.record(List.of(cape), null, null, landing, 3);
			}
			places.add(book.destinationFor(List.of(cape), landing));
		}
		places.get(0).setHidden(true);
		places.get(1).setMuted(true);
		Destination used = places.get(3);
		book.addManual(used, "Shelves", List.of(new ObjectSnapshot(34506, new Tile(2300, 3000, 0))));
		int untimed = book.toJson(gson).length();
		FreeTicks free = new FreeTicks();
		free.add(new Progress(10, new Tile(2300, 3000, 0), 9, false, 11, 14), 14, false, -1);
		used.getTriggers().values().forEach(t -> t.setFreeTicks(free));

		// The place nobody chose anything for goes first, and the timing before the hidden and the muted one.
		RouteBook kept = RouteBook.fromJson(gson, book.toJson(gson, untimed - 1));
		assertEquals(List.of(true, true, false, true), kept(places, kept));
		kept = RouteBook.fromJson(gson, book.toJson(gson, book.toJson(gson).length() - 1));
		assertEquals(List.of(true, true, false, true), kept(places, kept));
		assertEquals(List.of(false, false, false), timed(kept));
		assertTrue(kept.destination(places.get(0).getId()).isHidden());
		assertTrue(kept.destination(places.get(1).getId()).isMuted());
		// Still under the limit in the end: one that's too big doesn't sync.
		kept = RouteBook.fromJson(gson, book.toJson(gson, 10));
		assertEquals(List.of(false, false, false, true), kept(places, kept));
	}

	private static List<Boolean> kept(List<Destination> places, RouteBook book)
	{
		return places.stream().map(d -> book.destination(d.getId()) != null).collect(Collectors.toList());
	}

	/** Per destination, the least landed on first, whether it has a countdown timing. */
	private static List<Boolean> timed(RouteBook book)
	{
		return book.getDestinations().stream().sorted(Comparator.comparingInt(Destination::arrivals))
			.map(d -> d.getTriggers().values().iterator().next().getFreeTicks() != null).collect(Collectors.toList());
	}

	@Test
	public void animationsThatLetThePlayerGoAreStored()
	{
		Gson gson = new Gson();
		RouteBook book = new RouteBook();
		assertTrue(book.addFreeingAnimation(3266));
		assertFalse(book.addFreeingAnimation(3266));
		assertTrue(gson.toJson(book).contains("\"freeingAnimations\":[3266]"));
		RouteBook loaded = RouteBook.fromJson(gson, gson.toJson(book));
		assertTrue(loaded.freesPlayer(3266));
		assertFalse(loaded.freesPlayer(714));
		// From before there were any.
		assertFalse(RouteBook.fromJson(gson, "{\"destinations\":[],\"targets\":[]}").freesPlayer(3266));
	}

	@Test
	public void unreadableAnimationsThatLetGoDontTakeTheRoutesDown()
	{
		for (String broken : List.of("\"x\"", "{}", "[\"a\",3266,null]", "null", "7"))
		{
			RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":1,\"landings\":"
				+ "{\"1,2,0\":1}}],\"targets\":[],\"freeingAnimations\":" + broken + "}");
			assertNotNull(broken, book.destination(1));
			assertEquals(broken, broken.contains("3266"), book.freesPlayer(3266));
		}
	}

	@Test
	public void unreadableTimingsDontTakeTheRoutesDown()
	{
		for (String broken : List.of("{\"counts\":{\"ARRIVAL\":{\"oops\":2}}}", "{\"starts\":7}", "{\"counts\":[1]}",
			"{\"counts\":{\"START\":\"x\"}}", "\"x\"", "[]"))
		{
			RouteBook book = RouteBook.fromJson(new Gson(), "{\"destinations\":[{\"id\":1,\"landings\":{\"1,2,0\":1},"
				+ "\"triggers\":{\"TAB:1:Cast\":{\"count\":1,\"freeTicks\":" + broken + "}}},{\"id\":2,"
				+ "\"landings\":{\"9,9,0\":1},\"triggers\":{\"TAB:2:Cast\":{\"count\":1,\"freeTicks\":{\"counts\":"
				+ "{\"ARRIVAL\":{\"1\":2}}}}}}],\"targets\":[]}");
			assertNull(broken, book.destination(1).getTriggers().get("TAB:1:Cast").getFreeTicks());
			assertNotNull(broken, book.destination(2).getTriggers().get("TAB:2:Cast").getFreeTicks());
		}
	}

	@Test
	public void ticksFromTheClickBeforeAMissedPickAreForgottenOnceThePickIsKnown()
	{
		ClickKey nexus = new ClickKey(ClickKey.Kind.OBJECT, 33410, "Teleport Menu", new Tile(1948, 7108, 2));
		ClickKey weiss = new ClickKey(ClickKey.Kind.PICK, 17, "Weiss", null);
		Tile landing = new Tile(2847, 3939, 0);
		RouteBook book = new RouteBook();
		FreeTicks free = new FreeTicks();
		free.add(new Progress(10, new Tile(1950, 7108, 2), 9, false, 21, 24), 25, true, -1);
		book.record(List.of(nexus), null, null, landing, 3).getTriggers().values().iterator().next().setFreeTicks(free);

		Destination d = book.record(List.of(nexus, weiss), null, null, landing, 3);
		FreeTicks kept = d.getTriggers().get(RouteBook.chainKey(List.of(nexus, weiss))).getFreeTicks();
		assertEquals(Map.of(FreeTicks.From.ANIMATION, Map.of(4, 1), FreeTicks.From.ARRIVAL, Map.of(1, 1)),
			kept.getCounts());
		assertEquals(Set.of(), kept.getStarts());
	}
}
