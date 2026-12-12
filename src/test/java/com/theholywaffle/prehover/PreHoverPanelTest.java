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
import java.awt.Dimension;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.PluginPanel;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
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
	private final Style defaults = new Style(Color.CYAN.getRGB(), true, Color.WHITE.getRGB(), LabelPosition.CENTER);
	private final Map<String, Image> pictures = new HashMap<>();
	private int routesChanged;
	private PreHoverPanel panel;
	private Routes routes;
	private int guild;
	private int house;

	private static class FakeUi implements PreHoverPanel.Ui
	{
		boolean confirm = true;
		String clipboard;
		final List<String> told = new ArrayList<>();
		Color picked;
		Color initial;
		boolean pickedWithAlpha;
		String asked;
		String answer;

		@Override
		public boolean confirm(Component parent, String question)
		{
			return confirm;
		}

		@Override
		public void pickColor(Component parent, Color initial, String title, boolean alpha, Consumer<Color> chosen)
		{
			pickedWithAlpha = alpha;
			this.initial = initial;
			if (picked != null)
			{
				chosen.accept(picked);
			}
		}

		@Override
		public void tell(Component parent, String message, boolean error)
		{
			told.add(message);
		}

		@Override
		public String ask(Component parent, String question, String initial)
		{
			asked = initial;
			return answer;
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
		PanelActions actions = new PanelActions(gson, Runnable::run, Runnable::run, () -> routesChanged++,
			b -> pictures);
		panel = new PreHoverPanel(actions, ui, () -> defaults.copy());
		routes = new Routes(null, null, configManager, gson, null, actions::refresh, a -> { });
		actions.attach(routes, panel);
		actions.refresh();
	}

	private RouteBook stored()
	{
		return RouteBook.fromJson(gson, config.get(Routes.CONFIG_KEY));
	}

	@Test
	public void aNewLandingIsSavedAndExportedWithoutRebuildingThePanel()
	{
		String icon = "destination:" + house;
		pictures.put(icon, new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));
		routes.save();
		Container row = destination(house);
		pictures.put(icon, new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));
		routes.getBook().record(List.of(HOUSE), null, null, new Tile(1922, 7051, 2), 5);
		routes.save();

		assertSame(row, destination(house));
		assertEquals(2, stored().destination(house).arrivals());
		button(panel, "export", 0).doClick();
		assertEquals(config.get(Routes.CONFIG_KEY), ui.clipboard);

		BufferedImage updated = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		updated.setRGB(1, 1, Color.RED.getRGB());
		pictures.put(icon, updated);
		routes.save();
		assertNotSame(row, destination(house));
	}

	@Test
	public void showsEveryDestinationWithItsTargets()
	{
		assertEquals("Farming Guild", shownName(guild));
		assertEquals("House", shownName(house));
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));
		assertEquals(List.of("Digsite pendant"), targetNames(house));
	}

	@Test
	public void destinationsWithNothingToShowAreHiddenButKept()
	{
		button(destination(house), "remove", 0).doClick();
		assertNull(destination(house));
		assertEquals("House", stored().destination(house).getName());

		button(destination(guild), "remove", 0).doClick();
		button(destination(guild), "remove", 0).doClick();
		assertNull(destination(guild));
		assertEquals(2, stored().getDestinations().size());
	}

	@Test
	public void renameADestination()
	{
		ui.answer = "  POH  ";
		menuItem(house, "rename").doClick();
		assertEquals("House", ui.asked);
		assertEquals("POH", stored().destination(house).getName());
		assertEquals("POH", shownName(house));
		assertEquals(0, routesChanged);

		ui.answer = null;
		menuItem(house, "rename").doClick();
		assertEquals("POH", stored().destination(house).getName());
	}

	@Test
	public void picturesShowNextToTheirDestinationAndTarget()
	{
		Image picture = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
		pictures.put("destination:" + house, picture);
		pictures.put("target:" + stored().targetsAt(stored().destination(guild)).get(0).getId(), picture);
		start();
		assertEquals(1, named(destination(house), "icon").size());
		assertEquals(1, named(destination(guild), "icon").size());
	}

	@Test
	public void wrappedObjectNamesKeepTheControlsCentredAndRowsAligned()
	{
		RouteBook book = stored();
		String name = "Ornate rejuvenation pool with a long name";
		book.getTargets().get(0).setName(name);
		pictures.put("target:" + book.getTargets().get(0).getId(),
			new BufferedImage(20, 20, BufferedImage.TYPE_INT_ARGB));
		config.put(Routes.CONFIG_KEY, gson.toJson(book));
		start();
		panel.setSize(new Dimension(PluginPanel.PANEL_WIDTH, panel.getPreferredSize().height));
		layout(panel);
		JCheckBox enabled = checkbox(guild, name);
		assertTrue(enabled.getHeight() >= 2 * enabled.getFontMetrics(enabled.getFont()).getHeight());
		assertTrue(enabled.getWidth() >= enabled.getPreferredSize().width);
		assertEquals(JCheckBox.CENTER, enabled.getVerticalAlignment());
		assertEquals(JCheckBox.CENTER, enabled.getVerticalTextPosition());
		assertEquals(enabled.getX(), checkbox(guild, "Bank booth (2)").getX());
		assertTrue(checkbox(house, "Digsite pendant").getX() < enabled.getX());

		Container row = enabled.getParent();
		JLabel icon = (JLabel) named(row, "icon").get(0);
		assertEquals(JLabel.CENTER, icon.getVerticalAlignment());
		assertEquals(row.getHeight(), icon.getHeight());
		for (String action : List.of("style", "remove"))
		{
			AbstractButton button = button(row, action, 0);
			assertTrue(button.getWidth() > 0);
			int centre = SwingUtilities.convertPoint(button, 0, button.getHeight() / 2, row).y;
			assertTrue(Math.abs(centre - row.getHeight() / 2) <= 1);
		}
		assertTrue(enabled.getToolTipText().contains(name));
	}

	private static void layout(Container container)
	{
		container.doLayout();
		for (Component child : container.getComponents())
		{
			if (child instanceof Container)
			{
				layout((Container) child);
			}
		}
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
	public void resetLandingsAsksFirstAndKeepsTheTargets()
	{
		ui.confirm = false;
		menuItem(guild, "reset").doClick();
		assertEquals(2, stored().destination(guild).arrivals());

		ui.confirm = true;
		menuItem(guild, "reset").doClick();
		Destination g = stored().destination(guild);
		assertEquals(0, g.arrivals());
		assertEquals(List.of("Shelves", "Bank booth", "Digsite pendant"), storedTargetNames());
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));
	}

	@Test
	public void deleteAsksFirst()
	{
		AbstractButton delete = menuItem(house, "forget");
		assertEquals("Delete", delete.getText());
		assertEquals(8, delete.getIconTextGap());
		ui.confirm = false;
		delete.doClick();
		assertEquals(2, stored().getDestinations().size());

		ui.confirm = true;
		menuItem(house, "forget").doClick();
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

		menuItem(house, "forget").doClick();
		menuItem(guild, "forget").doClick();
		assertTrue(stored().getDestinations().isEmpty());

		button(panel, "import", 0).doClick();
		assertEquals(before, config.get(Routes.CONFIG_KEY));
		assertEquals("Farming Guild", shownName(guild));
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
		assertEquals("Farming Guild", shownName(guild));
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
		button(destination(guild), "highlightColor", 0).doClick();
		assertEquals(Color.CYAN, ui.initial);
		assertEquals("Default (Show)", combo(guild, "showLabel").getSelectedItem());
		assertEquals("Default (Center)", combo(guild, "labelPosition").getSelectedItem());
		assertTrue(named(destination(guild), "highlightColorReset").isEmpty());
	}

	@Test
	public void hiddenLabelsHideTheLabelSettings()
	{
		openStyle(guild, 0);
		combo(guild, "showLabel").setSelectedItem("Hide");
		assertTrue(named(destination(guild), "labelColor").isEmpty());
		assertTrue(named(destination(guild), "labelPosition").isEmpty());

		combo(guild, "showLabel").setSelectedIndex(0);
		assertEquals(1, named(destination(guild), "labelPosition").size());

		defaults.setShowLabel(false);
		panel.redraw();
		assertEquals("Default (Hide)", combo(guild, "showLabel").getSelectedItem());
		assertTrue(named(destination(guild), "labelPosition").isEmpty());

		combo(guild, "showLabel").setSelectedItem("Show");
		assertEquals(1, named(destination(guild), "labelColor").size());
	}

	@Test
	public void defaultsFollowThePluginSettings()
	{
		openStyle(guild, 0);
		defaults.setHighlightColor(Color.MAGENTA.getRGB());
		defaults.setLabelPosition(LabelPosition.TOP);
		panel.redraw();
		button(destination(guild), "highlightColor", 0).doClick();
		assertEquals(Color.MAGENTA, ui.initial);
		assertEquals("Default (Top)", combo(guild, "labelPosition").getSelectedItem());
		assertEquals(new Style(), stored().getTargets().get(0).getStyle());
	}

	@Test
	public void styleChangesAreStoredPerTargetAndKeepTheRoute()
	{
		openStyle(guild, 1);
		ui.picked = new Color(255, 0, 0, 100);
		button(destination(guild), "highlightColor", 0).doClick();
		assertTrue(ui.pickedWithAlpha);
		combo(guild, "labelPosition").setSelectedItem(LabelPosition.LEFT);
		combo(guild, "showLabel").setSelectedItem("Hide");

		Style bank = stored().getTargets().get(1).getStyle();
		assertEquals(Integer.valueOf(new Color(255, 0, 0, 100).getRGB()), bank.getHighlightColor());
		assertEquals(Boolean.FALSE, bank.getShowLabel());
		assertNull(bank.getLabelColor());
		assertEquals(LabelPosition.LEFT, bank.getLabelPosition());
		assertEquals(new Style(), stored().getTargets().get(0).getStyle());
		assertEquals(0, routesChanged);

		// Still open after the refreshes, showing what was stored.
		assertEquals("Hide", combo(guild, "showLabel").getSelectedItem());
		combo(guild, "showLabel").setSelectedItem("Show");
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
		combo(guild, "showLabel").setSelectedIndex(0);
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
		assertEquals("Default (Show)", combo(guild, "showLabel").getSelectedItem());
	}

	/** An entry of the destination's "more" menu. */
	private AbstractButton menuItem(int destination, String name)
	{
		JButton menu = (JButton) named(destination(destination), "menu").get(0);
		return (AbstractButton) named(menu.getComponentPopupMenu(), name).get(0);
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

	/** The name as shown, without the markup that wraps it. */
	private String shownName(int id)
	{
		return ((JLabel) named(destination(id), "name").get(0)).getText().replaceAll("<[^>]*>", "")
			.replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
	}

	private List<String> targetNames(int id)
	{
		List<String> out = new ArrayList<>();
		for (Component c : named(destination(id), "enabled"))
		{
			out.add(c.getAccessibleContext().getAccessibleName());
		}
		return out;
	}

	private JCheckBox checkbox(int id, String text)
	{
		for (Component c : named(destination(id), "enabled"))
		{
			if (text.equals(c.getAccessibleContext().getAccessibleName()))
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
