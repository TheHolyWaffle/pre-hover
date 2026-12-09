package com.theholywaffle.prehover.route;

import lombok.Value;

/**
 * One click that can start or steer a transition, keyed so it means the same thing next time: an object with its
 * location, an item, an NPC, a widget (spell, worn item, menu) or a dialog pick.
 */
@Value
public class ClickKey
{
	public enum Kind
	{
		OBJECT,
		NPC,
		ITEM,
		WIDGET,
		DIALOG
	}

	Kind kind;
	int id;
	String option;
	/** Objects only: where the object is. Its ID alone repeats across the map. */
	Tile location;

	/** Whether this click can start a chain; dialog picks only steer one. */
	public boolean isRoot()
	{
		return kind != Kind.DIALOG;
	}

	@Override
	public String toString()
	{
		return kind + ":" + id + ":" + option + (location == null ? "" : "@" + location.key());
	}
}
