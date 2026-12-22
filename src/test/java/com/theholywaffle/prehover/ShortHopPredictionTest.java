package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.inject.Guice;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.FreeTicks;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Style;
import com.theholywaffle.prehover.route.Tile;
import java.awt.Rectangle;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Constants;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.IterableHashTable;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.overlay.OverlayManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Crossing a boulder whose target is already on screen: the live clickbox from the click on, not a predicted one. */
public class ShortHopPredictionTest
{
	private static final int BASE_X = 2800;
	private static final int BASE_Y = 3888;
	private static final int BOULDER = 33312;
	private static final int FIRE = 3769;
	private static final Tile WEST = new Tile(2850, 3936, 0);
	private static final Tile EAST = new Tile(2852, 3936, 0);
	private static final Tile FIRE_TILE = new Tile(2856, 3935, 0);

	private final Client client = mock(Client.class);
	private final ConfigManager configManager = mock(ConfigManager.class);
	private final Gson gson = new Gson();
	private final PreHoverConfig config = mock(PreHoverConfig.class);
	private final ReadySounds sounds = mock(ReadySounds.class);

	private final Rectangle live = new Rectangle(441, 215, 39, 53);
	private final Player player = mock(Player.class);
	private final ClientThread clientThread = mock(ClientThread.class);
	private WorldView view;
	private PreHoverPlugin plugin;
	private EventBus events;

	@Before
	public void setUp()
	{
		view = Fixtures.worldView(client, BASE_X, BASE_Y, 0);
		Scene scene = mock(Scene.class);
		net.runelite.api.Tile[][][] tiles = new net.runelite.api.Tile[Constants.MAX_Z][Constants.SCENE_SIZE][Constants.SCENE_SIZE];
		when(scene.getTiles()).thenReturn(tiles);
		when(view.getScene()).thenReturn(scene);
		GameObject fire = mock(GameObject.class);
		when(fire.getId()).thenReturn(FIRE);
		when(fire.getClickbox()).thenReturn(live);
		LocalPoint fireAt = LocalPoint.fromScene(FIRE_TILE.getX() - BASE_X, FIRE_TILE.getY() - BASE_Y, view);
		when(fire.getLocalLocation()).thenReturn(fireAt);
		net.runelite.api.Tile tile = mock(net.runelite.api.Tile.class);
		when(tile.getGameObjects()).thenReturn(new GameObject[]{fire});
		tiles[0][FIRE_TILE.getX() - BASE_X][FIRE_TILE.getY() - BASE_Y] = tile;
		int[][] flags = new int[Constants.SCENE_SIZE][Constants.SCENE_SIZE];
		flags[2851 - BASE_X][3936 - BASE_Y] = CollisionDataFlag.BLOCK_MOVEMENT_OBJECT;
		CollisionData collision = mock(CollisionData.class);
		when(collision.getFlags()).thenReturn(flags);
		when(view.getCollisionMaps()).thenReturn(new CollisionData[]{collision, null, null, null});

		ClickKey cross = new ClickKey(ClickKey.Kind.OBJECT, BOULDER, "Cross", new Tile(2851, 3936, 0));
		RouteBook book = new RouteBook();
		Destination east = book.record(List.of(cross), null, WEST, EAST, 0, 0, true);
		book.addManual(east, "Fire", List.of(new ObjectSnapshot(FIRE, FIRE_TILE)));
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(gson.toJson(book));

		when(client.getLocalPlayer()).thenReturn(player);
		standAt(WEST, 0);
		plugin = startPlugin();
		events = new EventBus(error -> { throw new AssertionError(error); });
		events.register(plugin);
	}

	@After
	public void tearDown()
	{
		events.unregister(plugin);
		plugin.shutDown();
	}

	@Test
	public void aHopDrawsTheTargetsLiveClickboxBeforeLanding()
	{
		events.post(crossClick());
		List<Prediction> predictions = plugin.predict();
		assertEquals(1, predictions.size());
		assertTrue(predictions.get(0).isLive());
		assertEquals(live, predictions.get(0).getClickbox());
	}

