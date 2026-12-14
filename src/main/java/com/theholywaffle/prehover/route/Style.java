package com.theholywaffle.prehover.route;

import com.theholywaffle.prehover.LabelPosition;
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

	public Style copy()
	{
		return new Style(highlightColor, showLabel, labelColor, labelPosition, label);
	}
}
