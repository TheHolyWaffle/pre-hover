package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.inject.Guice;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Tile;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.WorldView;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.ScriptPostFired;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.input.KeyManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.overlay.OverlayManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ScriptedMenuPredictionTest
{
	private final Client client = mock(Client.class);
	private final ConfigManager configManager = Fixtures.configManager();
	private final Gson gson = new Gson();

	@Test
	public void nexusHotkeyShowsWeissBeforeTheNextGameTick()
	{
		assertPreArrivalPrediction(33410, InterfaceID.TelenexusTeleport.KEY_LISTENERS, Routes.NEXUS_CREATE_ROW,
			"Weiss", true);
	}

	@Test
	public void jewelleryBoxHotkeyUsesThePairedCaption()
	{
		assertPreArrivalPrediction(ObjectID.POH_JEWELLERY_BOX_3, InterfaceID.PohJewelleryBox.UNIVERSE,
			Routes.JEWELLERY_BOX_CREATE_BUTTON, "Castle Wars", true);
	}

	@Test
	public void scrollMenuHotkeyUsesTheResumedWidgetAsTheCaption()
	{
		assertPreArrivalPrediction(ObjectID.POH_SPIRIT_RING, InterfaceID.MenuNew.TEXT, Routes.MENU_NEW_CREATE_ENTRY,
			"Farming Guild", false);
	}

	private void assertPreArrivalPrediction(int objectId, int component, int buildScript, String destination, boolean paired)
	{
		int group = WidgetUtil.componentToInterface(component);
		seedRoute(objectId, group, destination);
		PreHoverPlugin plugin = startPlugin();
		EventBus events = new EventBus(error -> { throw new AssertionError(error); });
		events.register(plugin);
		try
		{
			events.post(openMenu(objectId));
			WidgetLoaded opened = new WidgetLoaded();
			opened.setGroupId(group);
			events.post(opened);
			events.post(buildRow(component, buildScript, destination, paired));
			assertTrue(plugin.predict().isEmpty());

			// A custom hotkey consumed the keypress and selected the row. The next game tick has yet to run.
			events.post(Fixtures.resumeScript(component, 2));
			List<Prediction> predictions = plugin.predict();
			assertEquals(1, predictions.size());
			assertEquals("Arrival target", predictions.get(0).getTarget().getName());
			assertFalse(predictions.get(0).isLive());
		}
		finally
		{
			events.unregister(plugin);
			plugin.shutDown();
		}
	}

	private void seedRoute(int objectId, int group, String destination)
	{
		Tile from = new Tile(1943, 7059, 2);
		Tile landing = new Tile(2847, 3941, 0);
		ClickKey open = new ClickKey(ClickKey.Kind.OBJECT, objectId, "Teleport Menu", from);
		ClickKey pick = new ClickKey(ClickKey.Kind.PICK, group, destination, null);
		RouteBook book = new RouteBook();
		Destination saved = book.record(List.of(open, pick), null, from, landing, 1);
		book.addManual(saved, "Arrival target", List.of(new ObjectSnapshot(ObjectID.FARMING_HERB_PATCH_1, landing,
			landing, new int[][]{{-28, 100, 0}, {28, 100, 0}, {28, 150, -100}, {-28, 150, -100}})));
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY)).thenReturn(gson.toJson(book));
	}

	private PreHoverPlugin startPlugin()
	{
		WorldView view = Fixtures.worldView(client, 1900, 7000, 2);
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
			binder.bind(PreHoverConfig.class).toProvider(() -> mock(PreHoverConfig.class));
			binder.bind(OverlayManager.class).toProvider(() -> mock(OverlayManager.class));
			binder.bind(PreHoverOverlay.class).toProvider(() -> mock(PreHoverOverlay.class));
			binder.bind(ChatMessageManager.class).toProvider(() -> mock(ChatMessageManager.class));
			binder.bind(ClientToolbar.class).toProvider(() -> mock(ClientToolbar.class));
			binder.bind(ClientThread.class).toProvider(() -> mock(ClientThread.class));
			binder.bind(ScheduledExecutorService.class).toProvider(Fixtures::executor);
			binder.bind(KeyManager.class).toProvider(() -> mock(KeyManager.class));
			binder.bind(ItemManager.class).toProvider(() -> mock(ItemManager.class));
			binder.bind(SpriteManager.class).toProvider(() -> mock(SpriteManager.class));
			binder.bind(ColorPickerManager.class).toProvider(() -> mock(ColorPickerManager.class));
			binder.bind(ReadySounds.class).toProvider(() -> mock(ReadySounds.class));
		}).injectMembers(plugin);
		plugin.startUp();
		return plugin;
	}

	private static MenuOptionClicked openMenu(int objectId)
	{
		MenuEntry click = mock(MenuEntry.class);
		when(click.getType()).thenReturn(MenuAction.GAME_OBJECT_SECOND_OPTION);
		when(click.getIdentifier()).thenReturn(objectId);
		when(click.getOption()).thenReturn("Teleport Menu");
		when(click.getTarget()).thenReturn("Teleport object");
		when(click.getParam0()).thenReturn(43);
		when(click.getParam1()).thenReturn(59);
		return new MenuOptionClicked(click);
	}

	private ScriptPostFired buildRow(int component, int buildScript, String destination, boolean paired)
	{
		Widget parent = mock(Widget.class);
		Widget caption = mock(Widget.class);
		Widget resume = paired ? mock(Widget.class) : caption;
		when(client.getWidget(component)).thenReturn(parent);
		when(parent.getChild(2)).thenReturn(resume);
		when(client.getScriptActiveWidget()).thenReturn(caption);
		when(client.getScriptDotWidget()).thenReturn(resume);
		when(caption.getText()).thenReturn("<col=ffffff>Ctrl+3 W</col> : " + destination);
		return new ScriptPostFired(buildScript);
	}

}
