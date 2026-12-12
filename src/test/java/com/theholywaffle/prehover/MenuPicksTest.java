package com.theholywaffle.prehover;

import java.awt.Rectangle;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.HashTable;
import net.runelite.api.WidgetNode;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class MenuPicksTest
{
	private static Widget widget(int id, String text, Rectangle bounds, Widget... children)
	{
		Widget w = mock(Widget.class);
		when(w.getId()).thenReturn(id);
		when(w.getText()).thenReturn(text);
		when(w.getBounds()).thenReturn(bounds);
		when(w.getDynamicChildren()).thenReturn(children);
		when(w.getStaticChildren()).thenReturn(new Widget[0]);
		when(w.getNestedChildren()).thenReturn(new Widget[0]);
		return w;
	}

	@SuppressWarnings("unchecked")
	private static Client openInterface(int group, Widget... roots)
	{
		int attachment = WidgetUtil.packComponentId(InterfaceID.TOPLEVEL, 0);
		Widget parent = widget(attachment, "", null);
		when(parent.getNestedChildren()).thenReturn(roots);
		WidgetNode node = mock(WidgetNode.class);
		when(node.getId()).thenReturn(group);
		when(node.getHash()).thenReturn((long) attachment);
		HashTable<WidgetNode> interfaces = mock(HashTable.class);
		when(interfaces.iterator()).thenAnswer(i -> List.of(node).iterator());
		Client client = mock(Client.class);
		when(client.getTopLevelInterfaceId()).thenReturn(InterfaceID.TOPLEVEL);
		when(client.getComponentTable()).thenReturn(interfaces);
		when(client.getWidget(attachment)).thenReturn(parent);
		return client;
	}

	@Test
	public void readsEntriesInAnyColours()
	{
		assertArrayEquals(new String[]{"1", "Varrock"}, MenuPicks.entry("<col=735a28>1</col>: Varrock"));
		assertArrayEquals(new String[]{"A", "Fishing Guild"}, MenuPicks.entry("A. Fishing Guild"));
		assertNull(MenuPicks.entry("Select a destination"));
		assertNull(MenuPicks.entry("Level 5: Varrock"));
	}

	@Test
	public void aKeyPicksTheEntryItLabelsInTheMenuOnly()
	{
		int menu = InterfaceID.MENU;
		Client client = openInterface(menu,
			widget(WidgetUtil.packComponentId(menu, 4), "<col=735a28>1</col>: Varrock", null),
			widget(WidgetUtil.packComponentId(menu, 4), "<col=735a28>2</col>: Catherby", null));
		assertEquals("Catherby", MenuPicks.entries(client, menu).get('2'));
		assertNull(MenuPicks.entries(client, menu).get('3'));
		assertNull(MenuPicks.entries(client, InterfaceID.CHATBOX).get('1'));
		verify(client, never()).getWidgetRoots();
	}

	@Test
	public void aMultikeyCaptionNamesTheMousePickWithoutMatchingItsFirstKey()
	{
		int menu = InterfaceID.MENU_NEW;
		Widget row = widget(InterfaceID.MenuNew.TEXT, "<col=ffffff>Ctrl+3 W</col> : Weiss", null);
		Client client = openInterface(menu, row);
		assertEquals("Weiss", MenuPicks.clicked(client, row));
		assertEquals("Weiss", MenuPicks.destination(row));
		assertNull(MenuPicks.entries(client, menu).get('3'));
		assertNull(MenuPicks.entries(client, menu).get('w'));
	}

	@Test
	public void aKeyBesideItsEntryAndAClickOnTheRowPickTheSame()
	{
		int nexus = InterfaceID.TELENEXUS_TELEPORT;
		Widget row = widget(WidgetUtil.packComponentId(nexus, 13), "", new Rectangle(100, 120, 200, 20));
		Client client = openInterface(nexus,
			widget(WidgetUtil.packComponentId(nexus, 12), "1", new Rectangle(104, 100, 10, 20)),
			widget(WidgetUtil.packComponentId(nexus, 12), "Varrock", new Rectangle(120, 100, 80, 20)),
			widget(WidgetUtil.packComponentId(nexus, 12), "2", new Rectangle(104, 120, 10, 20)),
			widget(WidgetUtil.packComponentId(nexus, 12), "Catherby", new Rectangle(120, 120, 80, 20)),
			row);
		assertEquals("Catherby", MenuPicks.entries(client, nexus).get('2'));
		assertEquals("Catherby", MenuPicks.clicked(client, row));
		Widget close = widget(WidgetUtil.packComponentId(nexus, 3), "", new Rectangle(300, 20, 20, 20));
		assertNull(MenuPicks.clicked(client, close));
	}

	@Test
	public void chatboxOptionsGoByTheirOrder()
	{
		Widget options = widget(InterfaceID.Chatmenu.OPTIONS, "", null,
			widget(InterfaceID.Chatmenu.OPTIONS, "Where would you like to go?", null),
			widget(InterfaceID.Chatmenu.OPTIONS, "Verdant Valley", null),
			widget(InterfaceID.Chatmenu.OPTIONS, "Mushroom Meadow", null));
		Client client = openInterface(InterfaceID.CHATMENU, options);
		assertEquals("Mushroom Meadow", MenuPicks.entries(client, InterfaceID.CHATMENU).get('2'));
		assertNull(MenuPicks.entries(client, InterfaceID.CHATMENU).get('3'));
		assertEquals("Verdant Valley", MenuPicks.clicked(client, options.getDynamicChildren()[1]));
	}
}
