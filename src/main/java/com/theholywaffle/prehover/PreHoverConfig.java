package com.theholywaffle.prehover;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(PreHoverConfig.GROUP)
public interface PreHoverConfig extends Config
{
	String GROUP = "pre-hover";

	@Alpha
	@ConfigItem(
		keyName = "highlightColor",
		name = "Highlight color",
		description = "Color of the pre-hover marker drawn while transitioning"
	)
	default Color highlightColor()
	{
		return new Color(0, 255, 255, 160);
	}
}
