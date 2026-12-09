package com.theholywaffle.prehover;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** When the player clicks after a short transition, while the camera is still sliding to the new spot. */
@Getter
@RequiredArgsConstructor
public enum AimTiming
{
	FAST_CLICK("Fast click"),
	CAMERA_SETTLED("After camera settles");

	private final String name;

	@Override
	public String toString()
	{
		return name;
	}
}
