package com.theholywaffle.prehover;

import com.google.common.html.HtmlEscapers;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Style;
import com.theholywaffle.prehover.route.Target;
import com.theholywaffle.prehover.route.TargetSet;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.Value;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.ColorJButton;
import net.runelite.client.ui.components.IconTextField;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.ui.components.materialtabs.MaterialTab;
import net.runelite.client.ui.components.materialtabs.MaterialTabGroup;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ColorUtil;

/**
 * The player's targets per destination on one tab; the suggestions learning made, with what they hid folded below,
 * on the other; the sets above them. Runs on the Swing thread; it shows a copy of the routes and hands every change to
 * {@link Actions}.
 */
class PreHoverPanel extends PluginPanel
{
	private static final long serialVersionUID = 1L;
	private static final String DEFAULT = "Default";
	private static final String OFF = "Off";
	/** Pictures are scaled to fit this square, in px. */
	private static final int ICON = 20;
	/** Room for a destination's name beside its picture and menu button, in px. */
	private static final int NAME_WIDTH = PluginPanel.PANEL_WIDTH - 2 * 10 - 2 * 6 - ICON - 4 - 20 - 4 - 2;
	/** A target also has the checkbox indicator beside its name. */
	private static final int TARGET_NAME_WIDTH = NAME_WIDTH - 22;
	/** A hidden target has a Restore button instead of a checkbox. */
	private static final int HIDDEN_NAME_WIDTH = NAME_WIDTH - 50;
	private static final Image TRASH = trash();
	private static final Image MORE = more();
	private static final Image CROSS = cross();
	private static final Image FOLDED = chevron(false);
	private static final Image UNFOLDED = chevron(true);
	private static final List<String> GUIDE = List.of(
		"1. Objects you click first after arriving are Suggested.",
		"2. Add them there, or shift-right-click: Pre-hover.",
		"3. Hide: never suggested again.");
	private static final Map<Tab, String> TAB_TIPS = Map.of(
		Tab.SHOWN, "Your objects. Ticked ones are drawn",
		Tab.SUGGESTED, "Suggestions, and what you hid. Nothing here is drawn");
	private static final Image CHECK = check();
	/** Letters a search matched. */
	private static final String MATCH = ColorUtil.toHexColor(ColorScheme.BRAND_ORANGE);
	/** Marks the destination arrived at last, titled in its top edge; as wide at the sides as the others' padding. */
	private static final Border LAST = BorderFactory.createCompoundBorder(
		BorderFactory.createTitledBorder(BorderFactory.createLineBorder(ColorScheme.BRAND_ORANGE), "Last used",
			TitledBorder.RIGHT, TitledBorder.TOP, FontManager.getRunescapeSmallFont(), ColorScheme.BRAND_ORANGE),
		new EmptyBorder(0, 1, 1, 1));
	/** Keeps the text of items without an icon in line with those with one. */
	private static final Image BLANK = glyph(g -> { });

	enum Tab
	{
		SHOWN,
		SUGGESTED
	}

	/** Changes to the routes, carried out on the client thread. */
	interface Actions
	{
		/** The panel opened: {@link PreHoverPanel#show} it the routes, which it isn't while closed. */
		void opened();

		void setState(int targetId, Target.State state);

		/** Changes the target's current style, so changes made before the panel caught up aren't undone. */
		void restyle(int targetId, Consumer<Style> change);

		void removeTarget(int targetId);

		void resetLandings(int destinationId);

		void forget(int destinationId);

		void rename(int destinationId, String name);

		/** No suggestions at the destination, or again. */
		void setMuted(int destinationId, boolean muted);

		/** Nothing drawn or suggested at the destination, or again. */
		void setHidden(int destinationId, boolean hidden);

		/** Forgets every suggestion; the same clicks can suggest them again. */
		void dismissSuggestions();

		/** Marks every suggestion as seen in the panel. */
		void suggestionsSeen();

		/** Makes a set, with the target in it. */
		void addSet(String name, int targetId);

		void setInSet(int targetId, int setId, boolean in);

		void setSetOn(int setId, boolean on);

		void renameSet(int setId, String name);

		void removeSet(int setId);

	}

	/** Dialogs. */
	interface Ui
	{
		boolean confirm(Component parent, String question);

		/** Calls {@code chosen} with the colour picked once the picker closes. */
		void pickColor(Component parent, Color initial, String title, boolean alpha, Consumer<Color> chosen);

		/** Null when cancelled. */
		String ask(Component parent, String question, String initial);
	}

	/** Lets the player hear a sound picked for a target, and pick the custom one. Swing thread. */
	interface Sounds
	{
		void preview(ReadySound sound);

		/**
		 * Asks for the WAV the custom sound plays, and plays it. When none that plays is picked, {@code notPicked}
		 * runs to put back what was picked before: always when Custom was just picked, only when there's no custom
		 * sound left when {@code replacing} it.
		 */
		void chooseCustom(Component parent, boolean replacing, Runnable notPicked);
	}

	static Ui swing(ColorPickerManager colorPicker)
	{
		return new Ui()
		{
			@Override
			public boolean confirm(Component parent, String question)
			{
				return JOptionPane.showConfirmDialog(parent, question, "Pre-Hover", JOptionPane.OK_CANCEL_OPTION)
					== JOptionPane.OK_OPTION;
			}

			@Override
			public void pickColor(Component parent, Color initial, String title, boolean alpha,
				Consumer<Color> chosen)
			{
				RuneliteColorPicker picker = colorPicker.create(SwingUtilities.windowForComponent(parent), initial,
					title, !alpha);
				picker.setLocationRelativeTo(parent);
				picker.setOnClose(chosen);
				picker.setVisible(true);
			}

			@Override
			public String ask(Component parent, String question, String initial)
			{
				return (String) JOptionPane.showInputDialog(parent, question, "Pre-Hover",
					JOptionPane.PLAIN_MESSAGE, null, null, initial);
			}
		};
	}

	private final Actions actions;
	private final Ui ui;
	/** The plugin's settings, as a style with every field set. */
	private final Supplier<Style> defaults;
	private final Sounds sounds;
	private final BooleanSupplier showGuide;
	/** Turns the getting-started card off in the plugin's settings, which redraws the panel. */
	private final Runnable hideGuide;
	private final JPanel sets = new JPanel();
	private final MaterialTabGroup tabGroup = new MaterialTabGroup();
	private final Map<Tab, MaterialTab> tabs = new HashMap<>();
	private final JPanel content = new JPanel();
	/** Filters the Shown tab; kept out of {@link #content} so it keeps its focus while the list redraws. */
	private final IconTextField search = new IconTextField();
	/** Targets whose style settings are open, kept across refreshes. */
	private final Set<Integer> styling = new HashSet<>();
	/** Destinations folded to their header, kept across refreshes. */
	private final Set<Integer> folded = new HashSet<>();
	/** Whether the hidden section under the suggestions is open; it folds again when the tab is opened. */
	private boolean hiddenOpen;
	private Tab tab = Tab.SHOWN;
	@Getter
	private volatile boolean open;
	/** Whether it has yet to be shown the routes as they are, since it opened. */
	private boolean opening;
	/** Called when the panel closes. */
	@Setter
	private Runnable onClose = () -> { };
	/** What the panel shows now. */
	private View view = new View(List.of(), List.of());

