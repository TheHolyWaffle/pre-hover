package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.Tile;
import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.HashTable;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.WidgetNode;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPreFired;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** How destinations are named and pictured from the clicks and menu picks that led there. */
public class RoutesNamingTest
{
	private final Client client = mock(Client.class);
	private final Player player = mock(Player.class);
	private Routes routes;
	private int tick = 100;

	@Before
	@SuppressWarnings("unchecked")
	public void setUp()
	{
		Fixtures.worldView(client, 1900, 7000, 2);
		when(client.getLocalPlayer()).thenReturn(player);
		when(client.getTickCount()).thenAnswer(i -> tick);
		when(client.getWidgetRoots()).thenReturn(new Widget[0]);
		HashTable<WidgetNode> interfaces = mock(HashTable.class);
		when(interfaces.iterator()).thenAnswer(i -> Collections.emptyIterator());
		when(client.getComponentTable()).thenReturn(interfaces);
		standOn(new WorldPoint(1948, 7106, 2));
		routes = new Routes(client, mock(PreHoverConfig.class), mock(ConfigManager.class), new Gson(), null, json -> { },
			a -> { });
		routes.tick(player);
	}

	private void standOn(WorldPoint p)
	{
		when(player.getWorldLocation()).thenReturn(p);
	}

	private void click(MenuAction action, int id, int itemId, String option, String target, int param1, Widget w)
	{
		MenuEntry e = mock(MenuEntry.class);
		when(e.getType()).thenReturn(action);
		when(e.getIdentifier()).thenReturn(id);
		when(e.getItemId()).thenReturn(itemId);
		when(e.getOption()).thenReturn(option);
		when(e.getTarget()).thenReturn(target);
		when(e.getParam0()).thenReturn(43);
		when(e.getParam1()).thenReturn(param1);
		when(e.getWidget()).thenReturn(w);
		routes.clicked(new MenuOptionClicked(e));
	}

	/** A teleport with a scene load: moved on the next tick, landed on the one after. */
	private Destination teleportTo(WorldPoint landing)
	{
		tick++;
		routes.getTracker().animationEnded(tick);
		routes.getTracker().loading();
		standOn(landing);
		routes.tick(player);
		tick++;
		routes.tick(player);
		return routes.getBook().getDestinations().get(routes.getBook().getDestinations().size() - 1);
	}

	@Test
	public void aMenuPickByKeyNamesTheDestination()
	{
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "<col=ffff>Portal Nexus", 59, null);
		int nexus = InterfaceID.TELENEXUS_TELEPORT;
		Widget entry = mock(Widget.class);
		when(entry.getId()).thenReturn(WidgetUtil.packComponentId(nexus, 4));
		when(entry.getText()).thenReturn("<col=ffffff>2</col> : Catherby");
		when(client.getTopLevelInterfaceId()).thenReturn(nexus);
		when(client.getWidgetRoots()).thenReturn(new Widget[]{entry});
		routes.widgetLoaded(nexus);
		routes.keyTyped('2');

