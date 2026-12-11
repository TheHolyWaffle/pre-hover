package com.theholywaffle.prehover;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(PreHoverConfig.GROUP)
public interface PreHoverConfig extends Config
{
	String GROUP = "pre-hover";

	@Alpha
	@ConfigItem(
		keyName = "highlightColor",
		name = "Highlight color",
		description = "Color of the pre-hover marker drawn while transitioning. Objects can override it in the side"
			+ " panel.",
		position = 0
	)
	default Color highlightColor()
	{
		return new Color(0, 255, 255, 160);
	}

	@ConfigItem(
		keyName = "showLabels",
		name = "Show labels",
		description = "Show the object's name next to its highlight. Objects can override it in the side panel.",
		position = 1
	)
	default boolean showLabels()
	{
		return true;
	}

	@ConfigItem(
		keyName = "labelColor",
		name = "Label color",
		description = "Color of the object names. Objects can override it in the side panel.",
		position = 2
	)
	default Color labelColor()
	{
		return Color.WHITE;
	}

	@ConfigItem(
		keyName = "labelPosition",
		name = "Label position",
		description = "Where the object's name is drawn relative to its highlight. Objects can override it in the"
			+ " side panel.",
		position = 3
	)
	default LabelPosition labelPosition()
	{
		return LabelPosition.CENTER;
	}

	@ConfigItem(
		keyName = "aimTiming",
		name = "Aim for",
		description = "After a short move like a ladder, the camera slides for about a second. Fast click: where"
			+ " the object is if you click right away. After camera settles: where it ends up.",
		position = 4
	)
	default AimTiming aimTiming()
	{
		return AimTiming.FAST_CLICK;
	}

	@Units(Units.MILLISECONDS)
	@Range(max = 5000)
	@ConfigItem(
		keyName = "showAfterArrival",
		name = "Show after arrival",
		description = "How long to keep the highlight once you've arrived and the scene is visible. 0 hides it as"
			+ " soon as you can see the scene.",
		position = 5
	)
	default int showAfterArrival()
	{
		return 1800;
	}

	@ConfigItem(
		keyName = "learnTargets",
		name = "Learn targets automatically",
		description = "After the same object is the first thing you click after arriving somewhere "
			+ "3 times, show it during that transition from then on",
		position = 6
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
		position = 7
	)
	default int minArrivals()
	{
		return 1;
	}
}
