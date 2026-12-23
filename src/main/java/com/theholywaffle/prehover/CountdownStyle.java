package com.theholywaffle.prehover;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** How the ticks until clicks work are shown. */
@Getter
@RequiredArgsConstructor
public enum CountdownStyle
{
	OFF("Off", false, false),
	OUTLINE("Outline", true, false),
	NUMBER("Number", false, true),
	OUTLINE_AND_NUMBER("Outline and number", true, true);

	private final String name;
	private final boolean outline;
	private final boolean number;

	@Override
	public String toString()
	{
		return name;
	}
}
