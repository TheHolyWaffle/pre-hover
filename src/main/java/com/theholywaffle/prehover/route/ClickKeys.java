package com.theholywaffle.prehover.route;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

	/** A fairy ring's (or the POH's Spiritual Fairy Tree's) option to the code it dialled last: "Ring-last-destination (BIQ)". */
	private static final Pattern LAST_DESTINATION = Pattern.compile("(?:Ring-)?[Ll]ast-destination \\(([A-Z]{3})\\)");
	/** The ring as {@link #canonical} keys it. */
	private static final Pattern FAIRY_RING = Pattern.compile("Fairy ring ([A-Z]{3})");
	/** A code picked in the fairy ring's travel log: "Use code B I Q". */
	private static final Pattern USE_CODE = Pattern.compile("Use code ([A-Z]) ([A-Z]) ([A-Z])");

	private ClickKeys()
	{
	}

	/** The code a fairy ring chain dials, as "BIQ"; null for other chains and for codes dialled by hand. */
	public static String fairyRingCode(List<ClickKey> chain)
	{
		if (chain.isEmpty() || chain.get(0).getKind() != ClickKey.Kind.OBJECT)
		{
			return null;
		}
		String option = chain.get(0).getOption();
		for (Pattern p : List.of(LAST_DESTINATION, FAIRY_RING))
		{
			Matcher m = p.matcher(option);
			if (m.matches())
			{
				return m.group(1);
			}
		}
		// Each code picked in the travel log dials it; the last one is the one confirmed.
		for (int i = chain.size() - 1; i > 0; i--)
		{
			ClickKey k = chain.get(i);
			Matcher code = USE_CODE.matcher(k.getOption());
			if (k.getKind() == ClickKey.Kind.WIDGET && code.matches())
			{
				return code.group(1) + code.group(2) + code.group(3);
			}
		}
		return null;
	}

	/**
	 * The chain as one route: a fairy ring dialling a code is the same way in whether it's the last destination or
	 * picked in the travel log, so both become "Fairy ring BIQ" on the ring.
	 */
	public static List<ClickKey> canonical(List<ClickKey> chain)
	{
		String code = fairyRingCode(chain);
		if (code == null)
		{
			return chain;
		}
		ClickKey ring = chain.get(0);
		return List.of(new ClickKey(ClickKey.Kind.OBJECT, ring.getId(), "Fairy ring " + code, ring.getLocation()));
	}

	public static Effect effect(MenuAction action, int param1)
	{
		return effect(action, param1, "");
	}

	/** As {@link #effect(MenuAction, int)}, with the menu option clicked. */
	public static Effect effect(MenuAction action, int param1, String option)
	{
		if (isCombat(action, option))
		{
			// A fight moves the player about, but nothing they'd pre-hover follows from it.
			return Effect.RESET;
		}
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

	/** Attacking an NPC, or casting a spell on one. */
	static boolean isCombat(MenuAction action, String option)
	{
		switch (action)
		{
			case NPC_FIRST_OPTION:
			case NPC_SECOND_OPTION:
			case NPC_THIRD_OPTION:
			case NPC_FOURTH_OPTION:
			case NPC_FIFTH_OPTION:
				return "Attack".equals(option);
			case WIDGET_TARGET_ON_NPC:
				return "Cast".equals(option);
			default:
				return false;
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
