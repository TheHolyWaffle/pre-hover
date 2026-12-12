package com.theholywaffle.prehover;

import lombok.AllArgsConstructor;

@AllArgsConstructor
public enum LearnMode
{
	OFF("Off"),
	SUGGEST("Suggest"),
	SHOW("Show right away");

	private final String label;

	@Override
	public String toString()
	{
		return label;
	}
}
