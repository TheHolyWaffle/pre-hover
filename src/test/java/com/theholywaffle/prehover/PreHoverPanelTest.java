package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Tile;
import com.theholywaffle.prehover.route.Style;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The side panel wired to the real actions and routes, with the config in memory and both the Swing and the client
 * thread run in place: clicks in the panel must end up in the stored config and back in the panel.
 */
public class PreHoverPanelTest
{
	private static final ClickKey CAPE = new ClickKey(ClickKey.Kind.WIDGET, 25362448, "Teleport Farming cape(t)", null);
	private static final ClickKey HOUSE = new ClickKey(ClickKey.Kind.WIDGET, 14286882, "Cast Teleport to House", null);

	private final Gson gson = new Gson();
	private final Map<String, String> config = new HashMap<>();
	private final FakeUi ui = new FakeUi();
	private int routesChanged;
	private PreHoverPanel panel;
	private int guild;
	private int house;

	private static class FakeUi implements PreHoverPanel.Ui
	{
		boolean confirm = true;
		String clipboard;
		final List<String> told = new ArrayList<>();
		Color picked;
		boolean pickedWithAlpha;

		@Override
		public boolean confirm(Component parent, String question)
		{
			return confirm;
		}

		@Override
		public void pickColor(Component parent, Color initial, String title, boolean alpha, Consumer<Color> chosen)
		{
			pickedWithAlpha = alpha;
			chosen.accept(picked);
		}

		@Override
		public void tell(Component parent, String message, boolean error)
		{
			told.add(message);
		}

		@Override
		public String clipboard()
		{
			return clipboard;
		}

		@Override
		public void copy(String text)
		{
			clipboard = text;
		}
	}

	@Before
	public void setUp()
	{
		RouteBook book = new RouteBook();
		Destination g = book.record(List.of(CAPE), null, null, new Tile(1248, 3726, 0), 3);
		book.record(List.of(CAPE), null, null, new Tile(1247, 3725, 0), 3);
		g.setName("Farming Guild");
		book.addManual(g, "Shelves", List.of(new ObjectSnapshot(34506, new Tile(1246, 3733, 0))));
		book.addManual(g, "Bank booth", List.of(new ObjectSnapshot(10355, new Tile(1253, 3741, 0)),
			new ObjectSnapshot(10355, new Tile(1254, 3741, 0))));
		Destination h = book.record(List.of(HOUSE), null, null, new Tile(1922, 7051, 2), 4);
		h.setName("House");
		book.addManual(h, "Digsite pendant", List.of(new ObjectSnapshot(33417, new Tile(1924, 7052, 2))));
		guild = g.getId();
		house = h.getId();
		config.put(Routes.CONFIG_KEY, gson.toJson(book));
		start();
	}

