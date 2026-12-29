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
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.SceneTilePaint;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.chat.ChatMessageManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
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

		routes = new Routes(client, null, Fixtures.configManager(), new Gson(), null, json -> { }, a -> { },
			Runnable::run, Runnable::run);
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
		assertNull(t.getStyle().getShowLabel());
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

	@Test
	public void whileATeleportWindsDownTheMenuIsForTheWayJustTaken()
	{
		com.theholywaffle.prehover.route.Tile here =
			new com.theholywaffle.prehover.route.Tile(BASE_X + 12, BASE_Y + 20, PLANE);
		ClickKey cast = new ClickKey(ClickKey.Kind.TAB, 1, "Cast", null);
		ClickKey rub = new ClickKey(ClickKey.Kind.ITEM, 2552, "Rub", null);
		com.theholywaffle.prehover.route.Destination byRing = routes.getBook().record(List.of(rub), null, null, here, 3);
		byRing.setName("Ring of dueling");
		routes.landed(new Arrival(List.of(cast), null, here, 0, Arrival.Reason.JUMP, 3, null, 0));
		// Arrived by the ring, its animation still playing.
		routes.arrived(new Arrival(List.of(rub), null, here, 10, Arrival.Reason.LOADING, 3, null, 0));

		altarAt(10, 20);
		examine(10, 20);
		routes.menuOpened();
		assertEquals("<col=ffff>Altar of the Occult<col=a0a0a0> (via Ring of dueling)", target(created.get(0)));
		click(created.get(0));
		assertEquals(byRing.getId(), routes.getBook().getTargets().get(0).getDestinationId());
	}

	/** Lands where the altar is, as after casting a teleport, and venerates it. */
	private void arriveAndVenerate()
	{
		ClickKey cast = new ClickKey(ClickKey.Kind.TAB, 1, "Cast", null);
		com.theholywaffle.prehover.route.Tile landing =
			new com.theholywaffle.prehover.route.Tile(BASE_X + 12, BASE_Y + 20, PLANE);
		routes.landed(new Arrival(List.of(cast), null, landing, 0, Arrival.Reason.JUMP, 3, null, 0));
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
	public void learningSuggestsInChatOnceAndTheMenuTakesItUpOrHidesIt()
	{
		PreHoverConfig config = mock(PreHoverConfig.class);
		when(config.learning()).thenReturn(LearnMode.SUGGEST);
		when(config.suggestInChat()).thenReturn(true);
		ChatMessageManager chat = mock(ChatMessageManager.class);
		routes = new Routes(client, config, Fixtures.configManager(), new Gson(), chat, json -> { }, a -> { },
			Runnable::run, Runnable::run);
		altarAt(10, 20);
		for (int i = 0; i < 3; i++)
		{
			arriveAndVenerate();
		}
		Target t = routes.getBook().getTargets().get(0);
		assertEquals(Target.State.SUGGESTED, t.getState());
		assertEquals(BASE, t.getObjects().get(0).getObjectId());
		verify(chat, times(1)).queue(any());
		arriveAndVenerate();
		arriveAndVenerate();
		verify(chat, times(1)).queue(any());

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
		routes = new Routes(client, config, Fixtures.configManager(), new Gson(), null, json -> { }, a -> { },
			Runnable::run, Runnable::run);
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

	private void flatGround()
	{
		when(client.getWorldView(anyInt())).thenReturn(worldView);
		when(worldView.getTileHeights()).thenReturn(new int[Constants.MAX_Z][Constants.SCENE_SIZE + 1][Constants.SCENE_SIZE + 1]);
		when(worldView.getTileSettings()).thenReturn(new byte[Constants.MAX_Z][Constants.SCENE_SIZE][Constants.SCENE_SIZE]);
	}

	/** Right-clicks the ground at a scene tile: Walk here is the only entry the game gives. */
	private void walkHere(int sceneX, int sceneY)
	{
		Tile hovered = tiles[PLANE][sceneX][sceneY];
		if (hovered == null)
		{
			hovered = mock(Tile.class);
			when(hovered.getGameObjects()).thenReturn(new GameObject[0]);
		}
		when(hovered.getSceneLocation()).thenReturn(new Point(sceneX, sceneY));
		LocalPoint local = new LocalPoint(sceneX * 128 + 64, sceneY * 128 + 64, worldView);
		when(hovered.getLocalLocation()).thenReturn(local);
		when(worldView.getSelectedSceneTile()).thenReturn(hovered);
		MenuEntry walk = mock(MenuEntry.class);
		when(walk.getType()).thenReturn(MenuAction.WALK);
		menu.add(mock(MenuEntry.class));
		menu.add(walk);
	}

	@Test
	public void preHoverATileNamesItByItsCoordinatesAndTogglesIt()
	{
		flatGround();
		SceneTilePaint grass = mock(SceneTilePaint.class);
		when(grass.getNeColor()).thenReturn(0x2A4C);
		when(grass.getTexture()).thenReturn(-1);
		Tile floor = mock(Tile.class);
		when(floor.getSceneTilePaint()).thenReturn(grass);
		LocalPoint floorCentre = new LocalPoint(5 * 128 + 64, 6 * 128 + 64, worldView);
		when(floor.getLocalLocation()).thenReturn(floorCentre);
		when(floor.getGameObjects()).thenReturn(new GameObject[0]);
		tiles[PLANE][5][6] = floor;
		LocalPoint standing = new LocalPoint(12 * 128 + 64, 20 * 128 + 64, worldView);
		Player player = client.getLocalPlayer();
		when(player.getLocalLocation()).thenReturn(standing);
		walkHere(5, 6);
		routes.menuOpened();
		assertEquals(1, created.size());
		// Right below Walk here.
		assertEquals(List.of(1), createdAt);
		assertEquals("Pre-hover", option(created.get(0)));
		assertEquals("<col=00ffff>Tile</col><col=a0a0a0> (via Weiss)", target(created.get(0)));

		click(created.get(0));
		Target t = routes.getBook().getTargets().get(0);
		assertEquals("Tile 3205, 3206", t.getName());
		assertTrue(t.getObjects().get(0).isTile());
		assertEquals(Boolean.FALSE, t.getStyle().getShowLabel());
		// Its floor, for the side panel.
		assertNotNull(ModelIcon.read(t.getIcon()));
		assertEquals(new com.theholywaffle.prehover.route.Tile(BASE_X + 5, BASE_Y + 6, PLANE),
			t.getObjects().get(0).getLocation());
		// Its outline is kept for predicting while the scene isn't loaded.
		assertEquals(4, t.getObjects().get(0).getPoints().length);

		created.clear();
		routes.menuOpened();
		assertEquals("Pre-hover off", option(created.get(0)));
		click(created.get(0));
		assertEquals(Target.State.OFF, t.getState());

		created.clear();
		walkHere(7, 6);
		routes.menuOpened();
		assertEquals("Pre-hover", option(created.get(0)));
		click(created.get(0));
		assertEquals(2, routes.getBook().getTargets().size());
		assertEquals("Tile 3207, 3206", routes.getBook().getTargets().get(1).getName());
	}

	@Test
	public void walkingOnATileAfterArrivingLearnsNothing()
	{
		PreHoverConfig config = mock(PreHoverConfig.class);
		when(config.learning()).thenReturn(LearnMode.SHOW);
		routes = new Routes(client, config, Fixtures.configManager(), new Gson(), null, json -> { }, a -> { },
			Runnable::run, Runnable::run);
		ClickKey cast = new ClickKey(ClickKey.Kind.TAB, 1, "Cast", null);
		com.theholywaffle.prehover.route.Tile landing =
			new com.theholywaffle.prehover.route.Tile(BASE_X + 12, BASE_Y + 20, PLANE);
		for (int i = 0; i < 5; i++)
		{
			routes.landed(new Arrival(List.of(cast), null, landing, 0, Arrival.Reason.JUMP, 3, null, 0));
			MenuEntry walk = mock(MenuEntry.class);
			when(walk.getType()).thenReturn(MenuAction.WALK);
			when(walk.getOption()).thenReturn("Walk here");
			when(walk.getTarget()).thenReturn("");
			when(walk.getParam0()).thenReturn(5);
			when(walk.getParam1()).thenReturn(6);
			routes.clicked(new MenuOptionClicked(walk));
		}
		assertTrue(routes.getBook().getTargets().isEmpty());
	}

	/** Template chunk data as {@code WorldView.getInstanceTemplateChunks} holds it. */
	private static int chunk(int templateX, int templateY, int plane)
	{
		return plane << 24 | (templateX / 8) << 14 | (templateY / 8) << 3;
	}

	@Test
	public void inAnInstanceTheMarkedTileWinsOverCopiesOfItsRoom()
	{
		// A house: the landing room, with a room built alike on either side and one on the floor below.
		int room = chunk(1928, 7040, 2);
		int[][][] chunks = new int[Constants.MAX_Z][Constants.SCENE_SIZE / 8][Constants.SCENE_SIZE / 8];
		chunks[PLANE][0][0] = room;
		chunks[PLANE][1][0] = chunk(1944, 7040, 2);
		chunks[PLANE][2][0] = room;
		chunks[0][0][0] = room;
		when(worldView.isInstance()).thenReturn(true);
		when(worldView.getInstanceTemplateChunks()).thenReturn(chunks);
		when(worldView.contains(any(WorldPoint.class))).thenReturn(true);
		flatGround();
		Player player = client.getLocalPlayer();
		when(player.getWorldLocation()).thenReturn(new WorldPoint(BASE_X + 12, BASE_Y + 4, PLANE));
		LocalPoint standing = new LocalPoint(12 * 128 + 64, 4 * 128 + 64, worldView);
		when(player.getLocalLocation()).thenReturn(standing);
		routes = new Routes(client, null, Fixtures.configManager(), new Gson(), null, json -> { }, a -> { },
			Runnable::run, Runnable::run);
		routes.getBook().record(List.of(new ClickKey(ClickKey.Kind.TAB, 1, "Cast", null)), null, null,
			new com.theholywaffle.prehover.route.Tile(1948, 7044, 2), 3).setName("Teleport to House");

		// The room to the west; its copy to the east is nearer.
		walkHere(2, 3);
		LocalPoint marked = worldView.getSelectedSceneTile().getLocalLocation();
		routes.menuOpened();
		assertEquals("<col=00ffff>Tile</col><col=a0a0a0> (via Teleport to House)", target(created.get(0)));
		click(created.get(0));

		Target t = routes.getBook().getTargets().get(0);
		List<InScene> found = routes.find(t);
		assertEquals(1, found.size());
		assertEquals(marked, found.get(0).getLocation());
		int[][] corners = t.getObjects().get(0).getPoints();
		assertEquals(4, corners.length);
		for (int[] c : corners)
		{
			assertEquals(marked.getX() - standing.getX(), c[0], 64);
			assertEquals(marked.getY() - standing.getY(), c[1], 64);
		}
	}
}