	@Test
	public void theMarkerStaysWhileThePlayerIsStillHopping()
	{
		tick(1);
		events.post(crossClick());
		standAt(EAST, -Perspective.LOCAL_TILE_SIZE);
		tick(2);
		// "Show after arrival" is 0, yet the hop is still drawn between the tiles.
		assertEquals(1, plugin.predict().size());

		standAt(EAST, 0);
		tick(3);
		assertTrue(plugin.predict().isEmpty());
	}

	@Test
	public void theMarkerWaitsForQueuedHopsButNotForWalkingOff()
	{
		tick(1);
		events.post(crossClick());
		standAt(EAST, -2 * Perspective.LOCAL_TILE_SIZE);
		tick(2);
		// Hops clicked in quick succession play one after another, well after their ticks.
		for (int t = 3; t <= 8; t++)
		{
			tick(t);
		}
		assertEquals(1, plugin.predict().size());

		standAt(new Tile(EAST.getX(), EAST.getY() + 1, 0), -Perspective.LOCAL_TILE_SIZE);
		tick(9);
		assertTrue(plugin.predict().isEmpty());
	}

	@Test
	public void aCrossingThatMovesThePlayerOnForTicksIsAimedAheadNotDrawnLive()
	{
		// As a tightrope: its first long step comes a tick after the click, then it walks the player on for ticks.
		restartWith(1, 6);

		events.post(crossClick());
		assertTrue(plugin.predict().stream().noneMatch(Prediction::isLive));
	}

	@Test
	public void aCrossingShowsTheLiveBoxOnceLanded()
	{
		when(config.showAfterArrival()).thenReturn(5000);
		restartWith(1, 6);
		tick(1);
		events.post(crossClick());
		standAt(EAST, -2 * Perspective.LOCAL_TILE_SIZE);
		tick(2);
		tick(3);
		standAt(EAST, 0);
		tick(4);
		tick(5);
		List<Prediction> landed = plugin.predict();
		assertEquals(1, landed.size());
		assertTrue(landed.get(0).isLive());
		assertEquals(live, landed.get(0).getClickbox());
	}

	@Test
	public void onceClicksWorkTheWholeLiveClickboxGlowsWhileThePlayerIsStillDrawnOnTheWay()
	{
		// As off a tightrope: the game takes clicks as the last step lands, the player still drawn sliding on.
		when(config.showAfterArrival()).thenReturn(5000);
		restartWith(1, 6);
		tick(1);
		events.post(crossClick());
		standAt(EAST, -2 * Perspective.LOCAL_TILE_SIZE);
		tick(2);
		assertTrue(plugin.predict().stream().noneMatch(Prediction::isClickable));

		tick(3);
		List<Prediction> free = plugin.predict();
		assertEquals(1, free.size());
		assertTrue(free.get(0).isLive());
		assertEquals(live, free.get(0).getClickbox());
		assertTrue(free.get(0).isClickable());
	}

	@Test
	public void aLadderGlowsFromItsChangeOfPlane()
	{
		// A climb whose animation plays on past its change of plane: the game takes clicks from that tick.
		when(config.showAfterArrival()).thenReturn(5000);
		Tile upstairs = new Tile(EAST.getX(), EAST.getY(), 1);
		restartWith(1, 0, upstairs);
		tick(1);
		events.post(crossClick());
		standAt(upstairs, 0);
		tick(2);
		List<Prediction> climbed = plugin.predict();
		assertEquals(1, climbed.size());
		assertTrue(climbed.get(0).isClickable());
		tick(3);
		assertTrue(plugin.predict().get(0).isClickable());
	}

	@Test
	public void theSoundPlaysOnceAsTheHighlightStartsToGlow()
	{
		soundOn();
		Tile upstairs = new Tile(EAST.getX(), EAST.getY(), 1);
		restartWith(1, 0, upstairs);
		tick(1);
		events.post(crossClick());
		plugin.predict();
		verify(sounds, never()).play(any(), anyInt());

		standAt(upstairs, 0);
		tick(2);
		assertTrue(plugin.predict().get(0).isClickable());
		plugin.predict();
		tick(3);
		plugin.predict();
		verify(sounds, times(1)).play(ReadySound.CHIME_2, 40);
	}