	/** Builds the panel, actions and routes the way the plugin's startUp does, on the stored config. */
	private void start()
	{
		ConfigManager configManager = mock(ConfigManager.class);
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY))
			.thenAnswer(i -> config.get(Routes.CONFIG_KEY));
		doAnswer(i -> config.put(i.getArgument(1), i.getArgument(2)))
			.when(configManager).setConfiguration(eq(PreHoverConfig.GROUP), anyString(), anyString());
		PanelActions actions = new PanelActions(gson, Runnable::run, Runnable::run, () -> routesChanged++);
		panel = new PreHoverPanel(actions, ui);
		Routes routes = new Routes(null, null, configManager, gson, null, actions::refresh, a -> { });
		actions.attach(routes, panel);
		actions.refresh();
	}

	private RouteBook stored()
	{
		return RouteBook.fromJson(gson, config.get(Routes.CONFIG_KEY));
	}

	@Test
	public void showsEveryDestinationWithItsTargets()
	{
		assertEquals("Farming Guild", nameField(guild).getText());
		assertEquals("House", nameField(house).getText());
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));
		assertEquals(List.of("Digsite pendant"), targetNames(house));
	}

	@Test
	public void untickAndRetickATarget()
	{
		checkbox(guild, "Shelves").doClick();
		assertFalse(stored().getTargets().get(0).isEnabled());
		assertFalse(checkbox(guild, "Shelves").isSelected());
		assertEquals(1, routesChanged);
		assertTrue(stored().targetsAt(stored().destination(guild)).stream().noneMatch(t -> t.getName().equals("Shelves")));

		checkbox(guild, "Shelves").doClick();
		assertTrue(stored().getTargets().get(0).isEnabled());
		assertTrue(checkbox(guild, "Shelves").isSelected());
	}

	@Test
	public void removingTwiceBeforeTheRefreshRemovesOnlyThatTarget()
	{
		AbstractButton remove = button(destination(guild), "remove", 0);
		remove.doClick();
		remove.doClick();
		assertEquals(List.of("Bank booth", "Digsite pendant"), storedTargetNames());
		assertEquals(List.of("Bank booth (2)"), targetNames(guild));
	}

	@Test
	public void resetLandingsKeepsTheTargets()
	{
		button(destination(guild), "reset", 0).doClick();
		Destination g = stored().destination(guild);
		assertEquals(0, g.arrivals());
		assertEquals(List.of("Shelves", "Bank booth", "Digsite pendant"), storedTargetNames());
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));
	}

	@Test
	public void forgetAsksFirst()
	{
		ui.confirm = false;
		button(destination(house), "forget", 0).doClick();
		assertEquals(2, stored().getDestinations().size());

		ui.confirm = true;
		button(destination(house), "forget", 0).doClick();
		assertNull(stored().destination(house));
		assertEquals(List.of("Shelves", "Bank booth"), storedTargetNames());
		assertNull(destination(house));
	}

	@Test
	public void exportThenImportRestoresEverything()
	{
		String before = config.get(Routes.CONFIG_KEY);
		button(panel, "export", 0).doClick();
		assertEquals(before, ui.clipboard);

		button(destination(house), "forget", 0).doClick();
		button(destination(guild), "forget", 0).doClick();
		assertTrue(stored().getDestinations().isEmpty());

		button(panel, "import", 0).doClick();
		assertEquals(before, config.get(Routes.CONFIG_KEY));
		assertEquals("Farming Guild", nameField(guild).getText());
		assertEquals(List.of("Digsite pendant"), targetNames(house));
	}

	@Test
	public void importOfGarbageKeepsEverything()
	{
		String before = config.get(Routes.CONFIG_KEY);
		for (String garbage : new String[]{"hello", "{}", "{\"foo\":1}", "{\"destinations\":[null],\"targets\":[]}"})
		{
			ui.clipboard = garbage;
			button(panel, "import", 0).doClick();
			assertEquals("That isn't a Pre-Hover export.", ui.told.get(ui.told.size() - 1));
			assertEquals(before, config.get(Routes.CONFIG_KEY));
		}
		assertEquals("Farming Guild", nameField(guild).getText());
	}

	@Test
	public void importNeedsTextAndConfirmation()
	{
		String before = config.get(Routes.CONFIG_KEY);
		ui.clipboard = null;
		button(panel, "import", 0).doClick();
		assertEquals("The clipboard holds no text.", ui.told.get(0));

		ui.clipboard = gson.toJson(new RouteBook());
		ui.confirm = false;
		button(panel, "import", 0).doClick();
		assertEquals(before, config.get(Routes.CONFIG_KEY));
	}

	@Test
	public void changesSurviveARestart()
	{
		checkbox(house, "Digsite pendant").doClick();
		openStyle(house, 0);
		ui.picked = Color.RED;
		button(destination(house), "labelColor", 0).doClick();

		start();
		assertFalse(checkbox(house, "Digsite pendant").isSelected());
		assertEquals(Integer.valueOf(Color.RED.getRGB()), stored().getTargets().get(2).getStyle().getLabelColor());
	}

	@Test
	public void styleStartsAtTheDefaults()
	{
		assertTrue(named(destination(guild), "styleSettings").isEmpty());
		openStyle(guild, 1);
		assertEquals(1, named(destination(guild), "styleSettings").size());
		assertEquals("Default", button(destination(guild), "highlightColor", 0).getText());
		assertEquals("Default", combo(guild, "showLabel").getSelectedItem());
		assertEquals("Default", combo(guild, "labelPosition").getSelectedItem());
		assertTrue(named(destination(guild), "highlightColorReset").isEmpty());
	}

	@Test
	public void styleChangesAreStoredPerTargetAndKeepTheRoute()
	{
		openStyle(guild, 1);
		ui.picked = new Color(255, 0, 0, 100);
		button(destination(guild), "highlightColor", 0).doClick();
		assertTrue(ui.pickedWithAlpha);
		combo(guild, "showLabel").setSelectedItem("Hide");
		combo(guild, "labelPosition").setSelectedItem(LabelPosition.LEFT);

		Style bank = stored().getTargets().get(1).getStyle();
		assertEquals(Integer.valueOf(new Color(255, 0, 0, 100).getRGB()), bank.getHighlightColor());
		assertEquals(Boolean.FALSE, bank.getShowLabel());
		assertNull(bank.getLabelColor());
		assertEquals(LabelPosition.LEFT, bank.getLabelPosition());
		assertEquals(new Style(), stored().getTargets().get(0).getStyle());
		assertEquals(0, routesChanged);

		// Still open after the refreshes, showing what was stored.
		assertEquals("Hide", combo(guild, "showLabel").getSelectedItem());
		assertEquals(LabelPosition.LEFT, combo(guild, "labelPosition").getSelectedItem());
	}

	@Test
	public void resetGoesBackToTheDefault()
	{
		openStyle(guild, 0);
		ui.picked = Color.GREEN;
		button(destination(guild), "highlightColor", 0).doClick();
		combo(guild, "showLabel").setSelectedItem("Show");
		button(destination(guild), "highlightColorReset", 0).doClick();
		combo(guild, "showLabel").setSelectedItem("Default");
		assertEquals(new Style(), stored().getTargets().get(0).getStyle());
		assertEquals("Default", button(destination(guild), "highlightColor", 0).getText());
	}

	@Test
	public void storesWithoutAStyleStillLoad()
	{
		config.put(Routes.CONFIG_KEY, config.get(Routes.CONFIG_KEY).replaceAll(",\\\"style\\\":\\{}", ""));
		assertFalse(config.get(Routes.CONFIG_KEY).contains("style"));
		start();
		openStyle(guild, 0);
		assertEquals("Default", combo(guild, "showLabel").getSelectedItem());
	}

	private void openStyle(int destination, int target)
	{
		button(destination(destination), "style", target).doClick();
	}

	private JComboBox<?> combo(int destination, String name)
	{
		return (JComboBox<?>) named(destination(destination), name).get(0);
	}

	private List<String> storedTargetNames()
	{
		List<String> out = new ArrayList<>();
		stored().getTargets().forEach(t -> out.add(t.getName()));
		return out;
	}

	private Container destination(int id)
	{
		List<Component> found = named(panel, "destination:" + id);
		return found.isEmpty() ? null : (Container) found.get(0);
	}

	private JLabel nameField(int id)
	{
		return (JLabel) named(destination(id), "name").get(0);
	}

	private List<String> targetNames(int id)
	{
		List<String> out = new ArrayList<>();
		for (Component c : named(destination(id), "enabled"))
		{
			out.add(((JCheckBox) c).getText());
		}
		return out;
	}

	private JCheckBox checkbox(int id, String text)
	{
		for (Component c : named(destination(id), "enabled"))
		{
			if (((JCheckBox) c).getText().equals(text))
			{
				return (JCheckBox) c;
			}
		}
		throw new AssertionError("no target " + text);
	}

	private static AbstractButton button(Container root, String name, int index)
	{
		return (AbstractButton) named(root, name).get(index);
	}

	private static List<Component> named(Container root, String name)
	{
		List<Component> out = new ArrayList<>();
		for (Component c : root.getComponents())
		{
			if (name.equals(c.getName()))
			{
				out.add(c);
			}
			if (c instanceof Container)
			{
				out.addAll(named((Container) c, name));
			}
		}
		return out;
	}
}
