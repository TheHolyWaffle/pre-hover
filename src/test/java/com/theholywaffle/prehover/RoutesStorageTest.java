package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Tile;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Routes stored by an older version, too big to sync, are stored again small as soon as they're read. */
public class RoutesStorageTest
{
	private static final int SYNC_LIMIT = 256 * 1024;
	private static final ClickKey CAPE = new ClickKey(ClickKey.Kind.TAB, 25362448, "Teleport Farming cape(t)", null);

	private final Gson gson = new Gson();
	private final ConfigManager configManager = Fixtures.configManager();

	@Test
	public void anOversizedStoreFromAnOlderVersionIsStoredAgainSmall()
	{
		String old = olderStore();
		assertTrue(old.length() > SYNC_LIMIT);
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(old);

		Routes routes = Fixtures.routes(null, null, configManager, gson);

		ArgumentCaptor<String> stored = ArgumentCaptor.forClass(String.class);
		verify(configManager).setConfiguration(eq(PreHoverConfig.GROUP), eq(Routes.CONFIG_KEY), stored.capture());
		String now = stored.getValue();
		assertTrue(now.length() < SYNC_LIMIT);
		assertFalse(now.contains("\"icon\""));
		assertFalse(now.contains("Attack"));
		RouteBook book = RouteBook.fromJson(gson, now);
		Destination guild = book.destinationFor(List.of(CAPE), new Tile(1248, 3726, 0));
		assertNotNull(guild);
		assertEquals(1, book.targetsAt(guild).size());
		assertEquals(Integer.valueOf(-200), guild.getGround().get("1248,3726,0"));
		assertEquals(book.getDestinations().size(), routes.getBook().getDestinations().size());
	}

	@Test
	public void aCurrentStoreIsLeftAlone()
	{
		RouteBook book = new RouteBook();
		book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3).setName("Farming Guild");
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(book.toJson(gson));

		Fixtures.routes(null, null, configManager, gson);

		verify(configManager, never()).setConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void anUnreadableStoreIsNotOverwritten()
	{
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn("{\"not\":\"routes\"}");

		Fixtures.routes(null, null, configManager, gson);

		verify(configManager, never()).setConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void changesMadeTogetherAreStoredOnceOffTheClientThread()
	{
		Queue<Runnable> client = new ArrayDeque<>();
		Queue<Runnable> background = new ArrayDeque<>();
		Routes routes = new Routes(null, null, configManager, gson, null, json -> { }, a -> { }, client::add,
			background::add);
		record(routes, 1);
		routes.save();
		record(routes, 2);
		routes.save();
		assertEquals(1, client.size());
		client.remove().run();
		verify(configManager, never()).setConfiguration(anyString(), anyString(), anyString());

		// What changes from here on is for the next save.
		record(routes, 3);
		background.remove().run();
		assertEquals(2, stored().getDestinations().size());
		routes.save();
		client.remove().run();
		background.remove().run();
		assertEquals(3, stored().getDestinations().size());
	}

	@Test
	public void stoppingStoresWhatIsStillWaiting()
	{
		Queue<Runnable> background = new ArrayDeque<>();
		Routes routes = new Routes(null, null, configManager, gson, null, json -> { }, a -> { }, Runnable::run,
			background::add);
		record(routes, 1);
		routes.save();
		routes.storeSaved();
		assertEquals(1, stored().getDestinations().size());

		background.remove().run();
		routes.storeSaved();
		verify(configManager, times(1)).setConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void savingNowStoresAChangeStillWaitingAndTellsNobodyLater()
	{
		Queue<Runnable> client = new ArrayDeque<>();
		List<RouteBook.Copy> told = new ArrayList<>();
		Routes routes = new Routes(null, null, configManager, gson, null, told::add, a -> { }, client::add,
			Runnable::run);
		record(routes, 1);
		routes.save();
		routes.saveNow();
		assertEquals(1, stored().getDestinations().size());

		client.remove().run();
		assertTrue(told.isEmpty());
		verify(configManager, times(1)).setConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void aBookOverTheCapIsStoredTrimmedWithTheLastLanding()
	{
		Routes routes = Fixtures.routes(null, null, configManager, gson);
		// The last landing is on the least visited place: the first to go, if it could.
		for (int i = 0; i < 2 * 99; i++)
		{
			record(routes, i % 99).setName("x".repeat(2000));
		}
		int last = record(routes, 99).getId();
		routes.save();

		ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
		verify(configManager, times(1)).setConfiguration(anyString(), anyString(), json.capture());
		assertTrue(json.getValue().length() <= 160_000);
		int kept = stored().getDestinations().size();
		assertTrue(kept > 60 && kept < 100);
		assertNotNull(stored().destination(last));
		assertEquals(100, routes.getBook().getDestinations().size());
	}

	/** Lands somewhere of its own for each {@code n}. */
	private static Destination record(Routes routes, int n)
	{
		return routes.getBook().record(List.of(new ClickKey(ClickKey.Kind.ITEM, 1000 + n, "Teleport", null)), null,
			null, new Tile(2000 + 20 * n, 3000, 0), 3);
	}

	private RouteBook stored()
	{
		ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
		verify(configManager, atLeastOnce()).setConfiguration(eq(PreHoverConfig.GROUP), eq(Routes.CONFIG_KEY),
			json.capture());
		return RouteBook.fromJson(gson, json.getValue());
	}

	/** As older versions stored routes: pictures, every survey, and fights. */
	private String olderStore()
	{
		RouteBook book = new RouteBook();
		Destination guild = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		guild.getGround().put("1248,3726,0", -200);
		book.addManual(guild, "Shelves", List.of(new ObjectSnapshot(34506, new Tile(1246, 3733, 0))));
		for (int i = 0; i < 60; i++)
		{
			Destination d = book.record(List.of(new ClickKey(ClickKey.Kind.ITEM, 1000 + i, "Teleport", null)), null,
				null, new Tile(2000 + 20 * i, 3000, 0), 3);
			for (int t = 0; t < 400; t++)
			{
				d.getGround().put((2000 + 20 * i + t % 20) + "," + (3000 + t / 20) + ",0", -100);
			}
		}
		JsonObject tree = gson.toJsonTree(book).getAsJsonObject();
		JsonArray destinations = tree.getAsJsonArray("destinations");
		for (int i = 0; i < destinations.size(); i++)
		{
			destinations.get(i).getAsJsonObject().addProperty("icon", "iVBORw0KGgo" + "A".repeat(1500));
		}
		JsonObject fight = new JsonObject();
		fight.addProperty("id", 999);
		JsonObject landings = new JsonObject();
		landings.addProperty("3200,3200,0", 2);
		fight.add("landings", landings);
		JsonObject triggers = new JsonObject();
		JsonObject stats = new JsonObject();
		stats.addProperty("count", 2);
		triggers.add("NPC:7278:Attack", stats);
		fight.add("triggers", triggers);
		destinations.add(fight);
		return gson.toJson(tree);
	}
}
