package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.Arrival;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.ObjectSnapshot;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.TargetSet;
import com.theholywaffle.prehover.route.Tile;
import com.theholywaffle.prehover.route.Style;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.swing.AbstractButton;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.border.CompoundBorder;
import net.runelite.api.Client;
import net.runelite.api.WorldView;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.util.Text;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
	private final Style defaults = new Style(Color.CYAN.getRGB(), true, Color.WHITE.getRGB(), LabelPosition.CENTER,
		null, false, ReadySound.CHIME_1);
	/** Sounds the panel played, as the player picked them. */
	private final List<ReadySound> heard = new ArrayList<>();
	/** How often the panel asked for the custom sound's file. */
	private int customPicks;
	/** Whether asking for it picks none: cancelled, or a file that can't play. */
	private boolean customNotPicked;
	/** Whether a custom sound from before still plays. */
	private boolean customKept;
	private final Map<String, Image> pictures = new HashMap<>();
	private int routesChanged;
	private boolean unseen;
	private PreHoverPanel panel;
	private PanelActions actions;
	/** What's to run on the Swing thread, while a test holds it back; null to run it in place. */
	private Queue<Runnable> heldSwing;
	private Routes routes;
	private int guild;
	private int house;

	private static class FakeUi implements PreHoverPanel.Ui
	{
		boolean confirm = true;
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
		public String ask(Component parent, String question, String initial)
		{
			asked = initial;
			return answer;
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

	/**
	 * Builds the panel, actions and routes the way the plugin's startUp does, on the stored config. The panel is open,
	 * unless the one before was closed.
	 */
	private void start()
	{
		boolean open = panel == null || panel.isOpen();
		ConfigManager configManager = Fixtures.configManager();
		when(configManager.getConfiguration(PreHoverConfig.GROUP, Routes.CONFIG_KEY))
			.thenAnswer(i -> config.get(Routes.CONFIG_KEY));
		doAnswer(i -> config.put(i.getArgument(1), i.getArgument(2)))
			.when(configManager).setConfiguration(eq(PreHoverConfig.GROUP), anyString(), anyString());
		actions = new PanelActions(gson, Runnable::run, this::onSwing, () -> routesChanged++,
			b -> pictures, unseen -> this.unseen = unseen);
		PreHoverPanel.Sounds sounds = new PreHoverPanel.Sounds()
		{
			@Override
			public void preview(ReadySound sound)
			{
				heard.add(sound);
			}

			@Override
			public void chooseCustom(Component parent, boolean replacing, Runnable notPicked)
			{
				customPicks++;
				// As ReadySounds decides.
				if (customNotPicked && (!replacing || !customKept))
				{
					notPicked.run();
				}
			}
		};
		panel = new PreHoverPanel(actions, ui, () -> defaults.copy(), sounds,
			() -> !"false".equals(config.get(PreHoverConfig.GUIDE_KEY)), () ->
			{
				// As the plugin's settings change, which redraws the panel.
				config.put(PreHoverConfig.GUIDE_KEY, "false");
				panel.redraw();
			});
		Client client = mock(Client.class);
		when(client.getTopLevelWorldView()).thenReturn(mock(WorldView.class));
		routes = new Routes(client, null, configManager, gson, null, actions::refresh, a -> { }, Runnable::run,
			Runnable::run);
		actions.attach(routes, panel);
		actions.refresh();
		if (open)
		{
			panel.onActivate();
		}
	}

	private void onSwing(Runnable task)
	{
		if (heldSwing == null)
		{
			task.run();
		}
		else
		{
			heldSwing.add(task);
		}
	}

	private RouteBook stored()
	{
		return RouteBook.fromJson(gson, config.get(Routes.CONFIG_KEY));
	}

	@Test
	public void aNewLandingIsSavedWithoutRebuildingThePanel()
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
		assertTrue(named(panel, "export").isEmpty() && named(panel, "import").isEmpty());

		BufferedImage updated = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		updated.setRGB(1, 1, Color.RED.getRGB());
		pictures.put(icon, updated);
		routes.save();
		assertNotSame(row, destination(house));
	}

	@Test
	public void aLandingLeavesAClosedPanelAloneUntilItOpens()
	{
		panel.onDeactivate();
		Container row = destination(house);
		routes.getBook().destination(house).setName("Rimmington");
		routes.save();
		assertSame(row, destination(house));
		assertEquals("Rimmington", stored().destination(house).getName());

		panel.onActivate();
		assertEquals("Rimmington", shownName(house));
	}

	@Test
	public void anotherProfilesRoutesLeaveNoOldRowsInAClosedPanel()
	{
		panel.onDeactivate();
		assertNotNull(destination(house));
		actions.attach(Fixtures.routes(null, null, Fixtures.configManager(), gson), panel);
		assertNull(destination(house));
	}

	@Test
	public void routesSentBeforeThePanelReopenedDontKeepItFromTheSuggestions()
	{
		heldSwing = new ArrayDeque<>();
		routes.save();
		panel.onDeactivate();
		Target t = routes.getBook().getTargets().get(0);
		t.setState(Target.State.SUGGESTED);
		t.setSeen(false);
		panel.onActivate();
		while (!heldSwing.isEmpty())
		{
			heldSwing.remove().run();
		}
		assertEquals(1, named(panel, "suggestion").size());
		assertTrue(stored().target(t.getId()).isSeen());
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
		targetMenuItem(house, 0, "remove").doClick();
		assertNull(destination(house));
		assertEquals("House", stored().destination(house).getName());

		targetMenuItem(guild, 0, "remove").doClick();
		targetMenuItem(guild, 0, "remove").doClick();
		assertNull(destination(guild));
		assertEquals(2, stored().getDestinations().size());
	}

	@Test
	public void destinationsArrivedAtMostComeFirst()
	{
		assertEquals(List.of("Farming Guild", "House"), shownNames());
		for (int tick = 5; tick < 7; tick++)
		{
			routes.landed(new Arrival(List.of(HOUSE), null, new Tile(1922, 7051, 2), tick, Arrival.Reason.LOADING, 4,
				null, 0));
		}
		assertEquals(List.of("House", "Farming Guild"), shownNames());
	}

	private List<String> shownNames()
	{
		return named(panel, "name").stream().map(c -> text((JLabel) c)).collect(Collectors.toList());
	}

	@Test
	public void searchFiltersPlacesAndObjectsByLettersInOrder() throws Exception
	{
		IconTextField search = (IconTextField) named(panel, "search").get(0);
		assertTrue(search.isVisible());
		type(search, "frm gld");
		assertEquals(List.of("Farming Guild"), shownNames());
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));

		type(search, "BNK bth");
		assertEquals(List.of("Farming Guild"), shownNames());
		assertTrue(checkbox(guild, "Bank booth (2)").getText().contains(">B</span>a<span"));
		assertEquals(List.of("Bank booth (2)"), targetNames(guild));
		assertTrue(named(panel, "guide").isEmpty());

		type(search, "pendant");
		assertEquals(List.of("House"), shownNames());

		// Better matches first, before more arrivals.
		type(search, "d");
		assertEquals(List.of("House", "Farming Guild"), shownNames());

		type(search, "zzz");
		assertTrue(shownNames().isEmpty());
		assertEquals(1, named(panel, "hint").size());

		type(search, "");
		assertEquals(List.of("Farming Guild", "House"), shownNames());
		tab("suggested");
		assertFalse(search.isVisible());
	}

	/** The field insists on the Swing thread. */
	private static void type(IconTextField field, String text) throws Exception
	{
		SwingUtilities.invokeAndWait(() -> field.setText(text));
	}

	@Test
	public void theLastArrivalIsMarked()
	{
		assertFalse(isLast(guild) || isLast(house));
		routes.landed(new Arrival(List.of(HOUSE), null, new Tile(1922, 7051, 2), 5, Arrival.Reason.LOADING, 4, null, 0));
		assertTrue(isLast(house));
		assertFalse(isLast(guild));
		routes.landed(new Arrival(List.of(CAPE), null, new Tile(1248, 3726, 0), 6, Arrival.Reason.LOADING, 3, null, 0));
		assertTrue(isLast(guild));
		assertFalse(isLast(house));
		assertTrue(((JLabel) named(destination(guild), "name").get(0)).getToolTipText().contains("Last used"));
	}

	private boolean isLast(int destination)
	{
		return ((JComponent) destination(destination)).getBorder() instanceof CompoundBorder;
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
		AbstractButton menu = button(row, "targetMenu", 0);
		assertTrue(menu.getWidth() > 0);
		int centre = SwingUtilities.convertPoint(menu, 0, menu.getHeight() / 2, row).y;
		assertTrue(Math.abs(centre - row.getHeight() / 2) <= 1);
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
		assertEquals(Target.State.OFF, stored().getTargets().get(0).getState());
		assertFalse(checkbox(guild, "Shelves").isSelected());
		assertEquals(1, routesChanged);
		assertTrue(stored().targetsAt(stored().destination(guild)).stream().noneMatch(t -> t.getName().equals("Shelves")));

		checkbox(guild, "Shelves").doClick();
		assertEquals(Target.State.ON, stored().getTargets().get(0).getState());
		assertTrue(checkbox(guild, "Shelves").isSelected());
	}

	@Test
	public void removingTwiceBeforeTheRefreshRemovesOnlyThatTarget()
	{
		AbstractButton remove = targetMenuItem(guild, 0, "remove");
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
	public void aTargetsSoundCanBeTurnedOffOrPickedAndIsPlayedAsItsPicked()
	{
		openStyle(guild, 1);
		assertEquals("Default (Off)", combo(guild, "sound").getSelectedItem());

		combo(guild, "sound").setSelectedItem(ReadySound.TINKLE);
		Style bank = stored().getTargets().get(1).getStyle();
		assertEquals(Boolean.TRUE, bank.getPlaySound());
		assertEquals(ReadySound.TINKLE, bank.getSound());
		assertEquals(ReadySound.TINKLE, combo(guild, "sound").getSelectedItem());
		assertEquals(List.of(ReadySound.TINKLE), heard);

		combo(guild, "sound").setSelectedItem("Off");
		bank = stored().getTargets().get(1).getStyle();
		assertEquals(Boolean.FALSE, bank.getPlaySound());
		assertNull(bank.getSound());
		assertEquals("Off", combo(guild, "sound").getSelectedItem());
		assertEquals(List.of(ReadySound.TINKLE), heard);

		defaults.setPlaySound(true);
		defaults.setSound(ReadySound.CHIME_3);
		panel.redraw();
		combo(guild, "sound").setSelectedIndex(0);
		assertEquals("Default (Chime 3)", combo(guild, "sound").getSelectedItem());
		assertEquals(new Style(), stored().getTargets().get(1).getStyle());
		assertEquals(List.of(ReadySound.TINKLE, ReadySound.CHIME_3), heard);
	}

	@Test
	public void pickingCustomAsksForItsFileAndItsButtonAsksAgain()
	{
		openStyle(guild, 1);
		assertTrue(named(destination(guild), "customSound").isEmpty());

		combo(guild, "sound").setSelectedItem(ReadySound.CUSTOM);
		assertEquals(ReadySound.CUSTOM, stored().getTargets().get(1).getStyle().getSound());
		assertEquals(1, customPicks);
		assertTrue(heard.isEmpty());

		button(destination(guild), "customSound", 0).doClick();
		assertEquals(2, customPicks);

		combo(guild, "sound").setSelectedItem("Off");
		assertTrue(named(destination(guild), "customSound").isEmpty());
		assertEquals(2, customPicks);
	}

	@Test
	public void customNotPickedPutsBackTheSoundBeforeEvenWithOneFromBefore()
	{
		openStyle(guild, 1);
		combo(guild, "sound").setSelectedItem(ReadySound.TINKLE);
		customNotPicked = true;
		// Picking Custom asks for a file now, even with one from before.
		customKept = true;

		combo(guild, "sound").setSelectedItem(ReadySound.CUSTOM);
		assertEquals(1, customPicks);
		assertEquals(ReadySound.TINKLE, stored().getTargets().get(1).getStyle().getSound());
		assertEquals(ReadySound.TINKLE, combo(guild, "sound").getSelectedItem());

		combo(guild, "sound").setSelectedIndex(0);
		combo(guild, "sound").setSelectedItem(ReadySound.CUSTOM);
		assertEquals(new Style(), stored().getTargets().get(1).getStyle());
		assertEquals("Default (Off)", combo(guild, "sound").getSelectedItem());
	}

	@Test
	public void anotherFileNotPickedKeepsTheCustomSoundUnlessItsGone()
	{
		openStyle(guild, 1);
		combo(guild, "sound").setSelectedItem(ReadySound.CUSTOM);
		customNotPicked = true;
		customKept = true;

		// Cancelled with one from before: it keeps that one.
		button(destination(guild), "customSound", 0).doClick();
		assertEquals(ReadySound.CUSTOM, stored().getTargets().get(1).getStyle().getSound());

		customKept = false;
		button(destination(guild), "customSound", 0).doClick();
		assertEquals(new Style(), stored().getTargets().get(1).getStyle());
		assertTrue(named(destination(guild), "customSound").isEmpty());
	}

	@Test
	public void aTargetFollowingACustomDefaultCanPickItsFileButPickingDefaultDoesntAsk()
	{
		defaults.setPlaySound(true);
		defaults.setSound(ReadySound.CUSTOM);
		openStyle(guild, 1);
		assertEquals("Default (Custom)", combo(guild, "sound").getSelectedItem());
		assertEquals(1, named(destination(guild), "customSound").size());

		combo(guild, "sound").setSelectedItem(ReadySound.BELL);
		combo(guild, "sound").setSelectedIndex(0);
		assertEquals(0, customPicks);
		assertEquals(List.of(ReadySound.BELL, ReadySound.CUSTOM), heard);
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
	public void aLabelReplacesTheNameUntilReset()
	{
		openStyle(guild, 1);
		JTextField field = (JTextField) named(destination(guild), "labelText").get(0);
		assertEquals("Bank booth", field.getText());
		assertTrue(named(destination(guild), "labelTextReset").isEmpty());
		field.setText("  Bank  ");
		field.postActionEvent();

		assertEquals("Bank", stored().getTargets().get(1).getStyle().getLabel());
		assertEquals("Bank booth", stored().getTargets().get(1).getName());
		assertEquals(List.of("Shelves", "Bank (2)"), targetNames(guild));
		assertEquals(0, routesChanged);

		button(destination(guild), "labelTextReset", 0).doClick();
		assertNull(stored().getTargets().get(1).getStyle().getLabel());
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));

		field = (JTextField) named(destination(guild), "labelText").get(0);
		field.setText("Bank");
		field.postActionEvent();
		field = (JTextField) named(destination(guild), "labelText").get(0);
		field.setText(" ");
		field.postActionEvent();
		assertEquals(new Style(), stored().getTargets().get(1).getStyle());
		assertEquals("Bank booth", ((JTextField) named(destination(guild), "labelText").get(0)).getText());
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

	@Test
	public void theGuideShowsUntilHiddenAndComesBackFromTheSettings()
	{
		assertEquals(1, named(panel, "guide").size());
		button(panel, "hideGuide", 0).doClick();
		assertEquals("false", config.get(PreHoverConfig.GUIDE_KEY));
		assertTrue(named(panel, "guide").isEmpty());
		tab("suggested");
		tab("shown");
		assertTrue(named(panel, "guide").isEmpty());

		config.put(PreHoverConfig.GUIDE_KEY, "true");
		panel.redraw();
		assertEquals(1, named(panel, "guide").size());
		tab("suggested");
		assertTrue(named(panel, "guide").isEmpty());
	}

	/** Turns a stored target into a suggestion learning made, and restarts on that. */
	private void suggest(int target, boolean seen)
	{
		RouteBook book = stored();
		Target t = book.target(target);
		t.setState(Target.State.SUGGESTED);
		t.setSource(Target.Source.LEARNED);
		t.setSeen(seen);
		config.put(Routes.CONFIG_KEY, gson.toJson(book));
		start();
	}

	private int targetId(int index)
	{
		return stored().getTargets().get(index).getId();
	}

	private void tab(String name)
	{
		Component tab = named(panel, "tab:" + name).get(0);
		for (MouseListener l : tab.getMouseListeners())
		{
			l.mousePressed(new MouseEvent(tab, MouseEvent.MOUSE_PRESSED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1));
		}
	}

	/** Opens the hidden section folded below the suggestions. */
	private void openHidden()
	{
		tab("suggested");
		assertTrue(named(panel, "hidden").isEmpty() && named(panel, "unmute").isEmpty()
			&& named(panel, "unhide").isEmpty());
		button(panel, "hiddenSection", 0).doClick();
	}

	private String tabText(String name)
	{
		return ((JLabel) named(panel, "tab:" + name).get(0)).getText();
	}

	@Test
	public void suggestionsWaitUnderSuggestedUntilAddedOrDismissed()
	{
		int shelves = targetId(0);
		int booth = targetId(1);
		suggest(shelves, false);
		suggest(booth, false);
		tab("shown");
		assertEquals(List.of("Digsite pendant"), named(panel, "enabled").stream()
			.map(c -> c.getAccessibleContext().getAccessibleName()).collect(Collectors.toList()));
		assertNull(destination(guild));
		assertEquals("Suggested (2)", tabText("suggested"));

		tab("suggested");
		assertEquals(2, named(destination(guild), "suggestion").size());
		button(destination(guild), "add", 0).doClick();
		assertEquals(Target.State.ON, stored().target(shelves).getState());
		assertEquals("Suggested (1)", tabText("suggested"));
		button(destination(guild), "hide", 0).doClick();
		assertEquals(Target.State.HIDDEN, stored().target(booth).getState());
		assertEquals("Suggested", tabText("suggested"));
		assertEquals(1, named(panel, "hint").size());

		tab("shown");
		assertEquals(List.of("Shelves"), targetNames(guild));
	}

	@Test
	public void theTabNoteLinesUpWithTheBoxesBelowIt()
	{
		suggest(targetId(0), true);
		tab("suggested");
		panel.setSize(new Dimension(PluginPanel.PANEL_WIDTH, panel.getPreferredSize().height));
		layout(panel);
		Component intro = named(panel, "intro").get(0);
		int left = SwingUtilities.convertPoint(intro, 0, 0, panel).x;
		assertEquals(SwingUtilities.convertPoint(destination(guild), 0, 0, panel).x, left);
		assertTrue(left + intro.getWidth() <= PluginPanel.PANEL_WIDTH);
	}

	@Test
	public void dismissForgetsASuggestion()
	{
		int shelves = targetId(0);
		suggest(shelves, true);
		tab("suggested");
		button(destination(guild), "dismiss", 0).doClick();
		assertNull(stored().target(shelves));
		assertEquals(1, named(panel, "hint").size());
		assertTrue(named(panel, "hiddenSection").isEmpty());
	}

	@Test
	public void dismissAllForgetsEverySuggestion()
	{
		suggest(targetId(0), true);
		suggest(targetId(2), true);
		tab("suggested");
		button(panel, "dismissAll", 0).doClick();
		assertEquals(List.of("Bank booth"), storedTargetNames());
	}

	@Test
	public void openingThePanelWithUnseenSuggestionsShowsThemAndMarksThemSeen()
	{
		panel.onDeactivate();
		suggest(targetId(0), false);
		assertTrue(unseen);
		panel.onActivate();
		assertEquals(1, named(panel, "suggestion").size());
		assertTrue(stored().getTargets().get(0).isSeen());
		assertFalse(unseen);
		panel.onDeactivate();

		tab("shown");
		panel.onActivate();
		assertTrue(named(panel, "suggestion").isEmpty());
	}

	@Test
	public void hiddenTargetsWaitUnderHiddenAndComeBackOn()
	{
		int shelves = targetId(0);
		targetMenuItem(guild, 0, "hide").doClick();
		assertEquals(Target.State.HIDDEN, stored().target(shelves).getState());
		assertEquals(List.of("Bank booth (2)"), targetNames(guild));

		openHidden();
		assertTrue(text((JLabel) named(panel, "intro").get(0)).contains("suggested again"));
		assertEquals(1, named(panel, "hidden").size());
		button(destination(guild), "restore", 0).doClick();
		assertEquals(Target.State.ON, stored().target(shelves).getState());
		assertEquals(1, named(panel, "hint").size());
	}

	@Test
	public void hiddenIsFoldedBelowTheSuggestionsAndStaysOpen()
	{
		targetMenuItem(guild, 0, "hide").doClick();
		menuItem(house, "mute").doClick();
		tab("suggested");
		assertEquals(1, named(panel, "hint").size());
		AbstractButton section = button(panel, "hiddenSection", 0);
		assertEquals("Hidden (2)", section.getText());
		assertNull(destination(guild));

		section.doClick();
		assertEquals(1, named(panel, "hidden").size());
		assertEquals(1, named(panel, "unmute").size());
		routes.save();
		assertEquals(1, named(panel, "hidden").size());

		button(panel, "hiddenSection", 0).doClick();
		assertTrue(named(panel, "hidden").isEmpty());
		assertTrue(named(panel, "tab:hidden").isEmpty());

		button(panel, "hiddenSection", 0).doClick();
		tab("shown");
		tab("suggested");
		assertTrue(named(panel, "hidden").isEmpty());
		button(panel, "hiddenSection", 0).doClick();
		panel.onDeactivate();
		panel.onActivate();
		assertTrue(named(panel, "hidden").isEmpty());
	}

	@Test
	public void stopSuggestionsAtADestinationAndResumeFromHidden()
	{
		AbstractButton mute = menuItem(guild, "mute");
		assertTrue(mute.isSelected());
		mute.doClick();
		assertTrue(stored().destination(guild).isMuted());
		assertFalse(menuItem(guild, "mute").isSelected());

		openHidden();
		button(destination(guild), "unmute", 0).doClick();
		assertFalse(stored().destination(guild).isMuted());
		assertNull(destination(guild));
	}

	@Test
	public void hideADestinationAndShowItAgainFromHidden()
	{
		AbstractButton hide = menuItem(guild, "hideDestination");
		assertEquals("Hide", hide.getText());
		hide.doClick();
		assertTrue(stored().destination(guild).isHidden());
		assertTrue(stored().targetsAt(stored().destination(guild)).isEmpty());
		assertEquals(1, routesChanged);
		assertNull(destination(guild));

		openHidden();
		assertEquals("Show again", menuItem(guild, "hideDestination").getText());
		button(destination(guild), "unhide", 0).doClick();
		assertFalse(stored().destination(guild).isHidden());
		assertEquals(2, stored().targetsAt(stored().destination(guild)).size());
		tab("shown");
		assertEquals(List.of("Shelves", "Bank booth (2)"), targetNames(guild));
	}

	@Test
	public void suggestionsAtAHiddenDestinationWaitOutOfSight()
	{
		suggest(targetId(0), false);
		RouteBook book = stored();
		book.destination(guild).setHidden(true);
		config.put(Routes.CONFIG_KEY, gson.toJson(book));
		start();
		assertEquals("Suggested", tabText("suggested"));
		assertFalse(unseen);
	}

	@Test
	public void setsShowOnceMadeAndTurnTheirTargetsOnAndOff()
	{
		assertFalse(named(panel, "sets").get(0).isVisible());
		ui.answer = " Bossing ";
		targetMenuItem(guild, 1, "newSet").doClick();
		TargetSet bossing = stored().getSets().get(0);
		assertEquals("Bossing", bossing.getName());
		assertEquals(Set.of(bossing.getId()), stored().getTargets().get(1).getSets());
		assertTrue(named(panel, "sets").get(0).isVisible());
		assertEquals(1, routesChanged);

		JToggleButton chip = (JToggleButton) named(panel, "set:" + bossing.getId()).get(0);
		assertTrue(chip.isSelected());
		chip.doClick();
		assertFalse(stored().getSets().get(0).isOn());
		assertEquals(List.of("Shelves"), stored().targetsAt(stored().destination(guild)).stream()
			.map(Target::getName).collect(Collectors.toList()));
		JCheckBox booth = checkbox(guild, "Bank booth (2)");
		assertTrue(booth.isSelected());
		assertTrue(booth.getToolTipText().contains("its sets are off"));
		assertEquals(2, routesChanged);

		AbstractButton in = targetMenuItem(guild, 0, "set:" + bossing.getId());
		assertFalse(in.isSelected());
		in.doClick();
		assertTrue(stored().targetsAt(stored().destination(guild)).isEmpty());
		assertTrue(targetMenuItem(guild, 0, "set:" + bossing.getId()).isSelected());
		targetMenuItem(guild, 0, "set:" + bossing.getId()).doClick();
		assertTrue(stored().getTargets().get(0).getSets().isEmpty());

		ui.answer = "PvM";
		((AbstractButton) named(chip.getComponentPopupMenu(), "renameSet").get(0)).doClick();
		chip = (JToggleButton) named(panel, "set:" + bossing.getId()).get(0);
		assertEquals("PvM", chip.getText());
		((AbstractButton) named(chip.getComponentPopupMenu(), "removeSet").get(0)).doClick();
		assertTrue(stored().getSets().isEmpty());
		assertTrue(stored().getTargets().get(1).getSets().isEmpty());
		assertEquals(2, stored().targetsAt(stored().destination(guild)).size());
		assertFalse(named(panel, "sets").get(0).isVisible());
	}

	@Test
	public void aClickOnTheHeaderFoldsADestination()
	{
		Component header = named(destination(guild), "header").get(0);
		MouseEvent click = new MouseEvent(header, MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1);
		for (MouseListener l : header.getMouseListeners())
		{
			l.mouseClicked(click);
		}
		assertTrue(targetNames(guild).isEmpty());
		assertEquals("Farming Guild (2)", shownName(guild));
		// Kept across refreshes.
		routes.save();
		assertTrue(targetNames(guild).isEmpty());

		header = named(destination(guild), "header").get(0);
		for (MouseListener l : header.getMouseListeners())
		{
			l.mouseClicked(click);
		}
		assertEquals(2, targetNames(guild).size());
	}

	@Test
	public void destinationsOfTheSameNameSayWhereTheyStart()
	{
		RouteBook book = stored();
		ClickKey valleyTree = new ClickKey(ClickKey.Kind.OBJECT, 30920, "Use", new Tile(3760, 3758, 0));
		ClickKey hillTree = new ClickKey(ClickKey.Kind.OBJECT, 30920, "Use", new Tile(3764, 3879, 1));
		ClickKey meadow = new ClickKey(ClickKey.Kind.PICK, 0, "Mushroom Meadow", null);
		book.record(List.of(hillTree, new ClickKey(ClickKey.Kind.PICK, 0, "Verdant Valley", null)), null, null,
			new Tile(3758, 3756, 0), 2).setName("Magic Mushtree > Verdant Valley");
		Destination a = book.record(List.of(valleyTree, meadow), null, null, new Tile(3676, 3871, 0), 2);
		Destination b = book.record(List.of(hillTree, meadow), null, null, new Tile(3676, 3872, 0), 2);
		for (Destination d : List.of(a, b))
		{
			d.setName("Magic Mushtree > Mushroom Meadow");
			book.addManual(d, "Redwood birdhouse", List.of(new ObjectSnapshot(30568, new Tile(3677, 3882, 0))));
		}
		config.put(Routes.CONFIG_KEY, gson.toJson(book));
		start();
		assertEquals("from Verdant Valley", shownOrigin(a.getId()));
		assertEquals("Magic Mushtree > Mushroom Meadow", shownName(a.getId()));
		assertNull(shownOrigin(b.getId()));
		assertNull(shownOrigin(guild));
	}

	/** An entry of the destination's "more" menu. */
	private AbstractButton menuItem(int destination, String name)
	{
		JButton menu = (JButton) named(destination(destination), "menu").get(0);
		return (AbstractButton) named(menu.getComponentPopupMenu(), name).get(0);
	}

	private void openStyle(int destination, int target)
	{
		targetMenuItem(destination, target, "style").doClick();
	}

	/** An entry of a target's "more" menu, by the target's place among its destination's. */
	private AbstractButton targetMenuItem(int destination, int target, String name)
	{
		JButton menu = (JButton) named(destination(destination), "targetMenu").get(target);
		return (AbstractButton) named(menu.getComponentPopupMenu(), name).get(0);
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
		return text((JLabel) named(destination(id), "name").get(0));
	}

	private String shownOrigin(int id)
	{
		List<Component> origin = named(destination(id), "origin");
		return origin.isEmpty() ? null : text((JLabel) origin.get(0));
	}

	private static String text(JLabel label)
	{
		return Text.removeTags(label.getText()).replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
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
			if (c instanceof JMenu)
			{
				out.addAll(named(((JMenu) c).getPopupMenu(), name));
			}
			else if (c instanceof Container)
			{
				out.addAll(named((Container) c, name));
			}
		}
		return out;
	}
}