	/** Everything the panel shows: equal views draw the same. */
	@Value
	private static class View
	{
		List<SetRow> sets;
		/** Most arrived at first. */
		List<DestinationRow> destinations;
	}

	@Value
	private static class SetRow
	{
		int id;
		String name;
		boolean on;
	}

	@Value
	private static class DestinationRow
	{
		int id;
		String name;
		/** Where its way in starts, when another shown destination has the same name; else null. */
		String origin;
		/** The name's tooltip; null for none. */
		String wayIn;
		Picture icon;
		boolean muted;
		boolean hidden;
		/** The destination arrived at last. */
		boolean last;
		List<TargetRow> targets;
	}

	/** Everything one target's row shows, but the plugin's settings and whether its style settings are open. */
	@Value
	private static class TargetRow
	{
		int id;
		/** Its label, or else its name, with how many objects it has when more than one. */
		String name;
		/** The name it was given, which its label replaces. */
		String original;
		Target.State state;
		Target.Source source;
		Style style;
		Picture icon;
		/** IDs of the sets it's in. */
		Set<Integer> sets;
		/** On, but none of its sets is. */
		boolean hiddenBySets;
		boolean seen;

		/** Added by the player, as opposed to suggested or hidden. */
		boolean isKept()
		{
			return state == Target.State.ON || state == Target.State.OFF;
		}
	}

	/** A picture, equal to another that shows the same: the plugin may draw an unchanged one again. */
	@AllArgsConstructor
	private static final class Picture
	{
		final Image image;

		@Override
		public boolean equals(Object o)
		{
			return o instanceof Picture && sameImage(image, ((Picture) o).image);
		}

		@Override
		public int hashCode()
		{
			return image.getWidth(null);
		}
	}

