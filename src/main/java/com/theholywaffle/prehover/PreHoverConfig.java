package com.theholywaffle.prehover;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;
import net.runelite.client.config.Units;

@ConfigGroup(PreHoverConfig.GROUP)
public interface PreHoverConfig extends Config
{
	String GROUP = "pre-hover";
	String GUIDE_KEY = "showGuide";
	String PLAY_SOUND_KEY = "playSound";
	String SOUND_KEY = "sound";
	String SOUND_VOLUME_KEY = "soundVolume";

	@ConfigSection(
		name = "Sound",
		description = "A sound as a highlight starts to glow, once a click on it would work",
		position = 10
	)
	String SOUND_SECTION = "soundSection";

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

	@Units(Units.MILLISECONDS)
	@Range(max = 5000)
	@ConfigItem(
		keyName = "showAfterArrival",
		name = "Show after arrival",
		description = "How long to keep the highlight once you've arrived and the scene is visible. 0 hides it as"
			+ " soon as you can see the scene.",
		position = 4
	)
	default int showAfterArrival()
	{
		return 1800;
	}

	@ConfigItem(
		keyName = "countdown",
		name = "Countdown",
		description = "Count down to when clicks start to work: an outline that closes in on the highlight over the"
			+ " last 3 ticks, the ticks left next to its name, or the number first and then the outline. Shows once a"
			+ " way of travelling has been timed twice.",
		position = 5
	)
	default CountdownStyle countdown()
	{
		return CountdownStyle.OFF;
	}

	@ConfigItem(
		keyName = "learning",
		name = "Learn targets",
		description = "When the same object is the first thing you click after arriving somewhere 3 times, suggest it"
			+ " in the side panel, or show it during that transition from then on",
		position = 6
	)
	default LearnMode learning()
	{
		return LearnMode.SUGGEST;
	}

	@ConfigItem(
		keyName = "suggestInChat",
		name = "Suggestions in chat",
		description = "Say in chat when an object is suggested, while you're at it",
		position = 7
	)
	default boolean suggestInChat()
	{
		return true;
	}

	@Range(min = 1, max = 20)
	@ConfigItem(
		keyName = "minArrivals",
		name = "Arrivals before predicting",
		description = "How many times a click must have led to the same place before Pre-Hover predicts it",
		position = 8
	)
	default int minArrivals()
	{
		return 1;
	}

	@ConfigItem(
		keyName = GUIDE_KEY,
		name = "Show getting started",
		description = "Show a short guide at the top of the side panel",
		position = 9
	)
	default boolean showGuide()
	{
		return true;
	}

	@ConfigItem(
		keyName = PLAY_SOUND_KEY,
		name = "Play a sound",
		description = "Play a sound as a highlight starts to glow, once a click on it would work. Needs 'Show after"
			+ " arrival' above 0. Objects can override it in the side panel.",
		position = 11,
		section = SOUND_SECTION
	)
	default boolean playSound()
	{
		return false;
	}

	@ConfigItem(
		keyName = SOUND_KEY,
		name = "Sound",
		description = "Which sound. Chimes come with the plugin, the rest are the game's own. Custom asks for a WAV"
			+ " file of your own; pick Custom again to change it. Objects can override it in the side panel.",
		position = 12,
		section = SOUND_SECTION
	)
	default ReadySound sound()
	{
		return ReadySound.DEFAULT;
	}

	@Units(Units.PERCENT)
	@Range(max = 100)
	@ConfigItem(
		keyName = SOUND_VOLUME_KEY,
		name = "Volume",
		description = "How loud the sound plays. The game's own sound effect volume doesn't apply.",
		position = 13,
		section = SOUND_SECTION
	)
	default int soundVolume()
	{
		return 50;
	}
}
