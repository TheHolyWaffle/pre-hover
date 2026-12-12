package com.theholywaffle.prehover;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.AllArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.WidgetNode;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.util.Text;

/**
 * Which entry of a menu interface a key or a click picked (the Portal Nexus, a spirit tree, a jewellery box), read from
 * the entries' text: "1: Varrock", or a "1" with "Varrock" beside it on the same row. Picking an entry by key or by
 * mouse gives the same text. The chatbox's "Select an Option" menu has no keys in its text: its options go by order.
 */
final class MenuPicks
{
	private static final Pattern ENTRY = Pattern.compile("^\\s*([0-9A-Za-z])\\s*[:.)]\\s*(\\S.*?)\\s*$");
	private static final Pattern COLOURED_SHORTCUT = Pattern.compile(
		"^\\s*<col=[0-9a-fA-F]+>([^<>]+?)(?::</col>|</col>\\s*:)\\s*(\\S.*?)\\s*$");
	private static final Pattern CHAIN_KEY_CHARS = Pattern.compile("[@#>:]");

	private MenuPicks()
	{
	}

	/** A visible widget with text, and where it is. */
	@AllArgsConstructor
	private static final class Shown
	{
		final Widget widget;
		final String text;
		/** As {@link #clean}. */
		final String cleaned;
		final Rectangle bounds;
	}

	/** Every entry menu {@code group} shows, by its key in lower case. */
	static Map<Character, String> entries(Client client, int group)
	{
		Map<Character, String> out = new HashMap<>();
		List<Shown> shown = shown(client, group);
		for (Shown s : shown)
		{
			if (s.widget.getId() == InterfaceID.Chatmenu.OPTIONS)
			{
				Widget[] options = s.widget.getDynamicChildren();
				// The first is the title.
				for (int n = 1; options != null && n < options.length && n <= 9; n++)
				{
					String text = clean(options[n].getText());
					if (!text.isEmpty())
					{
						out.put((char) ('0' + n), text);
					}
				}
				continue;
			}
			String[] entry = entry(s.text);
			if (entry != null && entry[0].length() == 1)
			{
				out.putIfAbsent(Character.toLowerCase(entry[0].charAt(0)), entry[1]);
			}
		}
		for (Shown s : shown)
		{
			String text = s.cleaned;
			if (text.length() == 1 && s.bounds != null)
			{
				String beside = besides(shown, s);
				if (beside != null)
				{
					out.putIfAbsent(Character.toLowerCase(text.charAt(0)), beside);
				}
			}
		}
		return out;
	}

	/** What clicking {@code w} picks: the entry it is, or shows within its bounds. Null when it's no entry. */
	static String clicked(Client client, Widget w)
	{
		if (w == null)
		{
			return null;
		}
		int group = WidgetUtil.componentToInterface(w.getId());
		if (group == InterfaceID.CHATMENU)
		{
			String text = clean(w.getText());
			return text.isEmpty() ? null : text;
		}
		String[] own = entry(w.getText());
		if (own != null)
		{
			return own[1];
		}
		Rectangle area = w.getBounds();
		if (area == null || area.isEmpty())
		{
			return null;
		}
		String key = null;
		String label = null;
		for (Shown s : shown(client, group))
		{
			if (s.bounds == null || !area.contains(s.bounds.getCenterX(), s.bounds.getCenterY()))
			{
				continue;
			}
			String[] entry = entry(s.text);
			if (entry != null)
			{
				return entry[1];
			}
			String text = s.cleaned;
			if (text.length() == 1)
			{
				key = text;
			}
			else if (label == null || text.length() > label.length())
			{
				label = text;
			}
		}
		// Only a row with a key is an entry; a plain button isn't.
		return key == null ? null : label;
	}

	/** The longest text on the same row as {@code key}, other than a key. */
	private static String besides(List<Shown> shown, Shown key)
	{
		String best = null;
		for (Shown s : shown)
		{
			String text = s.cleaned;
			if (s == key || text.length() < 2 || s.bounds == null)
			{
				continue;
			}
			double y = s.bounds.getCenterY();
			if (y >= key.bounds.getMinY() && y <= key.bounds.getMaxY() && (best == null || text.length() > best.length()))
			{
				best = text;
			}
		}
		return best;
	}

	private static List<Shown> shown(Client client, int group)
	{
		List<Shown> out = new ArrayList<>();
		if (client.getTopLevelInterfaceId() == group)
		{
			collectChildren(client.getWidgetRoots(), out);
			return out;
		}
		for (WidgetNode node : client.getComponentTable())
		{
			if (node.getId() == group)
			{
				Widget parent = client.getWidget((int) node.getHash());
				if (parent != null && !parent.isHidden())
				{
					collectChildren(parent.getNestedChildren(), out);
				}
				break;
			}
		}
		return out;
	}

	private static void collectChildren(Widget[] widgets, List<Shown> out)
	{
		if (widgets == null)
		{
			return;
		}
		for (Widget w : widgets)
		{
			if (w == null || w.isHidden())
			{
				continue;
			}
			String text = w.getText();
			String cleaned = clean(text);
			if (w.getId() == InterfaceID.Chatmenu.OPTIONS || !cleaned.isEmpty())
			{
				out.add(new Shown(w, text == null ? "" : text, cleaned, w.getBounds()));
			}
			collectChildren(w.getStaticChildren(), out);
			collectChildren(w.getDynamicChildren(), out);
		}
	}

	/** A row caption split into its shortcut and destination, if it displays a shortcut. */
	static String[] entry(String text)
	{
		if (text == null)
		{
			return null;
		}
		Matcher coloured = COLOURED_SHORTCUT.matcher(text);
		Matcher shortcut = coloured.matches() ? coloured : ENTRY.matcher(Text.removeTags(text));
		if (!shortcut.matches())
		{
			return null;
		}
		String name = clean(shortcut.group(2));
		return name.isEmpty() ? null : new String[]{shortcut.group(1).trim(), name};
	}

	/** The destination of a known menu row, which may have no shortcut. */
	static String destination(Widget caption)
	{
		String text = caption.getText();
		String[] entry = entry(text);
		return entry == null ? clean(text) : entry[1];
	}

	/** Without tags, and without what would break a chain key. */
	private static String clean(String text)
	{
		return text == null ? "" : CHAIN_KEY_CHARS.matcher(Text.removeTags(text)).replaceAll("").trim();
	}
}