	PreHoverPanel(Actions actions, Ui ui, Supplier<Style> defaults, Sounds sounds, BooleanSupplier showGuide,
		Runnable hideGuide)
	{
		this.sounds = sounds;
		this.hideGuide = hideGuide;
		this.actions = actions;
		this.ui = ui;
		this.defaults = defaults;
		this.showGuide = showGuide;
		setLayout(new BorderLayout(0, 6));
		setBorder(new EmptyBorder(10, 10, 10, 10));

		JPanel top = new JPanel();
		top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
		sets.setLayout(new GridLayout(0, 2, 4, 4));
		sets.setName("sets");
		sets.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(sets);
		for (Tab t : Tab.values())
		{
			MaterialTab material = new MaterialTab(t == Tab.SHOWN ? "Shown" : "Suggested", tabGroup, null);
			material.setName("tab:" + t.name().toLowerCase());
			material.setToolTipText(TAB_TIPS.get(t));
			material.setOnSelectEvent(() ->
			{
				tab = t;
				hiddenOpen = false;
				draw();
				return true;
			});
			tabs.put(t, material);
			tabGroup.addTab(material);
		}
		tabGroup.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(tabGroup);
		search.setName("search");
		search.setIcon(IconTextField.Icon.SEARCH);
		search.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		search.setHoverBackgroundColor(ColorScheme.DARK_GRAY_HOVER_COLOR);
		search.setPreferredSize(new Dimension(PluginPanel.PANEL_WIDTH - 2 * 10, 30));
		search.setMaximumSize(search.getPreferredSize());
		search.setAlignmentX(Component.LEFT_ALIGNMENT);
		search.setToolTipText("Find a place or object; letters may be skipped, e.g. \"frm gld\"");
		search.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				draw();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				draw();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				draw();
			}
		});
		top.add(Box.createVerticalStrut(6));
		top.add(search);
		add(top, BorderLayout.NORTH);

		content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
		add(content, BorderLayout.CENTER);
		tabGroup.select(tabs.get(Tab.SHOWN));
	}

	static String iconKey(Destination d)
	{
		return "destination:" + d.getId();
	}

	static String iconKey(Target t)
	{
		return "target:" + t.getId();
	}

	/** Opens on the suggestions while there are new ones. */
	@Override
	public void onActivate()
	{
		open = true;
		hiddenOpen = false;
		Tab before = tab;
		if (unseen() > 0)
		{
			select(Tab.SUGGESTED);
		}
		if (tab == before)
		{
			draw();
		}
		seeSuggestions();
		opening = true;
		actions.opened();
	}

	@Override
	public void onDeactivate()
	{
		open = false;
		onClose.run();
	}

	void select(Tab t)
	{
		tabGroup.select(tabs.get(t));
	}

	/** Shows the same routes again, e.g. after the plugin's settings changed. Swing thread only. */
	void redraw()
	{
		draw();
	}

	/**
	 * Shows {@code book}, a copy the panel may keep, with pictures by {@link #iconKey}, marking the destination
	 * {@code last} arrived at (null for none). Swing thread only.
	 */
	void show(RouteBook book, Map<String, Image> icons, Integer last)
	{
		View next = view(book, icons, last);
		if (!next.equals(view))
		{
			view = next;
			draw();
		}
		if (opening)
		{
			opening = false;
			if (unseen() > 0)
			{
				select(Tab.SUGGESTED);
			}
		}
		seeSuggestions();
	}

	private void seeSuggestions()
	{
		if (open && tab == Tab.SUGGESTED && unseen() > 0)
		{
			actions.suggestionsSeen();
		}
	}

	private int unseen()
	{
		return count(t -> t.getState() == Target.State.SUGGESTED && !t.isSeen());
	}

	private int count(Predicate<TargetRow> which)
	{
		int n = 0;
		for (DestinationRow d : view.getDestinations())
		{
			if (d.isHidden())
			{
				continue;
			}
			n += (int) d.getTargets().stream().filter(which).count();
		}
		return n;
	}

	private static View view(RouteBook book, Map<String, Image> icons, Integer last)
	{
		List<SetRow> sets = new ArrayList<>();
		for (TargetSet s : book.getSets())
		{
			sets.add(new SetRow(s.getId(), s.getName(), s.isOn()));
		}
		Map<Integer, List<TargetRow>> byDestination = new HashMap<>();
		for (Target t : book.getTargets())
		{
			String objects = t.getObjects().size() > 1 ? " (" + t.getObjects().size() + ")" : "";
			byDestination.computeIfAbsent(t.getDestinationId(), id -> new ArrayList<>()).add(new TargetRow(t.getId(),
				t.label() + objects, t.getName(), t.getState(), t.getSource(), t.getStyle().copy(),
				picture(icons.get(iconKey(t))), new HashSet<>(t.getSets()),
				t.getState() == Target.State.ON && !book.shown(t), t.isSeen()));
		}
		Map<String, Integer> names = new HashMap<>();
		for (Destination d : book.getDestinations())
		{
			if (byDestination.containsKey(d.getId()))
			{
				names.merge(d.getName(), 1, Integer::sum);
			}
		}
		List<Destination> mostArrivedFirst = new ArrayList<>(book.getDestinations());
		mostArrivedFirst.sort(Comparator.comparingInt(Destination::arrivals).reversed());
		List<DestinationRow> out = new ArrayList<>();
		for (Destination d : mostArrivedFirst)
		{
			List<TargetRow> targets = byDestination.getOrDefault(d.getId(), List.of());
			if (targets.isEmpty() && !d.isMuted() && !d.isHidden())
			{
				continue;
			}
			String wayIn = d.wayIn();
			String via = wayIn == null ? null : "via " + RouteBook.describe(wayIn);
			String origin = names.getOrDefault(d.getName(), 0) > 1 ? book.origin(d) : null;
			out.add(new DestinationRow(d.getId(), d.getName(), origin, via, picture(icons.get(iconKey(d))),
				d.isMuted(), d.isHidden(), last != null && last == d.getId(), targets));
		}
		return new View(sets, out);
	}

	private static Picture picture(Image image)
	{
		return image == null ? null : new Picture(image);
	}

	private void draw()
	{
		drawSets();
		int suggestions = count(t -> t.getState() == Target.State.SUGGESTED);
		tabs.get(Tab.SUGGESTED).setText(suggestions == 0 ? "Suggested" : "Suggested (" + suggestions + ")");
		content.removeAll();
		search.setVisible(tab == Tab.SHOWN && count(TargetRow::isKept) > 0);
		if (tab == Tab.SHOWN)
		{
			drawShown();
		}
		else
		{
			drawSuggested();
			drawHidden();
		}
		revalidate();
		repaint();
	}

	private void drawSets()
	{
		sets.removeAll();
		sets.setVisible(!view.getSets().isEmpty());
		for (SetRow s : view.getSets())
		{
			JToggleButton chip = new JToggleButton(s.getName(), s.isOn());
			chip.setName("set:" + s.getId());
			chip.setFont(FontManager.getRunescapeSmallFont());
			chip.setFocusPainted(false);
			chip.setForeground(s.isOn() ? ColorScheme.BRAND_ORANGE : ColorScheme.MEDIUM_GRAY_COLOR);
			chip.setToolTipText("<html>" + escape(s.getName()) + (s.isOn() ? " is on" : " is off")
				+ ". Objects in no set always show.<br>Right-click to rename or delete.</html>");
			chip.addActionListener(e -> actions.setSetOn(s.getId(), chip.isSelected()));
			JPopupMenu menu = new JPopupMenu();
			JMenuItem rename = item("Rename", null);
			rename.setName("renameSet");
			rename.addActionListener(e ->
			{
				String chosen = ui.ask(this, "Name", s.getName());
				if (chosen != null && !chosen.isBlank())
				{
					actions.renameSet(s.getId(), chosen.trim());
				}
			});
			JMenuItem delete = item("Delete", TRASH);
			delete.setName("removeSet");
			delete.setToolTipText("Its objects stay");
			delete.addActionListener(e ->
			{
				if (ui.confirm(this, "Delete the set " + s.getName() + "? Its objects stay."))
				{
					actions.removeSet(s.getId());
				}
			});
			menu.add(rename);
			menu.add(delete);
			chip.setComponentPopupMenu(menu);
			sets.add(chip);
		}
	}

	private void drawShown()
	{
		String query = search.isVisible() ? search.getText().trim() : "";
		boolean searching = !query.isEmpty();
		boolean guide = !searching && showGuide.getAsBoolean();
		if (guide)
		{
			addBox(guide());
		}
		List<Found> found = new ArrayList<>();
		for (DestinationRow d : view.getDestinations())
		{
			List<TargetRow> kept = filter(d, TargetRow::isKept);
			if (kept.isEmpty() || d.isHidden())
			{
				continue;
			}
			Found f = new Found(d, kept);
			found.add(f);
			if (!searching)
			{
				continue;
			}
			int own = FuzzyMatch.score(query, d.getName() + " " + Objects.toString(d.getOrigin(), "") + " "
				+ Objects.toString(d.getWayIn(), ""));
			FuzzyMatch name = FuzzyMatch.of(query, d.getName());
			f.nameMarks = name == null ? null : name.getMarks();
			f.score = own;
			for (TargetRow t : kept)
			{
				FuzzyMatch m = FuzzyMatch.of(query, t.getName());
				if (m != null)
				{
					f.score = Math.max(f.score, m.getScore());
					f.targetMarks.put(t, m.getMarks());
				}
			}
			if (own == 0)
			{
				// A destination that matches shows all its targets; else only those that match.
				kept.removeIf(t -> !f.targetMarks.containsKey(t));
			}
			if (kept.isEmpty())
			{
				found.remove(f);
			}
		}
		// Stable: equally good matches stay most arrived at first.
		found.sort(Comparator.comparingInt((Found f) -> f.score).reversed());
		for (Found f : found)
		{
			// Folding is off while searching: a match must show.
			JPanel box = destination(f.row, searching ? -1 : f.kept.size(), f.nameMarks);
			if (searching || !folded.contains(f.row.getId()))
			{
				boolean hasPictures = f.kept.stream().anyMatch(t -> t.getIcon() != null);
				for (TargetRow t : f.kept)
				{
					box.add(target(t, hasPictures, f.targetMarks.get(t)));
				}
			}
			addBox(box);
		}
		if (found.isEmpty() && searching)
		{
			hint("Nothing matches " + query + ".");
		}
		else if (found.isEmpty() && !guide)
		{
			hint(count(t -> t.getState() == Target.State.SUGGESTED) > 0
				? "Nothing shown yet. Add objects from Suggested."
				: "Nothing shown yet. Objects you click first after arriving show up under Suggested. You can also"
				+ " shift-right-click one and pick Pre-hover.");
		}
	}

	/** A destination on the Shown tab with the targets it shows, and while searching how well they match. */
	@RequiredArgsConstructor
	private static final class Found
	{
		final DestinationRow row;
		final List<TargetRow> kept;
		int score;
		/** The search's letters in the destination's name; null for none. */
		boolean[] nameMarks;
		/** By identity: rows compare by value. */
		final Map<TargetRow, boolean[]> targetMarks = new IdentityHashMap<>();
	}

	/** Three short lines for a new player; × turns it off in the settings, which can turn it back on. */
	private JPanel guide()
	{
		JPanel box = new JPanel();
		box.setName("guide");
		box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		box.setBorder(new EmptyBorder(6, 6, 6, 6));
		JLabel title = new JLabel("Getting started");
		title.setFont(FontManager.getRunescapeBoldFont());
		JButton close = new JButton(new ImageIcon(CROSS));
		close.setName("hideGuide");
		close.setToolTipText("Bring it back in the settings");
		close.setPreferredSize(new Dimension(20, 20));
		close.addActionListener(e -> hideGuide.run());
		JPanel header = new JPanel(new BorderLayout());
		header.setOpaque(false);
		header.add(title, BorderLayout.CENTER);
		header.add(close, BorderLayout.EAST);
		box.add(row(header));
		for (String line : GUIDE)
		{
			JLabel label = new JLabel(wrap(line, PluginPanel.PANEL_WIDTH - 2 * 10 - 2 * 6));
			label.setFont(FontManager.getRunescapeSmallFont());
			label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			box.add(row(label));
		}
		return box;
	}

	private void drawSuggested()
	{
		List<DestinationRow> withSuggestions = new ArrayList<>();
		for (DestinationRow d : view.getDestinations())
		{
			if (!d.isHidden() && d.getTargets().stream().anyMatch(t -> t.getState() == Target.State.SUGGESTED))
			{
				withSuggestions.add(d);
			}
		}
		if (withSuggestions.isEmpty())
		{
			hint("No suggestions. When you click the same object first after arriving somewhere 3 times, it shows"
				+ " up here.");
			content.add(Box.createVerticalStrut(8));
			return;
		}
		intro("Nothing is drawn until you add it.");
		JButton dismissAll = new JButton("Dismiss all");
		dismissAll.setName("dismissAll");
		dismissAll.setToolTipText("Forget these. They can be suggested again");
		dismissAll.addActionListener(e -> actions.dismissSuggestions());
		JPanel bar = new JPanel(new BorderLayout());
		bar.add(dismissAll, BorderLayout.EAST);
		addBox(bar);
		for (DestinationRow d : withSuggestions)
		{
			JPanel box = destination(d, -1);
			for (TargetRow t : filter(d, s -> s.getState() == Target.State.SUGGESTED))
			{
				box.add(suggestion(t));
			}
			addBox(box);
		}
	}

	/** What the player hid or muted, folded below the suggestions; left out while there's none. */
	private void drawHidden()
	{
		int count = 0;
		for (DestinationRow d : view.getDestinations())
		{
			count += filter(d, t -> t.getState() == Target.State.HIDDEN).size() + (d.isMuted() ? 1 : 0)
				+ (d.isHidden() ? 1 : 0);
		}
		if (count == 0)
		{
			return;
		}
		JButton toggle = new JButton("Hidden (" + count + ")", new ImageIcon(hiddenOpen ? UNFOLDED : FOLDED));
		toggle.setName("hiddenSection");
		toggle.setHorizontalAlignment(JButton.LEFT);
		toggle.setIconTextGap(6);
		toggle.setFocusPainted(false);
		toggle.setToolTipText("Never drawn or suggested again. Click to " + (hiddenOpen ? "fold" : "unfold"));
		toggle.addActionListener(e ->
		{
			hiddenOpen = !hiddenOpen;
			draw();
		});
		addBox(fill(toggle));
		if (!hiddenOpen)
		{
			return;
		}
		intro("Never drawn or suggested again.");
		for (DestinationRow d : view.getDestinations())
		{
			List<TargetRow> hidden = filter(d, t -> t.getState() == Target.State.HIDDEN);
			if (hidden.isEmpty() && !d.isMuted() && !d.isHidden())
			{
				continue;
			}
			JPanel box = destination(d, -1);
			if (d.isHidden())
			{
				JButton unhide = new JButton("Show here again");
				unhide.setName("unhide");
				unhide.setToolTipText("Nothing is drawn or suggested here");
				unhide.addActionListener(e -> actions.setHidden(d.getId(), false));
				box.add(row(unhide));
			}
			if (d.isMuted())
			{
				JButton unmute = new JButton("Suggest here again");
				unmute.setName("unmute");
				unmute.setToolTipText("Suggestions are off here");
				unmute.addActionListener(e -> actions.setMuted(d.getId(), false));
				box.add(row(unmute));
			}
			for (TargetRow t : hidden)
			{
				box.add(hidden(t));
			}
			addBox(box);
		}
	}

	private static List<TargetRow> filter(DestinationRow d, Predicate<TargetRow> which)
	{
		List<TargetRow> out = new ArrayList<>();
		for (TargetRow t : d.getTargets())
		{
			if (which.test(t))
			{
				out.add(t);
			}
		}
		return out;
	}

	private void addBox(JComponent box)
	{
		content.add(box);
		content.add(Box.createVerticalStrut(8));
	}

	/** A short line under the tabs saying what this one holds. */
	private void intro(String text)
	{
		JLabel label = new JLabel(wrap(text, PluginPanel.PANEL_WIDTH - 2 * 10));
		label.setName("intro");
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		content.add(fill(label));
		content.add(Box.createVerticalStrut(6));
	}

	private void hint(String text)
	{
		JLabel label = new JLabel("<html>" + escape(text) + "</html>");
		label.setName("hint");
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		content.add(fill(label));
	}

	/**
	 * {@code c} across the content's width. A label on its own is left-aligned, which a vertical BoxLayout lines up
	 * with the centre of the centred panels around it.
	 */
	private static JPanel fill(Component c)
	{
		JPanel row = new JPanel(new BorderLayout());
		row.setOpaque(false);
		row.add(c, BorderLayout.CENTER);
		return row;
	}

	private static boolean sameImage(Image before, Image after)
	{
		if (before == after)
		{
			return true;
		}
		// An async image needs its own listener even if its placeholder pixels match.
		if (!(before instanceof BufferedImage) || !(after instanceof BufferedImage)
			|| before instanceof AsyncBufferedImage || after instanceof AsyncBufferedImage)
		{
			return false;
		}
		BufferedImage a = (BufferedImage) before;
		BufferedImage b = (BufferedImage) after;
		int w = a.getWidth();
		int h = a.getHeight();
		return w == b.getWidth() && h == b.getHeight()
			&& Arrays.equals(a.getRGB(0, 0, w, h, null, 0, w), b.getRGB(0, 0, w, h, null, 0, w));
	}

	/**
	 * A destination's box with its header. On the Shown tab, {@code kept} is how many targets it shows and a click on the
	 * header folds it; elsewhere it's -1.
	 */
	private JPanel destination(DestinationRow d, int kept)
	{
		return destination(d, kept, null);
	}

	/** With the letters {@code nameMarks} sets highlighted in its name. */
	private JPanel destination(DestinationRow d, int kept, boolean[] nameMarks)
	{
		boolean foldable = kept >= 0;
		JPanel box = new JPanel();
		box.setName("destination:" + d.getId());
		box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		box.setBorder(d.isLast() ? LAST : new EmptyBorder(6, 6, 6, 6));

		boolean fold = foldable && folded.contains(d.getId());
		JLabel icon = icon(d.getIcon());
		int width = icon == null ? NAME_WIDTH + ICON + 4 : NAME_WIDTH;
		String shown = fold ? d.getName() + " (" + kept + ")" : d.getName();
		JLabel name = new JLabel(wrap(shown, width, nameMarks));
		name.setName("name");
		name.setFont(FontManager.getRunescapeBoldFont());
		String tip = d.getWayIn() == null ? "" : escape(d.getWayIn());
		if (d.isLast())
		{
			tip += (tip.isEmpty() ? "" : "<br>") + "Last used: you arrived here last";
		}
		if (foldable)
		{
			tip += (tip.isEmpty() ? "" : "<br>") + (fold ? "Click to unfold" : "Click to fold");
		}
		name.setToolTipText(tip.isEmpty() ? null : "<html>" + tip + "</html>");

		JPanel header = new JPanel(new BorderLayout(4, 0));
		header.setName("header");
		header.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		if (foldable)
		{
			header.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
			header.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseClicked(MouseEvent e)
				{
					if (SwingUtilities.isLeftMouseButton(e) && !folded.remove(d.getId()))
					{
						folded.add(d.getId());
					}
					draw();
				}
			});
		}
		if (icon != null)
		{
			header.add(icon, BorderLayout.WEST);
		}
		if (d.getOrigin() == null)
		{
			header.add(name, BorderLayout.CENTER);
		}
		else
		{
			JLabel origin = new JLabel(wrap("from " + d.getOrigin(), width));
			origin.setName("origin");
			origin.setFont(FontManager.getRunescapeSmallFont());
			origin.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			JPanel names = new JPanel(new BorderLayout());
			names.setOpaque(false);
			names.add(name, BorderLayout.NORTH);
			names.add(origin, BorderLayout.CENTER);
			header.add(names, BorderLayout.CENTER);
		}
		JButton menu = menuButton("menu", "Rename, stop suggestions, reset or delete", destinationMenu(d));
		JPanel top = new JPanel(new BorderLayout());
		top.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		top.add(menu, BorderLayout.NORTH);
		header.add(top, BorderLayout.EAST);
		box.add(row(header));
		return box;
	}

	private JPopupMenu destinationMenu(DestinationRow d)
	{
		JPopupMenu more = new JPopupMenu();
		more.setName("more");
		JMenuItem rename = item("Rename", null);
		rename.setName("rename");
		rename.addActionListener(e ->
		{
			String chosen = ui.ask(this, "Name", d.getName());
			if (chosen != null && !chosen.isBlank())
			{
				actions.rename(d.getId(), chosen.trim());
			}
		});
		JMenuItem mute = check("Suggest objects here", !d.isMuted());
		mute.setName("mute");
		mute.setToolTipText("Unticked: no suggestions here");
		mute.addActionListener(e -> actions.setMuted(d.getId(), !d.isMuted()));
		JMenuItem hide = item(d.isHidden() ? "Show again" : "Hide", null);
		hide.setName("hideDestination");
		hide.setToolTipText(d.isHidden() ? "Draw and suggest here again" : "Never draw or suggest here");
		hide.addActionListener(e -> actions.setHidden(d.getId(), !d.isHidden()));
		JMenuItem reset = item("Reset landings", null);
		reset.setName("reset");
		reset.setToolTipText("Forget where you landed. Objects stay");
		reset.addActionListener(e ->
		{
			if (ui.confirm(this, "Forget where arrivals at " + d.getName() + " landed? Its objects stay."))
			{
				actions.resetLandings(d.getId());
			}
		});
		JMenuItem delete = item("Delete", TRASH);
		delete.setName("forget");
		delete.setToolTipText("Delete this place and its objects");
		delete.addActionListener(e ->
		{
			if (ui.confirm(this, "Delete " + d.getName() + " and its objects?"))
			{
				actions.forget(d.getId());
			}
		});
		more.add(rename);
		more.add(mute);
		more.add(hide);
		more.add(reset);
		more.addSeparator();
		more.add(delete);
		return more;
	}

	/** {@code marks}: the search's letters in its name; null for none. */
	private JPanel target(TargetRow t, boolean hasPictures, boolean[] marks)
	{
		JPanel box = new JPanel(new BorderLayout());
		box.setName("target:" + t.getId());
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		String name = t.getName();
		JCheckBox enabled = new JCheckBox(wrap(name, hasPictures ? TARGET_NAME_WIDTH : TARGET_NAME_WIDTH + ICON + 4,
			marks),
			t.getState() == Target.State.ON);
		enabled.setName("enabled");
		enabled.getAccessibleContext().setAccessibleName(name);
		enabled.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		enabled.setVerticalAlignment(JCheckBox.CENTER);
		enabled.setVerticalTextPosition(JCheckBox.CENTER);
		StringBuilder tip = new StringBuilder("<html>").append(escape(name)).append(" (")
			.append(t.getSource() == Target.Source.LEARNED ? "learned" : "added by hand").append(')');
		if (t.getStyle().getLabel() != null)
		{
			tip.append("<br>Was ").append(escape(t.getOriginal()));
		}
		List<String> in = new ArrayList<>();
		for (SetRow s : view.getSets())
		{
			if (t.getSets().contains(s.getId()))
			{
				in.add(s.getName());
			}
		}
		if (!in.isEmpty())
		{
			tip.append("<br>Sets: ").append(escape(String.join(", ", in)));
		}
		tip.append(t.getState() == Target.State.ON ? "<br>Ticked: drawn" : "<br>Unticked: not drawn");
		if (t.isHiddenBySets())
		{
			tip.append("<br>Not drawn: its sets are off");
			enabled.setForeground(ColorScheme.MEDIUM_GRAY_COLOR);
		}
		enabled.setToolTipText(tip.append("</html>").toString());
		enabled.addActionListener(e -> actions.setState(t.getId(),
			enabled.isSelected() ? Target.State.ON : Target.State.OFF));
		JButton menu = menuButton("targetMenu", "Label, style, sets, hide or delete", targetMenu(t));
		box.add(line(icon(t.getIcon()), hasPictures, enabled, menu), BorderLayout.NORTH);
		if (styling.contains(t.getId()))
		{
			box.add(styleSettings(t), BorderLayout.CENTER);
		}
		return box;
	}

	private JPopupMenu targetMenu(TargetRow t)
	{
		JPopupMenu more = new JPopupMenu();
		boolean open = styling.contains(t.getId());
		JMenuItem style = item(open ? "Hide style" : "Style", null);
		style.setName("style");
		style.setToolTipText("Its label and how it's drawn");
		style.addActionListener(e ->
		{
			if (!styling.remove(t.getId()))
			{
				styling.add(t.getId());
			}
			draw();
		});
		JMenu sets = new JMenu("Sets");
		sets.setIcon(new ImageIcon(BLANK));
		sets.setIconTextGap(8);
		sets.setName("sets");
		sets.setToolTipText("Turn groups of objects on and off");
		for (SetRow s : view.getSets())
		{
			boolean member = t.getSets().contains(s.getId());
			JMenuItem in = check(s.getName(), member);
			in.setName("set:" + s.getId());
			in.addActionListener(e -> actions.setInSet(t.getId(), s.getId(), !member));
			sets.add(in);
		}
		if (!view.getSets().isEmpty())
		{
			sets.addSeparator();
		}
		JMenuItem newSet = item("New set...", null);
		newSet.setName("newSet");
		newSet.addActionListener(e ->
		{
			String chosen = ui.ask(this, "Name of the new set, e.g. Bossing", "");
			if (chosen != null && !chosen.isBlank())
			{
				actions.addSet(chosen.trim(), t.getId());
			}
		});
		sets.add(newSet);
		JMenuItem hide = item("Hide", null);
		hide.setName("hide");
		hide.setToolTipText("Never draw or suggest again");
		hide.addActionListener(e -> actions.setState(t.getId(), Target.State.HIDDEN));
		JMenuItem delete = item("Delete", TRASH);
		delete.setName("remove");
		delete.setToolTipText("Forget this. It can be suggested again");
		delete.addActionListener(e -> actions.removeTarget(t.getId()));
		more.add(style);
		more.add(sets);
		more.addSeparator();
		more.add(hide);
		more.add(delete);
		return more;
	}

	/** A suggestion: its name, then buttons to take it up, hide it or forget it. */
	private JPanel suggestion(TargetRow t)
	{
		JPanel box = new JPanel(new BorderLayout(0, 2));
		box.setName("target:" + t.getId());
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		box.setBorder(new EmptyBorder(2, 0, 4, 0));
		JLabel name = new JLabel(wrap(t.getName(), NAME_WIDTH));
		name.setName("suggestion");
		name.setToolTipText("You often click this first here");
		JLabel icon = icon(t.getIcon());
		JPanel top = new JPanel(new BorderLayout(4, 0));
		top.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		if (icon != null)
		{
			top.add(icon, BorderLayout.WEST);
		}
		top.add(name, BorderLayout.CENTER);
		JButton add = new JButton("Add");
		add.setName("add");
		add.setToolTipText("Draw this when you arrive");
		add.addActionListener(e -> actions.setState(t.getId(), Target.State.ON));
		JButton hide = new JButton("Hide");
		hide.setName("hide");
		hide.setToolTipText("Never suggest again");
		hide.addActionListener(e -> actions.setState(t.getId(), Target.State.HIDDEN));
		JButton dismiss = new JButton("Dismiss");
		dismiss.setName("dismiss");
		dismiss.setToolTipText("Not now. Can be suggested again");
		dismiss.addActionListener(e -> actions.removeTarget(t.getId()));
		JPanel buttons = new JPanel(new GridLayout(1, 3, 4, 0));
		buttons.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		for (JButton b : List.of(add, hide, dismiss))
		{
			// Three to a row: the default margins would cut "Dismiss" short.
			b.setMargin(new Insets(2, 2, 2, 2));
			buttons.add(b);
		}
		box.add(top, BorderLayout.NORTH);
		box.add(buttons, BorderLayout.CENTER);
		return box;
	}

	/** A hidden target: its name and a button to bring it back, on. */
	private JPanel hidden(TargetRow t)
	{
		JLabel name = new JLabel(wrap(t.getName(), HIDDEN_NAME_WIDTH + (t.getIcon() == null ? ICON + 4 : 0)));
		name.setName("hidden");
		name.setToolTipText("Never drawn or suggested");
		name.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		JButton restore = new JButton("Restore");
		restore.setName("restore");
		restore.setFont(FontManager.getRunescapeSmallFont());
		restore.setMargin(new Insets(0, 2, 0, 2));
		restore.setToolTipText("Draw this again");
		restore.addActionListener(e -> actions.setState(t.getId(), Target.State.ON));
		JPanel box = new JPanel(new BorderLayout());
		box.setName("target:" + t.getId());
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		box.add(line(icon(t.getIcon()), t.getIcon() != null, name, restore), BorderLayout.NORTH);
		return box;
	}

	/** A picture (or room for one), a component taking the rest, and a control centred to its right. */
	private static JPanel line(JLabel icon, boolean pictureColumn, Component main, Component control)
	{
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		if (icon != null)
		{
			icon.setVerticalAlignment(JLabel.CENTER);
			row.add(icon, BorderLayout.WEST);
		}
		else if (pictureColumn)
		{
			row.add(Box.createHorizontalStrut(ICON), BorderLayout.WEST);
		}
		row.add(main, BorderLayout.CENTER);
		JPanel column = new JPanel();
		column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
		column.setOpaque(false);
		JPanel holder = new JPanel(new BorderLayout());
		holder.setOpaque(false);
		holder.add(control, BorderLayout.CENTER);
		holder.setMaximumSize(holder.getPreferredSize());
		column.add(Box.createVerticalGlue());
		column.add(holder);
		column.add(Box.createVerticalGlue());
		row.add(column, BorderLayout.EAST);
		return row;
	}

	/** The target's own colours and label; each left at the default follows the plugin's settings. */
	private JPanel styleSettings(TargetRow t)
	{
		Style s = t.getStyle();
		Style d = defaults.get();
		JPanel out = new JPanel();
		out.setName("styleSettings");
		out.setLayout(new BoxLayout(out, BoxLayout.Y_AXIS));
		out.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		out.setBorder(new EmptyBorder(2, 20, 4, 0));
		out.add(row(small("Label text")));
		out.add(row(labelText(t)));
		JPanel grid = new JPanel(new GridLayout(0, 2, 4, 2));
		grid.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		grid.setBorder(new EmptyBorder(2, 0, 0, 0));
		out.add(grid);

		grid.add(small("Highlight color"));
		grid.add(colorChooser(t, "highlightColor", "Highlight color", true, s.getHighlightColor(),
			d.getHighlightColor(), Style::setHighlightColor));

		grid.add(small("Sound"));
		grid.add(soundChooser(t, s, d));

		JComboBox<String> show = new JComboBox<>(new String[]{
			byDefault(d.getShowLabel() ? "Show" : "Hide"), "Show", "Hide"});
		show.setName("showLabel");
		show.setSelectedIndex(s.getShowLabel() == null ? 0 : s.getShowLabel() ? 1 : 2);
		show.addActionListener(e -> restyle(t, style ->
			style.setShowLabel(show.getSelectedIndex() == 0 ? null : show.getSelectedIndex() == 1)));
		grid.add(small("Label"));
		grid.add(show);

		if (s.getShowLabel() == null ? !d.getShowLabel() : !s.getShowLabel())
		{
			return out;
		}

		grid.add(small("Label color"));
		grid.add(colorChooser(t, "labelColor", "Label color", false, s.getLabelColor(), d.getLabelColor(),
			Style::setLabelColor));

		JComboBox<Object> position = new JComboBox<>();
		position.setName("labelPosition");
		position.addItem(byDefault(d.getLabelPosition().toString()));
		for (LabelPosition p : LabelPosition.values())
		{
			position.addItem(p);
		}
		if (s.getLabelPosition() == null)
		{
			position.setSelectedIndex(0);
		}
		else
		{
			position.setSelectedItem(s.getLabelPosition());
		}
		position.addActionListener(e -> restyle(t, style -> style.setLabelPosition(
			position.getSelectedItem() instanceof LabelPosition ? (LabelPosition) position.getSelectedItem() : null)));
		grid.add(small("Label position"));
		grid.add(position);
		return out;
	}

	/**
	 * Default (the settings' sound, or Off), Off, or one of the sounds, played as it's picked; Custom asks for its file
	 * instead. A target can play a sound with the setting off. While it plays the custom sound, a button beside it
	 * picks another file.
	 */
	private JPanel soundChooser(TargetRow t, Style s, Style d)
	{
		JComboBox<Object> sound = new JComboBox<>();
		sound.setName("sound");
		sound.setToolTipText("Played as its highlight starts to glow, once a click on it would work");
		sound.addItem(byDefault(d.getPlaySound() ? d.getSound().toString() : OFF));
		sound.addItem(OFF);
		for (ReadySound r : ReadySound.values())
		{
			sound.addItem(r);
		}
		ReadySound plays = s.playedSound(d);
		if (s.getPlaySound() == null)
		{
			sound.setSelectedIndex(0);
		}
		else
		{
			sound.setSelectedItem(plays == null ? OFF : plays);
		}
		sound.addActionListener(e ->
		{
			Object picked = sound.getSelectedItem();
			ReadySound chosen = picked instanceof ReadySound ? (ReadySound) picked : null;
			boolean byDefault = sound.getSelectedIndex() == 0;
			restyle(t, soundTo(byDefault ? null : chosen != null, chosen));
			ReadySound heard = byDefault ? d.playedSound(d) : chosen;
			if (heard == ReadySound.CUSTOM && !byDefault)
			{
				// No file to play: back to what it had.
				sounds.chooseCustom(sound, false, () -> restyle(t, soundTo(s.getPlaySound(), s.getSound())));
			}
			else if (heard != null)
			{
				sounds.preview(heard);
			}
		});
		JPanel out = new JPanel(new BorderLayout(2, 0));
		out.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		out.add(sound, BorderLayout.CENTER);
		if (plays == ReadySound.CUSTOM)
		{
			JButton file = smallButton("...", "customSound", "Pick the WAV file the custom sound plays");
			// No file to play: a target of its own goes back to the default; the settings' Custom goes back itself.
			file.addActionListener(e -> sounds.chooseCustom(file, true, () ->
			{
				if (s.getSound() == ReadySound.CUSTOM)
				{
					restyle(t, soundTo(null, null));
				}
			}));
			out.add(file, BorderLayout.EAST);
		}
		return out;
	}

	/** Sets a style's sound fields. */
	private static Consumer<Style> soundTo(Boolean play, ReadySound sound)
	{
		return style ->
		{
			style.setPlaySound(play);
			style.setSound(sound);
		};
	}

	/**
	 * The label's text, stored on Enter or leaving the field; blank or the original name stores none. Right of it,
	 * while there's one, a button back to the original name.
	 */
	private JPanel labelText(TargetRow t)
	{
		String own = t.getStyle().getLabel();
		JTextField field = new JTextField(own == null ? t.getOriginal() : own, 1);
		field.setName("labelText");
		field.setToolTipText("Shown in the game and here. Blank: " + t.getOriginal());
		Runnable store = () ->
		{
			String typed = field.getText().trim();
			String label = typed.isEmpty() || typed.equals(t.getOriginal()) ? null : typed;
			if (!Objects.equals(label, own))
			{
				restyle(t, style -> style.setLabel(label));
			}
		};
		field.addActionListener(e -> store.run());
		field.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				store.run();
			}
		});
		JPanel out = new JPanel(new BorderLayout(2, 0));
		out.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		out.add(field, BorderLayout.CENTER);
		if (own != null)
		{
			out.add(reset(t, "labelTextReset", "Back to " + t.getOriginal(), style -> style.setLabel(null)),
				BorderLayout.EAST);
		}
		return out;
	}

	private static String byDefault(String value)
	{
		return DEFAULT + " (" + value + ")";
	}

	/**
	 * A button in the target's colour, or in the default one labelled "Default", that opens a picker; right of it, one
	 * to go back to the default.
	 */
	private JPanel colorChooser(TargetRow t, String name, String title, boolean alpha, Integer argb, int defaultArgb,
		BiConsumer<Style, Integer> setter)
	{
		JPanel out = new JPanel(new BorderLayout(2, 0));
		out.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		Color color = new Color(argb == null ? defaultArgb : argb, true);
		JButton pick = new ColorJButton(argb == null ? DEFAULT : ColorUtil.toHexColor(color), color);
		pick.setName(name);
		pick.setToolTipText(argb == null ? "Follows the settings" : "This object only");
		pick.addActionListener(e -> ui.pickColor(pick, color, title, alpha,
			chosen -> restyle(t, style -> setter.accept(style, chosen.getRGB()))));
		out.add(pick, BorderLayout.CENTER);
		if (argb != null)
		{
			out.add(reset(t, name + "Reset", "Back to the settings' color", style -> setter.accept(style, null)),
				BorderLayout.EAST);
		}
		return out;
	}

	/** A small "x" that undoes one of the target's own style settings. */
	private JButton reset(TargetRow t, String name, String tooltip, Consumer<Style> clear)
	{
		JButton reset = smallButton("x", name, tooltip);
		reset.addActionListener(e -> restyle(t, clear));
		return reset;
	}

	/** A small button beside one of a target's style settings. */
	private static JButton smallButton(String text, String name, String tooltip)
	{
		JButton button = new JButton(text);
		button.setName(name);
		button.setToolTipText(tooltip);
		button.setPreferredSize(new Dimension(24, 20));
		button.setMargin(new Insets(0, 0, 0, 0));
		return button;
	}

	private void restyle(TargetRow t, Consumer<Style> change)
	{
		actions.restyle(t.getId(), change);
	}

	private static JPanel row(Component c)
	{
		JPanel row = new JPanel(new BorderLayout());
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		row.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
		row.add(c, BorderLayout.CENTER);
		return row;
	}

	private static JLabel small(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return label;
	}

	/** A "⋯" button that opens {@code menu}, by click or right-click. */
	private static JButton menuButton(String name, String tooltip, JPopupMenu menu)
	{
		JButton button = new JButton(new ImageIcon(MORE));
		button.setName(name);
		button.setToolTipText(tooltip);
		button.setPreferredSize(new Dimension(20, 20));
		button.setComponentPopupMenu(menu);
		button.addActionListener(e -> menu.show(button, 0, button.getHeight()));
		return button;
	}

	/** A menu item with {@code icon}, or room for one, so every item's text lines up. */
	private static JMenuItem item(String text, Image icon)
	{
		JMenuItem item = new JMenuItem(text, new ImageIcon(icon == null ? BLANK : icon));
		item.setIconTextGap(8);
		return item;
	}

	/** A menu item ticked by its icon, in line with the others; its selection says whether it's ticked. */
	private static JMenuItem check(String text, boolean ticked)
	{
		JMenuItem item = item(text, ticked ? CHECK : null);
		item.setSelected(ticked);
		return item;
	}

	/** A tick. */
	private static Image check()
	{
		return glyph(g ->
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.drawPolyline(new int[]{2, 5, 10}, new int[]{6, 9, 3}, 3);
		});
	}

	/** A small bin, drawn here so the plugin ships no image. */
	private static Image trash()
	{
		return glyph(g ->
		{
			g.fillRect(4, 0, 4, 1);
			g.fillRect(1, 2, 10, 1);
			g.fillRect(2, 4, 8, 8);
			g.setComposite(AlphaComposite.Clear);
			g.fillRect(4, 5, 1, 6);
			g.fillRect(7, 5, 1, 6);
		});
	}

	/** An ×. */
	private static Image cross()
	{
		return glyph(g ->
		{
			for (int i = 0; i < 8; i++)
			{
				g.fillRect(2 + i, 2 + i, 1, 1);
				g.fillRect(9 - i, 2 + i, 1, 1);
			}
		});
	}

	/** A small triangle pointing right, or down when {@code open}. */
	private static Image chevron(boolean open)
	{
		return glyph(g ->
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			if (open)
			{
				g.fillPolygon(new int[]{2, 10, 6}, new int[]{4, 4, 9}, 3);
			}
			else
			{
				g.fillPolygon(new int[]{4, 9, 4}, new int[]{2, 6, 10}, 3);
			}
		});
	}

	/** Three dots. */
	private static Image more()
	{
		return glyph(g ->
		{
			for (int x = 1; x < 12; x += 4)
			{
				g.fillRect(x, 5, 2, 2);
			}
		});
	}

	/** A 12 px icon drawn in the panel's light grey. */
	private static Image glyph(Consumer<Graphics2D> draw)
	{
		BufferedImage image = new BufferedImage(12, 12, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setColor(ColorScheme.LIGHT_GRAY_COLOR);
		draw.accept(g);
		g.dispose();
		return image;
	}

	/** Null without a picture. An item's picture may still be loading: it shows once it has. */
	private static JLabel icon(Picture picture)
	{
		if (picture == null)
		{
			return null;
		}
		Image image = picture.image;
		JLabel label = new JLabel();
		label.setName("icon");
		label.setPreferredSize(new Dimension(ICON, ICON));
		label.setVerticalAlignment(JLabel.TOP);
		if (image instanceof AsyncBufferedImage)
		{
			((AsyncBufferedImage) image).onLoaded(() -> SwingUtilities.invokeLater(() -> label.setIcon(scaled(image))));
		}
		label.setIcon(scaled(image));
		return label;
	}

	/** At most {@link #ICON} px either way, keeping its shape. */
	private static ImageIcon scaled(Image image)
	{
		int w = Math.max(1, image.getWidth(null));
		int h = Math.max(1, image.getHeight(null));
		double scale = Math.min(1, (double) ICON / Math.max(w, h));
		return new ImageIcon(scale >= 1 ? image : image.getScaledInstance((int) Math.round(w * scale),
			(int) Math.round(h * scale), Image.SCALE_SMOOTH));
	}

	/** Swing's HTML takes a CSS px as a point: 4/3 of a screen pixel. */
	private static int cssWidth(int pixels)
	{
		return pixels * 3 / 4;
	}

	private static String wrap(String text, int width)
	{
		return wrap(text, width, null);
	}

	/** With the letters {@code marks} sets in the highlight colour. */
	private static String wrap(String text, int width, boolean[] marks)
	{
		StringBuilder out = new StringBuilder("<html><div style='width:").append(cssWidth(width)).append("px'>");
		for (int i = 0; i < text.length(); i++)
		{
			boolean marked = marks != null && marks[i];
			if (marked && (i == 0 || !marks[i - 1]))
			{
				out.append("<span style='color:").append(MATCH).append("'>");
			}
			out.append(escape(text.substring(i, i + 1)));
			if (marked && (i + 1 == text.length() || !marks[i + 1]))
			{
				out.append("</span>");
			}
		}
		return out.append("</div></html>").toString();
	}

	private static String escape(String text)
	{
		return HtmlEscapers.htmlEscaper().escape(text);
	}
}
