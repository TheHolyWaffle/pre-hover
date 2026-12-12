package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.runelite.api.Client;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Shift-right-click entries, on a mocked scene with a multiloc altar like the POH's. */
public class RoutesMenuTest
{
	private static final int BASE = 29150;
	private static final int FORM = 31858;
	private static final int BASE_X = 3200;
	private static final int BASE_Y = 3200;
	private static final int PLANE = 1;

	private final Client client = mock(Client.class);
	private final WorldView worldView = mock(WorldView.class);
	private final Tile[][][] tiles = new Tile[Constants.MAX_Z][Constants.SCENE_SIZE][Constants.SCENE_SIZE];
	private final List<MenuEntry> menu = new ArrayList<>();
	/** Entries the plugin inserted, with the index each went in at. */
	private final List<MenuEntry> created = new ArrayList<>();
	private final List<Integer> createdAt = new ArrayList<>();
	private Routes routes;

	@Before
	public void setUp()
	{
		when(client.getTopLevelWorldView()).thenReturn(worldView);
		when(worldView.getBaseX()).thenReturn(BASE_X);
		when(worldView.getBaseY()).thenReturn(BASE_Y);
		when(worldView.getSizeX()).thenReturn(Constants.SCENE_SIZE);
		when(worldView.getSizeY()).thenReturn(Constants.SCENE_SIZE);
		when(worldView.getPlane()).thenReturn(PLANE);
		Scene scene = mock(Scene.class);
		when(scene.getTiles()).thenReturn(tiles);
		when(worldView.getScene()).thenReturn(scene);
		ObjectComposition multiloc = mock(ObjectComposition.class);
		when(multiloc.getImpostorIds()).thenReturn(new int[]{FORM - 1, FORM});
		when(client.getObjectDefinition(BASE)).thenReturn(multiloc);

		Player player = mock(Player.class);
		when(player.getWorldLocation()).thenReturn(new WorldPoint(BASE_X + 12, BASE_Y + 20, PLANE));
		when(client.getLocalPlayer()).thenReturn(player);
		when(client.isKeyPressed(KeyCode.KC_SHIFT)).thenReturn(true);

		Menu clientMenu = mock(Menu.class);
		when(client.getMenu()).thenReturn(clientMenu);
		when(clientMenu.getMenuEntries()).thenAnswer(i -> menu.toArray(new MenuEntry[0]));
		when(clientMenu.createMenuEntry(anyInt())).thenAnswer(i ->
		{
			MenuEntry e = mock(MenuEntry.class, RETURNS_SELF);
			created.add(e);
			createdAt.add(i.getArgument(0));
			return e;
		});

		routes = new Routes(client, null, mock(ConfigManager.class), new Gson(), null, json -> { }, a -> { });
		routes.getBook().record(List.of(new ClickKey(ClickKey.Kind.TAB, 1, "Cast", null)), null, null,
			new com.theholywaffle.prehover.route.Tile(BASE_X + 12, BASE_Y + 20, PLANE), 3)
			.setName("Portal Nexus > Weiss");
	}

	private void altarAt(int sceneX, int sceneY)
	{
		Tile tile = mock(Tile.class);
		GameObject altar = mock(GameObject.class);
		when(altar.getId()).thenReturn(BASE);
		when(tile.getGameObjects()).thenReturn(new GameObject[]{altar});
		tiles[PLANE][sceneX][sceneY] = tile;
	}

	/** An Examine entry as the game adds it for a multiloc: with the ID of the form it shows. */
	private void examine(int sceneX, int sceneY)
	{
		MenuEntry walk = mock(MenuEntry.class);
		when(walk.getType()).thenReturn(MenuAction.WALK);
		MenuEntry examine = mock(MenuEntry.class);
		when(examine.getType()).thenReturn(MenuAction.EXAMINE_OBJECT);
		when(examine.getIdentifier()).thenReturn(FORM);
		when(examine.getParam0()).thenReturn(sceneX);
		when(examine.getParam1()).thenReturn(sceneY);
		when(examine.getTarget()).thenReturn("<col=ffff>Altar of the Occult");
		menu.add(walk);
		menu.add(examine);
	}

	private static String target(MenuEntry e)
	{
		ArgumentCaptor<String> target = ArgumentCaptor.forClass(String.class);
		verify(e).setTarget(target.capture());
		return target.getValue();
	}

	private static String option(MenuEntry e)
	{
		ArgumentCaptor<String> option = ArgumentCaptor.forClass(String.class);
		verify(e).setOption(option.capture());
		return option.getValue();
	}

	@SuppressWarnings("unchecked")
	private static void click(MenuEntry e)
	{
		ArgumentCaptor<Consumer<MenuEntry>> onClick = ArgumentCaptor.forClass(Consumer.class);
		verify(e).onClick(onClick.capture());
		onClick.getValue().accept(e);
	}

