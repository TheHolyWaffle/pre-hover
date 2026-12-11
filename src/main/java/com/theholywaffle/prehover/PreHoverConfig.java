package com.theholywaffle.prehover;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;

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
		keyName = "showCrosshair",
		name = "Show crosshair",
		description = "Mark the single best spot to click inside each highlight",
		position = 1
	)
	default boolean showCrosshair()
	{
		return false;
	}

	@ConfigItem(
		keyName = "labelColor",
		name = "Label color",
		description = "Color of the object names shown when more than one object is highlighted",
		position = 2
	)
	default Color labelColor()
	{
		return Color.WHITE;
	}

	@ConfigItem(
		keyName = "aimTiming",
		name = "Aim for",
		description = "After a short move like a ladder, the camera slides for about a second. Fast click: where"
			+ " the object is if you click right away. After camera settles: where it ends up.",
		position = 3
	)
	default AimTiming aimTiming()
	{
		return AimTiming.FAST_CLICK;
	}

	@ConfigItem(
		keyName = "learnTargets",
		name = "Learn targets automatically",
		description = "After the same object is the first thing you click after arriving somewhere "
			+ "3 times, show it during that transition from then on",
		position = 4
	)
	default boolean learnTargets()
	{
		return true;
	}

	@Range(min = 1, max = 20)
	@ConfigItem(
		keyName = "minArrivals",
		name = "Arrivals before predicting",
		description = "How many times a click must have led to the same place before Pre-Hover predicts it",
		position = 5
	)
	default int minArrivals()
	{
		return 1;
	}
}
