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
		description = "Color of the pre-hover marker drawn while transitioning",
		position = 0
	)
	default Color highlightColor()
	{
		return new Color(0, 255, 255, 160);
	}

	@ConfigItem(
		keyName = "aimTiming",
		name = "Aim for",
		description = "After a short move like a ladder, the camera slides for about a second. Fast click: where"
			+ " the object is if you click right away. After camera settles: where it ends up.",
		position = 1
	)
	default AimTiming aimTiming()
	{
		return AimTiming.FAST_CLICK;
	}
}
