package com.theholywaffle.prehover;

import com.google.inject.Provides;
import javax.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.overlay.OverlayManager;

@Slf4j
@PluginDescriptor(
	name = "Pre-Hover",
	description = "Highlights chosen objects during teleports and loading transitions",
	tags = {"teleport", "highlight", "loading", "transition", "hover"}
)
public class PreHoverPlugin extends Plugin
{
	@Inject
	private Client client;

	@Inject
	private PreHoverConfig config;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private PreHoverOverlay overlay;

	@Override
	protected void startUp()
	{
		overlayManager.add(overlay);
	}

	@Override
	protected void shutDown()
	{
		overlayManager.remove(overlay);
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		log.debug("Game state: {}", event.getGameState());
	}

	@Provides
	PreHoverConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(PreHoverConfig.class);
	}
}
