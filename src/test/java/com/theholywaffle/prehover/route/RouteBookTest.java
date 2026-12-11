package com.theholywaffle.prehover.route;

import com.google.gson.Gson;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import org.junit.Test;

public class RouteBookTest
{
	private static final ClickKey CAPE = new ClickKey(ClickKey.Kind.WIDGET, 25362448, "Teleport Farming cape(t)", null);
	private static final ClickKey RUB = new ClickKey(ClickKey.Kind.ITEM, 2552, "Rub", null);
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
		assertTrue(cape.getTriggers().isEmpty());
		// The same chain landing somewhere else doesn't take it there.
		assertNotEquals(cape, book.record(List.of(CAPE), null, null, new Tile(1300, 3724, 0), 3));
		assertSame(cape, book.record(List.of(CAPE), null, null, new Tile(1249, 3724, 0), 3));
		assertEquals(List.of(shelves), book.targetsAt(cape));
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

	@Test
	public void sameFirstClickThreeTimesBecomesATarget()
	{
		RouteBook book = new RouteBook();
		Destination d = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		ClickKey booth = new ClickKey(ClickKey.Kind.OBJECT, 10355, "Bank", new Tile(1253, 3741, 0));
		assertNull(book.firstClick(d, booth, booth.getId(), "Bank booth"));
		assertNull(book.firstClick(d, booth, booth.getId(), "Bank booth"));
		Target t = book.firstClick(d, booth, booth.getId(), "Bank booth");
		assertNotNull(t);
		assertEquals(Target.Source.LEARNED, t.getSource());
		assertEquals(List.of(t), book.targetsAt(d));
		for (int i = 0; i < 3; i++)
		{
			assertNull(book.firstClick(d, booth, booth.getId(), "Bank booth"));
		}
		assertEquals(1, book.getTargets().size());
		assertEquals(List.of(new ObjectSnapshot(10355, new Tile(1253, 3741, 0))), t.getObjects());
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
			book.firstClick(d, booth, booth.getId(), "Bank chest");
		}
		Gson gson = new Gson();
		RouteBook copy = gson.fromJson(gson.toJson(book), RouteBook.class);
		assertSame(copy.destination(d.getId()), copy.predict(List.of(RUB, FEROX), null, 1).getDestination());
		assertEquals(book.getTargets(), copy.getTargets());
		assertEquals(2, copy.record(List.of(RUB, FEROX), null, null, new Tile(3151, 3635, 0), 4).arrivals());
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
		assertNull(book.destinationNear(new Tile(0, 0, 0)));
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
			book.firstClick(d, chest, chest.getId(), "Bank chest");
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
}