	@Test
	public void aTargetCanTurnItsSoundOffOrPickItsOwn()
	{
		soundOn();
		Tile upstairs = new Tile(EAST.getX(), EAST.getY(), 1);
		restartWith(1, 0, upstairs, style -> style.setPlaySound(false));
		tick(1);
		events.post(crossClick());
		standAt(upstairs, 0);
		tick(2);
		assertTrue(plugin.predict().get(0).isClickable());
		verify(sounds, never()).play(any(), anyInt());

		when(config.playSound()).thenReturn(false);
		standAt(WEST, 0);
		restartWith(1, 0, upstairs, style ->
		{
			style.setPlaySound(true);
			style.setSound(ReadySound.BOOP);
		});
		tick(4);
		events.post(crossClick());
		standAt(upstairs, 0);
		tick(5);
		assertTrue(plugin.predict().get(0).isClickable());
		verify(sounds).play(ReadySound.BOOP, 40);
	}

	@Test
	public void aCrossingWhoseMovementWasNeverMeasuredIsAimedAhead()
	{
		// Learned before the movement was measured, or stored by a version that didn't keep it: maybe a tightrope.
		restartWith(0, null);
		events.post(crossClick());
		assertTrue(plugin.predict().stream().noneMatch(Prediction::isLive));
	}

	@Test
	public void theMarkerStaysUntilTheTransitionHasLanded()
	{
		tick(1);
		events.post(crossClick());
		standAt(EAST, 0);
		// A drop off a roof: on the landing tile, drawn there, while its animation still plays.
		playing(2588);
		tick(2);
		tick(3);
		assertEquals(1, plugin.predict().size());

		playing(-1);
		tick(4);
		tick(5);
		assertTrue(plugin.predict().isEmpty());
	}

	/** Restarts the plugin with the boulder's route learned as taking {@code tailTicks} and {@code moveTicks}. */
	private void restartWith(int tailTicks, Integer moveTicks)
	{
		restartWith(tailTicks, moveTicks, EAST);
	}

	/** As {@link #restartWith(int, Integer)}, the route landing on {@code landing}. */
	private void restartWith(int tailTicks, Integer moveTicks, Tile landing)
	{
		restartWith(tailTicks, moveTicks, landing, style -> { });
	}

	/** As {@link #restartWith(int, Integer, Tile)}, the target's style set by {@code style}. */
	private void restartWith(int tailTicks, Integer moveTicks, Tile landing, Consumer<Style> style)
	{
		restartWith(tailTicks, moveTicks, landing, style, null);
	}

	private void restartWith(int tailTicks, Integer moveTicks, Tile landing, Consumer<Style> style, FreeTicks free)
	{
		RouteBook book = new RouteBook();
		ClickKey rope = new ClickKey(ClickKey.Kind.OBJECT, BOULDER, "Cross", new Tile(2851, 3936, 0));
		Destination far = book.record(List.of(rope), null, WEST, landing, tailTicks, moveTicks, true);
		style.accept(book.addManual(far, "Fire", List.of(new ObjectSnapshot(FIRE, FIRE_TILE))).getStyle());
		far.getTriggers().values().forEach(stats -> stats.setFreeTicks(free));
		restartWith(book);
	}

	private void restartWith(RouteBook book)
	{
		String json = gson.toJson(book);
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(json);
		events.unregister(plugin);
		plugin.shutDown();
		plugin = startPlugin();
		events.register(plugin);
	}

	private AnimationChanged animationChanged()
	{
		AnimationChanged e = new AnimationChanged();
		e.setActor(player);
		return e;
	}

	/** Highlights kept after arrival, glowing once clickable, with Chime 2 at 40% as the settings' sound. */
	private void soundOn()
	{
		when(config.showAfterArrival()).thenReturn(5000);
		when(config.playSound()).thenReturn(true);
		when(config.sound()).thenReturn(ReadySound.CHIME_2);
		when(config.soundVolume()).thenReturn(40);
	}