		Destination d = teleportTo(new WorldPoint(2800, 3450, 0));
		assertEquals("Portal Nexus > Catherby", d.getName());
		assertEquals("OBJECT:33410:Teleport Menu@1943,7059,2 > PICK:17:Catherby",
			d.getTriggers().keySet().iterator().next());
	}

	@Test
	public void aNexusKeyMakesTheMouseRoutePredictableBeforeTheNextTick()
	{
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "Portal Nexus", 59, null);
		int nexus = InterfaceID.TELENEXUS_TELEPORT;
		Widget entry = mock(Widget.class);
		when(entry.getId()).thenReturn(WidgetUtil.packComponentId(nexus, 12));
		when(entry.getText()).thenReturn("<col=ffffff>3</col> : Weiss");
		when(client.getTopLevelInterfaceId()).thenReturn(nexus);
		when(client.getWidgetRoots()).thenReturn(new Widget[]{entry});
		routes.widgetLoaded(nexus);
		ClickKey root = routes.getTracker().getPending().get(0);
		Destination weiss = routes.getBook().record(List.of(root, new ClickKey(ClickKey.Kind.PICK, nexus, "Weiss", null)),
			null, null, new Tile(2847, 3941, 0), 1);
		assertNull(routes.predict());
		routes.readOpenedMenus();
		// The game can hide the entries before the key reaches the client thread.
		when(client.getWidgetRoots()).thenReturn(new Widget[0]);
		assertTrue(routes.keyTyped('3'));
		assertEquals(tick, routes.getTracker().getPendingClickTick());
		assertSame(weiss, routes.predict().getDestination());
	}

	@Test
	public void aBurstOfInterfaceLoadsQueuesOneReadPerGroup()
	{
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "Portal Nexus", 59, null);
		int nexus = InterfaceID.TELENEXUS_TELEPORT;
		Widget entry = mock(Widget.class);
		when(entry.getId()).thenReturn(WidgetUtil.packComponentId(nexus, 12));
		when(client.getTopLevelInterfaceId()).thenReturn(nexus);
		when(client.getWidgetRoots()).thenReturn(new Widget[]{entry});

		assertTrue(routes.widgetLoaded(nexus));
		assertFalse(routes.widgetLoaded(InterfaceID.INVENTORY));
		assertFalse(routes.widgetLoaded(nexus));
		when(entry.getText()).thenReturn("3: Weiss");
		routes.readOpenedMenus();
		assertTrue(routes.widgetLoaded(InterfaceID.INVENTORY));
		routes.readOpenedMenus();
		verify(client, times(1)).getWidgetRoots();
		when(client.getWidgetRoots()).thenReturn(new Widget[0]);
		assertTrue(routes.keyTyped('3'));
		assertEquals("Weiss", routes.getTracker().getPending().get(1).getOption());
	}

	@Test
	public void aScriptedNexusPickUsesTheRowEvenWhenTheHotkeyWasConsumed()
	{
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "Portal Nexus", 59, null);
		int nexus = InterfaceID.TELENEXUS_TELEPORT;
		routes.widgetLoaded(nexus);
		scriptedNexusRow("<col=ffffff>Shift+3</col> : Weiss");
		ClickKey root = routes.getTracker().getPending().get(0);
		ClickKey pick = new ClickKey(ClickKey.Kind.PICK, nexus, "Weiss", null);
		Destination weiss = routes.getBook().record(List.of(root, pick), null, null, new Tile(2847, 3941, 0), 1);
		assertNull(routes.predict());

		ScriptPreFired event = Fixtures.resumeScript(InterfaceID.TelenexusTeleport.KEY_LISTENERS, 2);
		assertTrue(routes.scriptedMenuPick(event));
		assertEquals(List.of(root, pick), routes.getTracker().getPending());
		assertSame(weiss, routes.predict().getDestination());
		assertFalse(routes.scriptedMenuPick(event));
		assertSame(weiss, routes.predict().getDestination());
	}

	@Test
	public void unrelatedOrUnopenedResumeWidgetsDoNotSetTheRoute()
	{
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "Portal Nexus", 59, null);
		scriptedNexusRow("3: Weiss");
		ScriptPreFired nexus = Fixtures.resumeScript(InterfaceID.TelenexusTeleport.KEY_LISTENERS, 2);
		assertFalse(routes.scriptedMenuPick(nexus));
		routes.widgetLoaded(InterfaceID.TELENEXUS_TELEPORT);
		assertFalse(routes.scriptedMenuPick(Fixtures.resumeScript(InterfaceID.TelenexusTeleport.ROWS1, 2)));
		assertFalse(routes.scriptedMenuPick(Fixtures.resumeScript(InterfaceID.TelenexusTeleport.KEY_LISTENERS, -1)));
		assertFalse(routes.scriptedMenuPick(new ScriptPreFired(Routes.RESUME_PAUSE_BUTTON_SCRIPT)));
		routes.widgetClosed(InterfaceID.TELENEXUS_TELEPORT);
		assertFalse(routes.scriptedMenuPick(nexus));
		assertEquals(1, routes.getTracker().getPending().size());
	}

	private void scriptedNexusRow(String text)
	{
		Widget listeners = mock(Widget.class);
		Widget resume = mock(Widget.class);
		Widget caption = mock(Widget.class);
		when(client.getWidget(InterfaceID.TelenexusTeleport.KEY_LISTENERS)).thenReturn(listeners);
		when(listeners.getChild(2)).thenReturn(resume);
		when(resume.getId()).thenReturn(InterfaceID.TelenexusTeleport.KEY_LISTENERS);
		when(client.getScriptActiveWidget()).thenReturn(caption);
		when(client.getScriptDotWidget()).thenReturn(resume);
		when(caption.getText()).thenReturn(text);
		routes.menuRowCreated(Routes.NEXUS_CREATE_ROW);
	}

	@Test
	public void aTripWhosePickWentUnseenJoinsThePickedOneAndANamelessOneGetsTheName()
	{
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "<col=ffff>Portal Nexus", 59, null);
		Destination unpicked = teleportTo(new WorldPoint(2846, 3940, 0));
		assertEquals("Portal Nexus (Teleport Menu)", unpicked.getName());

		standOn(new WorldPoint(1948, 7106, 2));
		tick += 5;
		routes.tick(player);
		click(MenuAction.GAME_OBJECT_SECOND_OPTION, 33410, -1, "Teleport Menu", "<col=ffff>Portal Nexus", 59, null);
		Widget entry = mock(Widget.class);
		when(entry.getId()).thenReturn(WidgetUtil.packComponentId(InterfaceID.TELENEXUS_TELEPORT, 12));
		when(entry.getText()).thenReturn("<col=ffffff>3</col> :  Weiss");
		when(client.getTopLevelInterfaceId()).thenReturn(InterfaceID.TELENEXUS_TELEPORT);
		when(client.getWidgetRoots()).thenReturn(new Widget[]{entry});
		routes.widgetLoaded(InterfaceID.TELENEXUS_TELEPORT);
		routes.keyTyped('3');
		Destination weiss = teleportTo(new WorldPoint(2845, 3941, 0));
		assertSame(unpicked, weiss);
		assertEquals("Portal Nexus > Weiss", weiss.getName());
		assertEquals(1, routes.getBook().getDestinations().size());
	}

	@Test
	public void spellsAndWornItemsAreNamedAfterThemselvesWithTheirPicture()
	{
		Widget spell = mock(Widget.class);
		when(spell.getSpriteId()).thenReturn(356);
		click(MenuAction.CC_OP, 1, -1, "Cast", "<col=00ff00>Teleport to House", 14286882, spell);
		routes.getTracker().animationStarted(tick, true);
		Destination house = teleportTo(new WorldPoint(1922, 7051, 2));
		assertEquals("Teleport to House", house.getName());
		assertEquals(356, house.getIconSpriteId());

		Widget slot = mock(Widget.class);
		Widget cape = mock(Widget.class);
		when(cape.getItemId()).thenReturn(9811);
		when(slot.getDynamicChildren()).thenReturn(new Widget[]{mock(Widget.class), cape});
		tick += 5;
		click(MenuAction.CC_OP, 3, -1, "Farm Teleport", "<col=ff9040>Ardougne cloak 4", 25362448, slot);
		routes.getTracker().animationStarted(tick, true);
		Destination farm = teleportTo(new WorldPoint(2673, 3375, 0));
		assertEquals("Ardougne cloak 4 (Farm Teleport)", farm.getName());
		assertEquals(9811, farm.getIconItemId());
	}

	@Test
	public void theCameraAsThePlayerBecameFreeIsStoredFromTheTileTheyLandOn()
	{
		click(MenuAction.GAME_OBJECT_FIRST_OPTION, 16464, -1, "Climb", "Rocks", 59, null);
		tick++;
		routes.getTracker().animationEnded(tick);
		routes.getTracker().loading();
		standOn(new WorldPoint(2839, 3693, 0));
		routes.tick(player);
		// Rocks free the player a step before they land: the camera then is from that step's tile.
		routes.freed(new int[]{99, -1, 203}, new WorldPoint(2839, 3693, 0));
		tick++;
		standOn(new WorldPoint(2838, 3693, 0));
		routes.tick(player);
		tick++;
		routes.tick(player);
		Destination d = routes.getBook().getDestinations().get(routes.getBook().getDestinations().size() - 1);
		assertEquals(new Tile(2838, 3693, 0), Destination.mostLanded(d.getLandings()));
		assertArrayEquals(new int[]{99 + 128, -1, 203}, d.getFreeFocus());
	}

	@Test
	public void aTeleportThatFreesAsItLandsForgetsTheCameraStoredForItBefore()
	{
		Destination d = null;
		for (int i = 0; i < 2; i++)
		{
			tick += 5;
			standOn(new WorldPoint(2700, 3400, 0));
			routes.tick(player);
			click(MenuAction.CC_OP, 1, -1, "Cast", "<col=00ff00>Camelot Teleport", 14286885, null);
			routes.getTracker().animationStarted(tick, true);
			d = teleportTo(new WorldPoint(2757, 3478, 0));
			assertTrue(routes.getTracker().isFreeingTeleport());
			assertNull(d.getFreeFocus());
			// As an older version stored it.
			d.setFreeFocus(new int[]{99, -1, 203});
		}
	}
}
