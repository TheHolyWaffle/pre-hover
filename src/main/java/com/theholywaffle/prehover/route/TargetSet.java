package com.theholywaffle.prehover.route;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A named set of targets the player turns on and off together. Stored as JSON. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TargetSet
{
	/** Unique within its book, from the same IDs as destinations and targets. */
	int id;
	String name;
	boolean on;
}
