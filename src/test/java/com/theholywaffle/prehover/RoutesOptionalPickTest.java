package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Tile;
import com.theholywaffle.prehover.route.TransitionTracker;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Teleport to House, learned with its warning's "Cast teleport anyway" and then cast without the warning. */
public class RoutesOptionalPickTest
{
	private static final int SPELL = 14286882;
	private static final ClickKey HOUSE = new ClickKey(ClickKey.Kind.TAB, SPELL, "Cast Teleport to House", null);
	private static final ClickKey ANYWAY = new ClickKey(ClickKey.Kind.PICK, 219, "Cast teleport anyway", null);
	private static final Tile FROM = new Tile(1743, 3517, 0);
	private static final Tile HOUSE_TILE = new Tile(1922, 7051, 2);

	private final Client client = mock(Client.class);
	private Routes routes;
	private Destination house;
	private int tick = 100;

	@Before
	public void setUp()
	{
		Fixtures.worldView(client, 1700, 3480, 0);
		PreHoverConfig config = mock(PreHoverConfig.class);
		when(config.minArrivals()).thenReturn(1);
		when(config.learning()).thenReturn(LearnMode.OFF);
		routes = new Routes(client, config, mock(ConfigManager.class), new Gson(), null, json -> { }, a -> { });
		house = routes.getBook().record(List.of(HOUSE, ANYWAY), null, FROM, HOUSE_TILE, 4);
	}

	@Test
	public void aCastWithoutTheWarningPredictsTheHouseNextTime()
	{
		cast();
		assertNull(routes.predict());
		arrive();

		cast();
		assertSame(house, routes.predict().getDestination());
		assertEquals(1, routes.getBook().getDestinations().size());
	}

	@Test
	public void aCastWhoseMenuWasUpStaysWithThePick()
	{
		cast();
		Widget caption = mock(Widget.class);
		when(client.getScriptActiveWidget()).thenReturn(caption);
		routes.menuRowCreated(Routes.MENU_CREATE_ENTRY);
		arrive();

		cast();
		assertNull(routes.predict());
		assertEquals(List.of(RouteBook.chainKey(List.of(HOUSE, ANYWAY))), List.copyOf(house.getTriggers().keySet()));
	}

	private void cast()
	{
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getType()).thenReturn(MenuAction.CC_OP);
		when(entry.getOption()).thenReturn("Cast");
		when(entry.getTarget()).thenReturn("<col=00ff00>Teleport to House</col>");
		when(entry.getIdentifier()).thenReturn(1);
		when(entry.getParam0()).thenReturn(-1);
		when(entry.getParam1()).thenReturn(SPELL);
		when(entry.getItemId()).thenReturn(-1);
		when(client.getTickCount()).thenReturn(tick);
		routes.clicked(new MenuOptionClicked(entry));
	}

	/** The cast's scene load, then standing still. */
	private void arrive()
	{
		TransitionTracker tracker = routes.getTracker();
		tracker.tick(tick++, FROM, FROM);
		tracker.loading();
		tracker.tick(tick++, HOUSE_TILE, HOUSE_TILE);
		tracker.tick(tick++, HOUSE_TILE, HOUSE_TILE);
		tracker.tick(tick++, HOUSE_TILE, HOUSE_TILE);
	}
}
