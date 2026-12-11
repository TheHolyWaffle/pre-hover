package com.theholywaffle.prehover.projection;

import lombok.Value;

/**
 * A model's vertices and faces, in model space. {@code verticesY} is height, as in {@code Model}. The arrays may be
 * the live model's own, so never write to them.
 */
@Value
public class ModelGeometry
{
	/** {@code Model.getFaceColors3()} value of a face that isn't drawn. */
	public static final int HIDDEN_FACE = -2;

	int vertexCount;
	float[] verticesX;
	float[] verticesY;
	float[] verticesZ;
	int faceCount;
	int[] faces1;
	int[] faces2;
	int[] faces3;
	int[] faceColors3;
	/** Clickbox is just the bounding box ({@code Model.useBoundingBox()}). */
	boolean boundingBoxOnly;

	/** With arrays of its own, safe to keep after the live model changes. */
	public ModelGeometry copy()
	{
		return new ModelGeometry(vertexCount, verticesX.clone(), verticesY.clone(), verticesZ.clone(), faceCount,
			faces1.clone(), faces2.clone(), faces3.clone(), faceColors3.clone(), boundingBoxOnly);
	}
}
