package com.theholywaffle.prehover.projection;

import lombok.Value;

/** A model placed in the scene: what {@code Perspective.getClickbox} takes, minus the client. */
@Value
public class PlacedModel
{
	ModelGeometry geometry;
	/** 0-2047. */
	int orientation;
	/** {@code Model.getAABB(orientation)}: centre and half extents, Y is height. */
	int[] aabbCenter;
	int[] aabbExtreme;
	int x;
	int y;
	int z;
}