	@Test
	public void preHoverAMultilocStoresItsBaseIdAndOffersOffNextWhichOnlyTurnsItOff()
	{
		altarAt(10, 20);
		examine(10, 20);
		routes.menuOpened();
		assertEquals(1, created.size());
		assertEquals("Pre-hover", option(created.get(0)));
		// Right above Examine.
		assertEquals(List.of(2), createdAt);
		assertEquals("<col=ffff>Altar of the Occult<col=a0a0a0> (via Weiss)", target(created.get(0)));

		click(created.get(0));
		Target t = routes.getBook().getTargets().get(0);
		assertEquals("Altar of the Occult", t.getName());
		assertEquals(BASE, t.getObjects().get(0).getObjectId());

		created.clear();
		routes.menuOpened();
		assertEquals("Pre-hover off", option(created.get(0)));
		click(created.get(0));
		assertEquals(List.of(t), routes.getBook().getTargets());
		assertEquals(Target.State.OFF, t.getState());

		created.clear();
		routes.menuOpened();
		assertEquals(1, created.size());
		assertEquals("Pre-hover", option(created.get(0)));
		click(created.get(0));
		assertEquals(Target.State.ON, t.getState());
	}

	/** Lands where the altar is, as after casting a teleport, and venerates it. */
	private void arriveAndVenerate()
	{
		ClickKey cast = new ClickKey(ClickKey.Kind.TAB, 1, "Cast", null);
		com.theholywaffle.prehover.route.Tile landing =
			new com.theholywaffle.prehover.route.Tile(BASE_X + 12, BASE_Y + 20, PLANE);
		routes.landed(new Arrival(List.of(cast), null, landing, 0, Arrival.Reason.JUMP, 3, null));
		MenuEntry venerate = mock(MenuEntry.class);
		when(venerate.getType()).thenReturn(MenuAction.GAME_OBJECT_FIRST_OPTION);
		when(venerate.getIdentifier()).thenReturn(FORM);
		when(venerate.getOption()).thenReturn("Venerate");
		when(venerate.getTarget()).thenReturn("<col=ffff>Altar of the Occult");
		when(venerate.getParam0()).thenReturn(10);
		when(venerate.getParam1()).thenReturn(20);
		routes.clicked(new MenuOptionClicked(venerate));
	}

	@Test
	public void learningSuggestsInChatTwiceAndTheMenuTakesItUpOrHidesIt()
	{
		PreHoverConfig config = mock(PreHoverConfig.class);
		when(config.learning()).thenReturn(LearnMode.SUGGEST);
		when(config.suggestInChat()).thenReturn(true);
		ChatMessageManager chat = mock(ChatMessageManager.class);
		routes = new Routes(client, config, mock(ConfigManager.class), new Gson(), chat, json -> { }, a -> { });
		altarAt(10, 20);
		for (int i = 0; i < 3; i++)
		{
			arriveAndVenerate();
		}
		Target t = routes.getBook().getTargets().get(0);
		assertEquals(Target.State.SUGGESTED, t.getState());
		assertEquals(BASE, t.getObjects().get(0).getObjectId());
		verify(chat, times(1)).queue(any());
		// Once more on the next arrival, then never again.
		arriveAndVenerate();
		arriveAndVenerate();
		verify(chat, times(2)).queue(any());

		examine(10, 20);
		routes.menuOpened();
		assertEquals(2, created.size());
		assertEquals("Pre-hover: hide", option(created.get(0)));
		assertEquals("Pre-hover", option(created.get(1)));
		click(created.get(1));
		assertEquals(Target.State.ON, t.getState());

		t.setState(Target.State.SUGGESTED);
		created.clear();
		routes.menuOpened();
		click(created.get(0));
		assertEquals(Target.State.HIDDEN, t.getState());
		created.clear();
		routes.menuOpened();
		assertEquals(List.of("Pre-hover"), List.of(option(created.get(0))));
		assertEquals(1, created.size());
	}

	@Test
	public void learningOffLearnsNothing()
	{
		PreHoverConfig config = mock(PreHoverConfig.class);
		when(config.learning()).thenReturn(LearnMode.OFF);
		routes = new Routes(client, config, mock(ConfigManager.class), new Gson(), null, json -> { }, a -> { });
		altarAt(10, 20);
		for (int i = 0; i < 5; i++)
		{
			arriveAndVenerate();
		}
		assertTrue(routes.getBook().getTargets().isEmpty());
	}

	@Test
	public void offersPreHoverAllWhenThereAreMoreNearby()
	{
		altarAt(10, 20);
		altarAt(14, 18);
		examine(10, 20);
		routes.menuOpened();
		assertEquals(2, created.size());
		// Both go in above Examine; the last inserted shows on top.
		assertEquals(List.of(2, 2), createdAt);
		assertEquals("Pre-hover", option(created.get(0)));
		assertEquals("Pre-hover all", option(created.get(1)));
		click(created.get(1));
		assertEquals(2, routes.getBook().getTargets().get(0).getObjects().size());
	}

	@Test
	public void nothingAtAHiddenDestination()
	{
		routes.getBook().getDestinations().get(0).setHidden(true);
		altarAt(10, 20);
		examine(10, 20);
		routes.menuOpened();
		assertEquals(List.of(), created);
	}

	@Test
	public void nothingWithoutShift()
	{
		when(client.isKeyPressed(KeyCode.KC_SHIFT)).thenReturn(false);
		altarAt(10, 20);
		examine(10, 20);
		routes.menuOpened();
		assertEquals(List.of(), created);
	}
}
