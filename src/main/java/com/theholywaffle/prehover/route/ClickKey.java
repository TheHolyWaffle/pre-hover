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
		/** A spell, worn item or other side-panel button: always starts a chain. */
		TAB,
		/** A button in a menu an earlier click opened (fairy ring code, jewellery box): continues a chain. */
		WIDGET,
		DIALOG,
		/** An entry of a menu an earlier click opened, by key or by mouse, keyed by its text: "Catherby". */
		PICK
	}

	Kind kind;
	int id;
	String option;
	/** Objects only: where the object is. Its ID alone repeats across the map. */
	Tile location;

	/** Whether this click can start a chain; dialog picks only steer one. */
	public boolean isRoot()
	{
		return kind != Kind.DIALOG && kind != Kind.PICK;
	}

	/** Whether this click can continue the chain before it. */
	public boolean continuesChain()
	{
		return kind == Kind.WIDGET || kind == Kind.DIALOG || kind == Kind.PICK;
	}

	@Override
	public String toString()
	{
		return kind + ":" + id + ":" + option + (location == null ? "" : "@" + location.key());
	}
}
