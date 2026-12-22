package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Binder;
import com.google.inject.Guice;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IterableHashTable;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.AnimationChanged;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.overlay.OverlayManager;
import static org.junit.Assert.assertEquals;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Replays a recorded profile switch through the plugin, with the config of the profile that's on in memory. */
public class ProfileSwitchTest
{
	private static final List<Class<?>> MOCKED = List.of(PreHoverConfig.class, OverlayManager.class,
		PreHoverOverlay.class, ChatMessageManager.class, ClientToolbar.class, KeyManager.class, ItemManager.class,
		SpriteManager.class, ColorPickerManager.class, ReadySounds.class);

	private final Client client = mock(Client.class);
	private final ConfigManager configManager = Fixtures.configManager();
	private final ClientThread clientThread = mock(ClientThread.class);
	private final Player player = mock(Player.class);
	private final Gson gson = new Gson();
	/** The routes of the profile that's on, as stored. */
	private String stored;
	private boolean switched;
	private int tick;
	private boolean spotAnim;

	@Test
	public void theFirstLandingAfterASwitchKeepsTheNewProfilesRoutes() throws Exception
	{
		JsonObject fixture = Fixtures.json("profile-switch.json");

		replay(fixture, fixture.getAsJsonArray("events"));

		// The landing itself was recorded, in the profile that's on.
		assertNewProfilesRoutes(fixture, 1);
	}

	/** RuneLite posts every setting that differs between the two before it says the profile switched. */
	@Test
	public void aLandingBeforeRuneLiteSaysTheProfileSwitchedKeepsTheNewProfilesRoutes() throws Exception
	{
		JsonObject fixture = Fixtures.json("profile-switch.json");
		JsonArray late = new JsonArray();
		JsonObject changed = null;
		for (JsonElement e : fixture.getAsJsonArray("events"))
		{
			if (e.getAsJsonObject().get("type").getAsString().equals("profileChanged"))
			{
				changed = e.getAsJsonObject();
				JsonObject switching = new JsonObject();
				switching.addProperty("type", "profileSwitching");
				late.add(switching);
				continue;
			}
			late.add(e);
		}
		late.add(changed);

		replay(fixture, late);

		assertNewProfilesRoutes(fixture, 0);
	}

	private void assertNewProfilesRoutes(JsonObject fixture, int landings)
	{
		RouteBook after = RouteBook.fromJson(gson, fixture.get("after").toString());
		RouteBook now = RouteBook.fromJson(gson, stored);
		assertEquals(names(after), names(now));
		assertEquals(after.getTargets().stream().map(Target::getName).collect(Collectors.toList()),
			now.getTargets().stream().map(Target::getName).collect(Collectors.toList()));
		assertEquals(arrivals(after) + landings, arrivals(now));
	}

