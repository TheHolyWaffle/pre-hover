package com.theholywaffle.prehover.route;

import java.util.List;
import net.runelite.api.MenuAction;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
		assertEquals(ClickKeys.Effect.RESET, ClickKeys.effect(MenuAction.NPC_SECOND_OPTION, 0, "Attack"));
		assertEquals(ClickKeys.Effect.RESET, ClickKeys.effect(MenuAction.WIDGET_TARGET_ON_NPC, 0, "Cast"));
		assertEquals(ClickKeys.Effect.KEY, ClickKeys.effect(MenuAction.NPC_FIRST_OPTION, 0, "Talk-to"));
		assertEquals(ClickKeys.Effect.KEY, ClickKeys.effect(MenuAction.WIDGET_TARGET_ON_NPC, 0, "Use"));
	}

	@Test
	public void spellsAndWornItemsAreKeyedOnWidgetAndName()
	{
		assertEquals("TAB:14286882:Cast Teleport to House", ClickKeys.key(MenuAction.CC_OP, 1, -1, "Cast",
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

	@Test
	public void usingAnItemOnAnObjectOrNpcIsKeyedOnThem()
	{
		// param1 is the object's scene y, not a widget.
		assertEquals(ClickKeys.Effect.KEY, ClickKeys.effect(MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, 54));
		ClickKey compost = ClickKeys.key(MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, 33176, -1, "Use",
			"Bottomless compost bucket -> Ranarr weed", 56, 54, new Tile(1238, 3729, 0), -1);
		assertEquals("OBJECT:33176:Use Bottomless compost bucket@1238,3729,0", compost.toString());
		assertFalse(compost.continuesChain());
		assertEquals("NPC:3257:Use Coins", ClickKeys.key(MenuAction.WIDGET_TARGET_ON_NPC, 12, -1, "Use",
			"Coins -> Leprechaun", 0, 0, null, 3257).toString());
	}

	@Test
	public void parsedChainKeysGiveBackTheirClicks()
	{
		ClickKey use = ClickKeys.key(MenuAction.WIDGET_TARGET_ON_GAME_OBJECT, 33176, -1, "Use",
			"Bottomless compost bucket -> Compost Bin", 51, 52, new Tile(3229, 3459, 0), -1);
		ClickKey dialog = ClickKeys.key(MenuAction.WIDGET_CONTINUE, 0, -1, "Continue", "", 2, 14352385, null, -1);
		ClickKey pick = new ClickKey(ClickKey.Kind.PICK, 17, "Portal Nexus > Catherby".replace(">", ""), null);
		List<ClickKey> chain = List.of(use, dialog, pick);

		assertEquals(chain, RouteBook.clicks(RouteBook.chainKey(chain)));
		assertEquals("Use Bottomless compost bucket > Continue > Portal Nexus  Catherby",
			RouteBook.describe(RouteBook.chainKey(chain)));
	}
}
