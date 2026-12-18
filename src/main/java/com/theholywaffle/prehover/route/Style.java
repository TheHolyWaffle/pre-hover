package com.theholywaffle.prehover.route;

import com.theholywaffle.prehover.LabelPosition;
import com.theholywaffle.prehover.ReadySound;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** How one target is drawn. Each null field follows the plugin's global setting. Stored as JSON. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Style
{
	/** ARGB. */
	Integer highlightColor;
	Boolean showLabel;
	/** ARGB. */
	Integer labelColor;
	LabelPosition labelPosition;
	/** The label's text in place of the target's name. */
	String label;
	/** Whether a sound plays as its highlight starts to glow. */
	Boolean playSound;
	/** Which one, while {@link #playSound} isn't off. */
	ReadySound sound;

	/** The sound it plays as its highlight starts to glow, {@code defaults} filling what it leaves unset; null for none. */
	public ReadySound playedSound(Style defaults)
	{
		boolean on = playSound == null ? defaults.playSound : playSound;
		return !on ? null : sound == null ? defaults.sound : sound;
	}

	public Style copy()
	{
		return new Style(highlightColor, showLabel, labelColor, labelPosition, label, playSound, sound);
	}
}
