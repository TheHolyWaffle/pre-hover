package com.theholywaffle.prehover.route;

import net.runelite.api.MenuAction;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class ClickKeysTest
{
	@Test
	public void tabsAreIgnoredAndWalkingResets()
	{
		assertEquals(ClickKeys.Effect.IGNORE, ClickKeys.effect(MenuAction.CC_OP, 10551359));
		assertEquals(ClickKeys.Effect.RESET, ClickKeys.effect(MenuAction.WALK, 0));
		assertEquals(ClickKeys.Effect.IGNORE, ClickKeys.effect(MenuAction.EXAMINE_OBJECT, 0));
		assertEquals(ClickKeys.Effect.KEY, ClickKeys.effect(MenuAction.CC_OP, 14286882));
	}

	@Test
	public void spellsAndWornItemsAreKeyedOnWidgetAndName()
	{
		assertEquals("WIDGET:14286882:Cast Teleport to House", ClickKeys.key(MenuAction.CC_OP, 1, -1, "Cast",
			"Teleport to House", -1, 14286882, null, -1).toString());
		assertEquals("WIDGET:26083354:Confirm", ClickKeys.key(MenuAction.CC_OP, 1, -1, "Confirm", "", -1, 26083354,
			null, -1).toString());
	}

	@Test
	public void inventoryItemsAreKeyedOnItem()
	{
		assertEquals("ITEM:2552:Rub", ClickKeys.key(MenuAction.CC_OP, 3, 2552, "Rub", "Ring of dueling(8)", 5,
			9764864, null, -1).toString());
	}

	@Test
	public void objectsCarryTheirTile()
	{
		assertEquals("OBJECT:34477:Climb-up@1233,3755,0", ClickKeys.key(MenuAction.GAME_OBJECT_FIRST_OPTION, 34477,
			-1, "Climb-up", "Rope ladder", 49, 51, new Tile(1233, 3755, 0), -1).toString());
	}
}