	private void replay(JsonObject fixture, JsonArray events)
	{
		stored = fixture.get("before").toString();
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenAnswer(i -> stored);
		doAnswer(i -> stored = i.getArgument(2)).when(configManager)
			.setConfiguration(eq(PreHoverConfig.GROUP), eq(Routes.CONFIG_KEY), anyString());
		doAnswer(i ->
		{
			i.getArgument(0, Runnable.class).run();
			return null;
		}).when(clientThread).invoke(any(Runnable.class));
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getLocalPlayer()).thenReturn(player);
		replay(events, fixture.get("after").toString());
	}

	/** RuneLite puts the new profile's settings in place. */
	private void switchTo(String after)
	{
		if (!switched)
		{
			switched = true;
			stored = after;
			ConfigProfile profile = mock(ConfigProfile.class);
			when(profile.getId()).thenReturn(2L);
			when(configManager.getProfile()).thenReturn(profile);
		}
	}

	private void replay(JsonArray recorded, String after)
	{
		JsonArray first = recorded.get(0).getAsJsonObject().getAsJsonArray("world");
		standOn(first);
		PreHoverPlugin plugin = startPlugin();
		EventBus events = new EventBus(error -> { throw new AssertionError(error); });
		events.register(plugin);
		try
		{
			for (JsonElement e : recorded)
			{
				post(events, e.getAsJsonObject(), after);
			}
		}
		finally
		{
			events.unregister(plugin);
			plugin.shutDown();
		}
	}

	private void post(EventBus events, JsonObject e, String after)
	{
		switch (e.get("type").getAsString())
		{
			case "tick":
				tick = e.get("tick").getAsInt();
				when(client.getTickCount()).thenReturn(tick);
				standOn(e.getAsJsonArray("world"));
				events.post(new GameTick());
				break;
			case "profileSwitching":
				switchTo(after);
				break;
			case "profileChanged":
				switchTo(after);
				events.post(new ProfileChanged());
				break;
			case "click":
				when(client.getTickCount()).thenReturn(e.get("tick").getAsInt());
				events.post(click(e));
				break;
			case "spotAnim":
				spotAnim = e.getAsJsonArray("ids").size() > 0;
				break;
			case "anim":
				playing(events, e.get("id").getAsInt());
				break;
			case "loading":
				GameStateChanged loading = new GameStateChanged();
				loading.setGameState(GameState.LOADING);
				events.post(loading);
				break;
			default:
				throw new IllegalArgumentException(e.toString());
		}
	}

	private void playing(EventBus events, int animation)
	{
		@SuppressWarnings("unchecked")
		IterableHashTable<ActorSpotAnim> spotAnims = mock(IterableHashTable.class);
		when(spotAnims.iterator()).thenAnswer(i -> spotAnim ? List.of(mock(ActorSpotAnim.class)).iterator()
			: Collections.emptyIterator());
		when(player.getSpotAnims()).thenReturn(spotAnims);
		when(player.getAnimation()).thenReturn(animation);
		AnimationChanged changed = new AnimationChanged();
		changed.setActor(player);
		events.post(changed);
	}

	private void standOn(JsonArray world)
	{
		WorldPoint at = new WorldPoint(world.get(0).getAsInt(), world.get(1).getAsInt(), world.get(2).getAsInt());
		LocalPoint local = LocalPoint.fromWorld(
			Fixtures.worldView(client, at.getX() - 50, at.getY() - 50, at.getPlane()), at);
		when(player.getWorldLocation()).thenReturn(at);
		when(player.getLocalLocation()).thenReturn(local);
	}

	private static MenuOptionClicked click(JsonObject e)
	{
		MenuEntry click = mock(MenuEntry.class);
		when(click.getType()).thenReturn(MenuAction.valueOf(e.get("action").getAsString()));
		when(click.getIdentifier()).thenReturn(e.get("id").getAsInt());
		when(click.getItemId()).thenReturn(e.get("itemId").getAsInt());
		when(click.getOption()).thenReturn(e.get("option").getAsString());
		when(click.getTarget()).thenReturn(e.get("target").getAsString());
		when(click.getParam0()).thenReturn(e.get("param0").getAsInt());
		when(click.getParam1()).thenReturn(e.get("param1").getAsInt());
		return new MenuOptionClicked(click);
	}

	private PreHoverPlugin startPlugin()
	{
		PreHoverPlugin plugin = new PreHoverPlugin();
		Guice.createInjector(binder ->
		{
			binder.bind(Client.class).toProvider(() -> client);
			binder.bind(ConfigManager.class).toProvider(() -> configManager);
			binder.bind(ClientThread.class).toProvider(() -> clientThread);
			binder.bind(Gson.class).toInstance(gson);
			MOCKED.forEach(type -> bindMock(binder, type));
		}).injectMembers(plugin);
		plugin.startUp();
		return plugin;
	}

	private static <T> void bindMock(Binder binder, Class<T> type)
	{
		binder.bind(type).toProvider(() -> mock(type));
	}

	private static List<String> names(RouteBook book)
	{
		return book.getDestinations().stream().map(d -> d.getName()).collect(Collectors.toList());
	}

	private static int arrivals(RouteBook book)
	{
		return book.getDestinations().stream().mapToInt(d -> d.arrivals()).sum();
	}
}