	/** On {@code tile}, drawn {@code behind} local units west of it. */
	private void standAt(Tile tile, int behind)
	{
		WorldPoint world = new WorldPoint(tile.getX(), tile.getY(), tile.getPlane());
		LocalPoint centre = LocalPoint.fromScene(tile.getX() - BASE_X, tile.getY() - BASE_Y, view);
		LocalPoint drawn = new LocalPoint(centre.getX() + behind, centre.getY(), view);
		when(player.getWorldLocation()).thenReturn(world);
		when(player.getLocalLocation()).thenReturn(drawn);
	}

	private void tick(int tick)
	{
		when(client.getTickCount()).thenReturn(tick);
		events.post(new GameTick());
	}

	private static MenuOptionClicked crossClick()
	{
		MenuEntry click = mock(MenuEntry.class);
		when(click.getType()).thenReturn(MenuAction.GAME_OBJECT_FIRST_OPTION);
		when(click.getIdentifier()).thenReturn(BOULDER);
		when(click.getOption()).thenReturn("Cross");
		when(click.getTarget()).thenReturn("Little boulder");
		when(click.getParam0()).thenReturn(2851 - BASE_X);
		when(click.getParam1()).thenReturn(3936 - BASE_Y);
		return new MenuOptionClicked(click);
	}

