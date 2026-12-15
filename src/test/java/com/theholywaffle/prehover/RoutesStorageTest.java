package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Tile;
import java.util.List;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Routes stored by an older version, too big to sync, are stored again small as soon as they're read. */
public class RoutesStorageTest
{
	private static final int SYNC_LIMIT = 256 * 1024;
	private static final ClickKey CAPE = new ClickKey(ClickKey.Kind.TAB, 25362448, "Teleport Farming cape(t)", null);

	private final Gson gson = new Gson();
	private final ConfigManager configManager = mock(ConfigManager.class);

	@Test
	public void anOversizedStoreFromAnOlderVersionIsStoredAgainSmall()
	{
		String old = olderStore();
		assertTrue(old.length() > SYNC_LIMIT);
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(old);

		Routes routes = new Routes(null, null, configManager, gson, null, json -> { }, a -> { });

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

		new Routes(null, null, configManager, gson, null, json -> { }, a -> { });

		verify(configManager, never()).setConfiguration(anyString(), anyString(), anyString());
	}

	@Test
	public void anUnreadableStoreIsNotOverwritten()
	{
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn("{\"not\":\"routes\"}");

		new Routes(null, null, configManager, gson, null, json -> { }, a -> { });

		verify(configManager, never()).setConfiguration(anyString(), anyString(), anyString());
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
