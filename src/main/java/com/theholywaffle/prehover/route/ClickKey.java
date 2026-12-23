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

	/** Whether this click casts right away where the player stands: a spell, worn item or item. */
	public boolean isCast()
	{
		return kind == Kind.TAB || kind == Kind.ITEM;
	}

	/** The click {@link #toString} wrote. */
	public static ClickKey parse(String click)
	{
		String[] p = click.split(":", 3);
		if (p.length < 3)
		{
			throw new IllegalArgumentException("bad click " + click);
		}
		Kind kind = Kind.valueOf(p[0]);
		String option = p[2];
		int at = option.lastIndexOf('@');
		Tile location = kind == Kind.OBJECT && at >= 0 ? Tile.parse(option.substring(at + 1)) : null;
		return new ClickKey(kind, Integer.parseInt(p[1]), location == null ? option : option.substring(0, at),
			location);
	}

	@Override
	public String toString()
	{
		return kind + ":" + id + ":" + option + (location == null ? "" : "@" + location.key());
	}
}