	private PreHoverPlugin startPlugin()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getCameraFpPitch()).thenReturn(0.7f);
		when(client.getScale()).thenReturn(512);
		when(client.getViewportWidth()).thenReturn(800);
		when(client.getViewportHeight()).thenReturn(600);
		PreHoverPlugin plugin = new PreHoverPlugin();
		Guice.createInjector(binder ->
		{
			binder.bind(Client.class).toProvider(() -> client);
			binder.bind(ConfigManager.class).toProvider(() -> configManager);
			binder.bind(Gson.class).toInstance(gson);
			binder.bind(PreHoverConfig.class).toInstance(config);
			binder.bind(OverlayManager.class).toProvider(() -> mock(OverlayManager.class));
			binder.bind(PreHoverOverlay.class).toProvider(() -> mock(PreHoverOverlay.class));
			binder.bind(ChatMessageManager.class).toProvider(() -> mock(ChatMessageManager.class));
			binder.bind(ClientToolbar.class).toProvider(() -> mock(ClientToolbar.class));
			binder.bind(ClientThread.class).toProvider(() -> clientThread);
			binder.bind(KeyManager.class).toProvider(() -> mock(KeyManager.class));
			binder.bind(ItemManager.class).toProvider(() -> mock(ItemManager.class));
			binder.bind(SpriteManager.class).toProvider(() -> mock(SpriteManager.class));
			binder.bind(ColorPickerManager.class).toProvider(() -> mock(ColorPickerManager.class));
			binder.bind(ReadySounds.class).toInstance(sounds);
		}).injectMembers(plugin);
		plugin.startUp();
		return plugin;
	}

	@Test
	public void theCountdownIsOnByDefaultAndCanBeTurnedOff()
	{
		assertEquals(CountdownStyle.OUTLINE_AND_NUMBER, mock(PreHoverConfig.class, CALLS_REAL_METHODS).countdown());

		when(config.countdown()).thenReturn(CountdownStyle.OFF);
		restartWithCountdown();
		tick(1);
		clickBefore(2);
		assertNull(plugin.countdown());
		tick(2);
		assertNull(plugin.countdown());
	}

	@Test
	public void theCountdownRunsFromTheClickUntilTheGameTakesClicks()
	{
		when(config.countdown()).thenReturn(CountdownStyle.OUTLINE);
		when(config.showAfterArrival()).thenReturn(5000);
		restartWithCountdown();
		tick(1);
		assertNull(plugin.countdown());
		clickBefore(2);
		// Clicks work 6 ticks after the one before the click.
		assertEquals(6, plugin.countdown().getTicks());
		tick(2);
		assertEquals(5, plugin.countdown().getTicks());

		// Over the boulder a tick later than usual: the count waits for it, then for the game, 4 ticks on.
		tick(3);
		assertEquals(5, plugin.countdown().getTicks());
		standAt(EAST, -2 * Perspective.LOCAL_TILE_SIZE);
		tick(4);
		assertEquals(4, plugin.countdown().getTicks());

		// The game took clicks sooner than ever: no countdown past that, whatever was expected.
		standAt(EAST, 0);
		tick(5);
		tick(6);
		assertTrue(plugin.predict().get(0).isClickable());
		assertNull(plugin.countdown());
	}

	@Test
	public void clickingBackWhileHeldDoesNotCountDownToTheWayBack()
	{
		when(config.countdown()).thenReturn(CountdownStyle.OUTLINE);
		when(config.showAfterArrival()).thenReturn(5000);
		RouteBook book = new RouteBook();
		ClickKey rope = new ClickKey(ClickKey.Kind.OBJECT, BOULDER, "Cross", new Tile(2851, 3936, 0));
		for (Tile landing : List.of(EAST, WEST))
		{
			Destination side = book.record(List.of(rope), null, landing == EAST ? WEST : EAST, landing, 1, 6, true);
			book.addManual(side, "Fire", List.of(new ObjectSnapshot(FIRE, FIRE_TILE)));
			side.getTriggers().values().forEach(stats -> stats.setFreeTicks(boulderTiming()));
		}
		restartWith(book);
		tick(1);
		clickBefore(2);
		when(client.getTickCount()).thenReturn(2);
		playing(839);
		standAt(EAST, 0);
		tick(2);
		assertEquals(4, plugin.countdown().getTicks());

		// The game drops this click, and what's shown from here on is for the way back.
		clickBefore(3);
		assertNull(plugin.countdown());
		tick(3);
		assertNull(plugin.countdown());
	}

	@Test
	public void theCountdownAddsTheWalkUpAtThePaceThePlayerGoes()
	{
		when(config.countdown()).thenReturn(CountdownStyle.OUTLINE);
		restartWithCountdown();
		standAt(new Tile(WEST.getX() - 7, WEST.getY(), 0), 0);
		tick(1);
		clickBefore(2);
		assertEquals(7 + 6, plugin.countdown().getTicks());

		when(client.getVarpValue(VarPlayerID.OPTION_RUN)).thenReturn(1);
		when(client.getEnergy()).thenReturn(10_000);
		standAt(new Tile(WEST.getX() - 5, WEST.getY(), 0), 0);
		tick(2);
		assertEquals(3 + 6, plugin.countdown().getTicks());
		// Not enough to get there: no telling when the player starts to walk.
		when(client.getEnergy()).thenReturn(50);
		standAt(new Tile(WEST.getX() - 3, WEST.getY(), 0), 0);
		tick(3);
		assertNull(plugin.countdown());
	}

	@Test
	public void aJumpBeforeTheClickIsNotRunning()
	{
		when(config.countdown()).thenReturn(CountdownStyle.OUTLINE);
		restartWithCountdown();
		standAt(new Tile(WEST.getX() - 20, WEST.getY(), 0), 0);
		tick(1);
		// A teleport put the player here, with running off.
		when(client.getEnergy()).thenReturn(10_000);
		standAt(new Tile(WEST.getX() - 7, WEST.getY(), 0), 0);
		tick(2);
		clickBefore(3);
		assertEquals(7 + 6, plugin.countdown().getTicks());
	}

	@Test
	public void aTimingCountedAfterTheLandingWasStoredIsStoredToo()
	{
		tick(1);
		events.post(crossClick());
		when(client.getTickCount()).thenReturn(2);
		playing(839);
		standAt(EAST, 0);
		tick(2);
		// The next click lands it while the animation still holds the player: stored without a timing.
		clickBefore(3);
		assertFalse(stored().contains("freeTicks"));

		when(client.getTickCount()).thenReturn(4);
		playing(-1);
		tick(4);
		assertTrue(stored().contains("\"freeTicks\":{\"counts\":{"));
	}

	@Test
	public void aCountdownBeforeTheFirstGameTickStartsFromNow()
	{
		when(config.countdown()).thenReturn(CountdownStyle.OUTLINE);
		RouteBook book = new RouteBook();
		ClickKey cape = new ClickKey(ClickKey.Kind.TAB, 25362448, "Teleport", null);
		Destination guild = book.record(List.of(cape), null, null, EAST, 3);
		book.addManual(guild, "Fire", List.of(new ObjectSnapshot(FIRE, FIRE_TILE)));
		guild.getTriggers().values().forEach(stats -> stats.setFreeTicks(boulderTiming()));
		restartWith(book);
		when(client.getTickCount()).thenReturn(1);
		MenuEntry click = mock(MenuEntry.class);
		when(click.getType()).thenReturn(MenuAction.CC_OP);
		when(click.getOption()).thenReturn("Teleport");
		when(click.getTarget()).thenReturn("");
		when(click.getParam0()).thenReturn(-1);
		when(click.getParam1()).thenReturn(25362448);
		events.post(new MenuOptionClicked(click));
		Countdown first = plugin.countdown();
		assertEquals(first.getTicks(), first.getLeft(), 0.5);
	}

	@Test
	public void switchingProfilesNeverStoresTheOldRoutesOverTheNewOnes()
	{
		tick(1);
		events.post(crossClick());
		standAt(EAST, 0);
		tick(2);
		RouteBook other = new RouteBook();
		ClickKey cape = new ClickKey(ClickKey.Kind.TAB, 25362448, "Teleport", null);
		other.record(List.of(cape), null, null, new Tile(1248, 3726, 0), 3).setName("Farming Guild");
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(other.toJson(gson));
		clearInvocations(configManager, clientThread);
		events.post(new ProfileChanged());
		ArgumentCaptor<Runnable> reload = ArgumentCaptor.forClass(Runnable.class);
		verify(clientThread, atLeastOnce()).invoke(reload.capture());
		reload.getAllValues().forEach(Runnable::run);
		// The arrival under way was the old profile's.
		tick(3);
		tick(4);
		verify(configManager, never()).setConfiguration(eq(PreHoverConfig.GROUP), eq(Routes.CONFIG_KEY), any(String.class));

		events.post(crossClick());
		standAt(WEST, 0);
		tick(5);
		tick(6);
		tick(7);
		assertTrue(stored(), stored().contains("Farming Guild"));
		assertFalse(stored(), stored().contains("Fire"));
	}

	@Test
	public void aTimingAcrossAHangIsNotCountedAgainstTheOthers()
	{
		String learned = "\"ARRIVAL\":{\"4\":2}";
		restartWithCountdown();
		tick(1);
		events.post(crossClick());
		standAt(EAST, 0);
		tick(2);
		plugin.tickMs -= 1500;
		tick(3);
		assertTrue(stored(), stored().contains(learned));

		standAt(WEST, 0);
		tick(10);
		events.post(crossClick());
		standAt(EAST, 0);
		tick(11);
		tick(12);
		assertFalse(stored(), stored().contains(learned));
	}

	/** The player starts {@code animation}, without a graphic; -1 as it ends. */
	private void playing(int animation)
	{
		@SuppressWarnings("unchecked")
		IterableHashTable<ActorSpotAnim> none = mock(IterableHashTable.class);
		when(none.iterator()).thenReturn(Collections.emptyIterator());
		when(player.getSpotAnims()).thenReturn(none);
		when(player.getAnimation()).thenReturn(animation);
		events.post(animationChanged());
	}

	/** The routes as last stored. */
	private String stored()
	{
		ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
		verify(configManager, atLeastOnce()).setConfiguration(eq(PreHoverConfig.GROUP), eq(Routes.CONFIG_KEY),
			json.capture());
		return json.getValue();
	}

	/** The boulder's route learned as taking clicks 6 ticks after the walk to it, 4 after landing. */
	private void restartWithCountdown()
	{
		restartWith(1, 6, EAST, style -> { }, boulderTiming());
	}

	private static FreeTicks boulderTiming()
	{
		FreeTicks free = new FreeTicks();
		free.setCounts(new EnumMap<>(Map.of(FreeTicks.From.START, Map.of(6, 2), FreeTicks.From.ARRIVAL, Map.of(4, 2))));
		free.setStarts(Set.of(WEST.key()));
		return free;
	}

	/** A click on the boulder between two game ticks, the next one {@code tick}. */
	private void clickBefore(int tick)
	{
		when(client.getTickCount()).thenReturn(tick);
		events.post(crossClick());
	}
}
