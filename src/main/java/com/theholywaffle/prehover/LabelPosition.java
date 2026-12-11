package com.theholywaffle.prehover;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Where a target's name is drawn relative to its highlight. */
@Getter
@RequiredArgsConstructor
public enum LabelPosition
{
	TOP("Top"),
	BOTTOM("Bottom"),
	LEFT("Left"),
	RIGHT("Right"),
	CENTER("Center");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}
