package com.theholywaffle.prehover.route;

import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;

/** Maps a menu click to the key it has in a trigger chain. */
public final class ClickKeys
{
	/** What a click means for the chain. */
	public enum Effect
	{
		/** Part of a chain: see the key. */
		KEY,
		/** Walking away: no transition follows from the clicks before. */
		RESET,
		/** Tabs, examine, cancel and the like. */
		IGNORE
	}

	private ClickKeys()
	{
	}

	public static Effect effect(MenuAction action, int param1)
	{
		switch (action)
		{
			case WALK:
			case SET_HEADING:
				return Effect.RESET;
			case GAME_OBJECT_FIRST_OPTION:
			case GAME_OBJECT_SECOND_OPTION:
			case GAME_OBJECT_THIRD_OPTION:
			case GAME_OBJECT_FOURTH_OPTION:
			case GAME_OBJECT_FIFTH_OPTION:
			case NPC_FIRST_OPTION:
			case NPC_SECOND_OPTION:
			case NPC_THIRD_OPTION:
			case NPC_FOURTH_OPTION:
			case NPC_FIFTH_OPTION:
			case WIDGET_CONTINUE:
			case WIDGET_TARGET_ON_GAME_OBJECT:
			case WIDGET_TARGET_ON_NPC:
				return Effect.KEY;
			case CC_OP:
			case CC_OP_LOW_PRIORITY:
			case WIDGET_FIRST_OPTION:
			case WIDGET_SECOND_OPTION:
			case WIDGET_THIRD_OPTION:
			case WIDGET_FOURTH_OPTION:
			case WIDGET_FIFTH_OPTION:
			case WIDGET_TYPE_1:
			case ITEM_FIRST_OPTION:
			case ITEM_SECOND_OPTION:
			case ITEM_THIRD_OPTION:
			case ITEM_FOURTH_OPTION:
			case ITEM_FIFTH_OPTION:
				return isTopLevel(param1) ? Effect.IGNORE : Effect.KEY;
			default:
				return Effect.IGNORE;
		}
	}

	/**
	 * The key of a click whose {@link #effect} is {@link Effect#KEY}. {@code target} is the menu target without
	 * colour tags; {@code objectLocation} is the object's tile for object options, {@code npcId} the NPC's ID.
	 */
	public static ClickKey key(MenuAction action, int id, int itemId, String option, String target, int param0,
		int param1, Tile objectLocation, int npcId)
	{
		switch (action)
		{
			case GAME_OBJECT_FIRST_OPTION:
			case GAME_OBJECT_SECOND_OPTION:
			case GAME_OBJECT_THIRD_OPTION:
			case GAME_OBJECT_FOURTH_OPTION:
			case GAME_OBJECT_FIFTH_OPTION:
				return new ClickKey(ClickKey.Kind.OBJECT, id, option, objectLocation);
			case NPC_FIRST_OPTION:
			case NPC_SECOND_OPTION:
			case NPC_THIRD_OPTION:
			case NPC_FOURTH_OPTION:
			case NPC_FIFTH_OPTION:
				return new ClickKey(ClickKey.Kind.NPC, npcId, option, null);
			case WIDGET_TARGET_ON_GAME_OBJECT:
				return new ClickKey(ClickKey.Kind.OBJECT, id, useOption(option, target), objectLocation);
			case WIDGET_TARGET_ON_NPC:
				return new ClickKey(ClickKey.Kind.NPC, npcId, useOption(option, target), null);
			case WIDGET_CONTINUE:
				// The child index picks the dialog option.
				return new ClickKey(ClickKey.Kind.DIALOG, param1, option + "#" + param0, null);
			default:
				if (itemId > 0)
				{
					return new ClickKey(ClickKey.Kind.ITEM, itemId, option, null);
				}
				// Worn items and spells have no item ID here; the target names the item or spell.
				return new ClickKey(isSidePanel(param1) ? ClickKey.Kind.TAB : ClickKey.Kind.WIDGET, param1,
					target.isEmpty() ? option : option + " " + target, null);
		}
	}

	/** "Use" with "Compost -> Herb patch" is "Use Compost": the object or NPC is the key's own. */
	private static String useOption(String option, String target)
	{
		int arrow = target.indexOf(" -> ");
		return arrow < 0 ? option : option + " " + target.substring(0, arrow);
	}

	/** Spells, worn items, inventory and prayers: clicked on their own, never as a step of a menu. */
	static boolean isSidePanel(int widgetId)
	{
		int group = widgetId >>> 16;
		return group == InterfaceID.MAGIC_SPELLBOOK || group == InterfaceID.WORNITEMS
			|| group == InterfaceID.INVENTORY || group == InterfaceID.PRAYERBOOK;
	}

	/** Side-panel tab buttons and the like sit on the top-level interface. */
	private static boolean isTopLevel(int widgetId)
	{
		int group = widgetId >>> 16;
		return group == InterfaceID.TOPLEVEL || group == InterfaceID.TOPLEVEL_OSRS_STRETCH
			|| group == InterfaceID.TOPLEVEL_PRE_EOC || group == InterfaceID.TOPLEVEL_DISPLAY
			|| group == InterfaceID.TOPLEVEL_OSM;
	}
}
