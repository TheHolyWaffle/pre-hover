package com.theholywaffle.prehover;

import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Style;
import com.theholywaffle.prehover.route.Target;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.ui.components.ColorJButton;
import net.runelite.client.ui.components.colorpicker.ColorPickerManager;
import net.runelite.client.ui.components.colorpicker.RuneliteColorPicker;
import net.runelite.client.util.ColorUtil;

/**
 * Overview and cleanup of what Pre-Hover learned: destinations with their triggers and targets, and import/export.
 * Runs on the Swing thread; it shows a copy of the routes and hands every change to {@link Actions}.
 */
class PreHoverPanel extends PluginPanel
{
	private static final long serialVersionUID = 1L;
	private static final String DEFAULT = "Default";


	/** Changes to the routes, carried out on the client thread. */
	interface Actions
	{
		void setEnabled(int targetId, boolean enabled);

		void setStyle(int targetId, Style style);

		void removeTarget(int targetId);

		void resetLandings(int destinationId);

		void forget(int destinationId);

		/** A JSON copy of everything. */
		String export();

		/** Replaces everything; returns an error message, or null when it worked. */
		String importJson(String json);
	}

	/** Dialogs and the clipboard. */
	interface Ui
	{
		boolean confirm(Component parent, String question);

		/** Calls {@code chosen} with the colour picked once the picker closes. */
		void pickColor(Component parent, Color initial, String title, boolean alpha, Consumer<Color> chosen);

		void tell(Component parent, String message, boolean error);

		/** Null when the clipboard holds no text. */
		String clipboard();

		void copy(String text);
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
			public void tell(Component parent, String message, boolean error)
			{
				JOptionPane.showMessageDialog(parent, message, "Pre-Hover",
					error ? JOptionPane.ERROR_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
			}

			@Override
			public String clipboard()
			{
				try
				{
					return (String) Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
				}
				catch (UnsupportedFlavorException | IOException | IllegalStateException e)
				{
					return null;
				}
			}

			@Override
			public void copy(String text)
			{
				Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
			}
		};
	}

	private final Actions actions;
	private final Ui ui;
	private final JPanel destinations = new JPanel();
	/** Targets whose style settings are open, kept across refreshes. */
	private final Set<Integer> styling = new HashSet<>();
	private RouteBook shown;

	PreHoverPanel(Actions actions, Ui ui)
	{
		this.actions = actions;
		this.ui = ui;
		setLayout(new BorderLayout(0, 8));
		setBorder(new EmptyBorder(10, 10, 10, 10));

		JPanel top = new JPanel(new GridLayout(1, 2, 6, 0));
		JButton export = new JButton("Export");
		export.setName("export");
		export.setToolTipText("Copy all destinations and targets to the clipboard");
		export.addActionListener(e -> exportToClipboard());
		JButton importButton = new JButton("Import");
		importButton.setName("import");
		importButton.setToolTipText("Replace everything with destinations and targets from the clipboard");
		importButton.addActionListener(e -> importFromClipboard());
		top.add(export);
		top.add(importButton);
		add(top, BorderLayout.NORTH);

		destinations.setLayout(new BoxLayout(destinations, BoxLayout.Y_AXIS));
		add(destinations, BorderLayout.CENTER);
		show(new RouteBook());
	}

	/** Shows {@code book}, a copy the panel may keep. Swing thread only. */
	void show(RouteBook book)
	{
		shown = book;
		destinations.removeAll();
		if (book.getDestinations().isEmpty())
		{
			JLabel empty = new JLabel("<html>Nothing learned yet. Use a teleport, ladder or other transition, then "
				+ "click the same object first after arriving 3 times, or shift-right-click an object there and pick "
				+ "Pre-hover.</html>");
			empty.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
			destinations.add(empty);
		}
		for (Destination d : book.getDestinations())
		{
			destinations.add(destination(book, d));
			destinations.add(Box.createVerticalStrut(8));
		}
		destinations.revalidate();
		destinations.repaint();
	}

	private JPanel destination(RouteBook book, Destination d)
	{
		JPanel box = new JPanel();
		box.setName("destination:" + d.getId());
		box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		box.setBorder(new EmptyBorder(6, 6, 6, 6));

		JLabel name = new JLabel(d.getName());
		name.setName("name");
		name.setFont(FontManager.getRunescapeBoldFont());
		box.add(row(name));

		for (String trigger : d.getTriggers().keySet())
		{
			box.add(row(small("via " + describe(trigger))));
		}

		for (Target t : book.getTargets())
		{
			if (t.getDestinationId() == d.getId())
			{
				box.add(target(t));
			}
		}

		JPanel buttons = new JPanel(new GridLayout(1, 2, 4, 0));
		buttons.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		JButton reset = new JButton("Reset landings");
		reset.setName("reset");
		reset.setToolTipText("Forget where arrivals landed here, but keep the targets");
		reset.addActionListener(e -> actions.resetLandings(d.getId()));
		JButton forget = new JButton("Forget");
		forget.setName("forget");
		forget.setToolTipText("Remove this destination and its targets");
		forget.addActionListener(e ->
		{
			if (ui.confirm(this, "Forget " + d.getName() + " and its targets?"))
			{
				actions.forget(d.getId());
			}
		});
		buttons.add(reset);
		buttons.add(forget);
		box.add(Box.createVerticalStrut(4));
		box.add(row(buttons));
		return box;
	}

	private JPanel target(Target t)
	{
		JPanel box = new JPanel(new BorderLayout());
		box.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		String objects = t.getObjects().size() > 1 ? " (" + t.getObjects().size() + ")" : "";
		JCheckBox enabled = new JCheckBox(t.getName() + objects, t.isEnabled());
		enabled.setName("enabled");
		enabled.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		enabled.setToolTipText(t.getSource() == Target.Source.LEARNED ? "Learned from your clicks" : "Added by hand");
		enabled.addActionListener(e -> actions.setEnabled(t.getId(), enabled.isSelected()));
		boolean open = styling.contains(t.getId());
		JButton style = new JButton(open ? "\u25B4" : "\u25BE");
		style.setName("style");
		style.setToolTipText(open ? "Hide how this is drawn" : "Change how this is drawn");
		style.setPreferredSize(new Dimension(24, 20));
		style.addActionListener(e ->
		{
			if (!styling.remove(t.getId()))
			{
				styling.add(t.getId());
			}
			show(shown);
		});
		JButton remove = new JButton("x");
		remove.setName("remove");
		remove.setToolTipText("Stop pre-hovering this");
		remove.setPreferredSize(new Dimension(24, 20));
		remove.addActionListener(e -> actions.removeTarget(t.getId()));
		JPanel right = new JPanel(new GridLayout(1, 2, 2, 0));
		right.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		right.add(style);
		right.add(remove);
		row.add(enabled, BorderLayout.CENTER);
		row.add(right, BorderLayout.EAST);
		box.add(row, BorderLayout.NORTH);
		if (open)
		{
			box.add(styleSettings(t), BorderLayout.CENTER);
		}
		return box;
	}

	/** The target's own colours and label; each left at "Default" follows the plugin's settings. */
	private JPanel styleSettings(Target t)
	{
		Style s = t.getStyle();
		JPanel grid = new JPanel(new GridLayout(0, 2, 4, 2));
		grid.setName("styleSettings");
		grid.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		grid.setBorder(new EmptyBorder(2, 20, 4, 0));

		grid.add(small("Highlight"));
		grid.add(colorChooser(t, "highlightColor", "Highlight color", true, s.getHighlightColor(),
			Style::setHighlightColor));

		JComboBox<String> show = new JComboBox<>(new String[]{DEFAULT, "Show", "Hide"});
		show.setName("showLabel");
		show.setSelectedIndex(s.getShowLabel() == null ? 0 : s.getShowLabel() ? 1 : 2);
		show.addActionListener(e -> restyle(t, style ->
			style.setShowLabel(show.getSelectedIndex() == 0 ? null : show.getSelectedIndex() == 1)));
		grid.add(small("Label"));
		grid.add(show);

		grid.add(small("Label color"));
		grid.add(colorChooser(t, "labelColor", "Label color", false, s.getLabelColor(), Style::setLabelColor));

		JComboBox<Object> position = new JComboBox<>();
		position.setName("labelPosition");
		position.addItem(DEFAULT);
		for (LabelPosition p : LabelPosition.values())
		{
			position.addItem(p);
		}
		position.setSelectedItem(s.getLabelPosition() == null ? DEFAULT : s.getLabelPosition());
		position.addActionListener(e -> restyle(t, style -> style.setLabelPosition(
			position.getSelectedItem() instanceof LabelPosition ? (LabelPosition) position.getSelectedItem() : null)));
		grid.add(small("Label position"));
		grid.add(position);
		return grid;
	}

	/** A button showing the target's colour, or "Default", that opens a picker; right of it, one to go back to default. */
	private JPanel colorChooser(Target t, String name, String title, boolean alpha, Integer argb,
		BiConsumer<Style, Integer> setter)
	{
		JPanel out = new JPanel(new BorderLayout(2, 0));
		out.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		Color color = argb == null ? null : new Color(argb, true);
		JButton pick = color == null ? new JButton(DEFAULT) : new ColorJButton(ColorUtil.toHexColor(color), color);
		pick.setName(name);
		pick.setToolTipText("Pick a color for this object only");
		pick.addActionListener(e -> ui.pickColor(pick, color == null ? Color.WHITE : color, title, alpha,
			chosen -> restyle(t, style -> setter.accept(style, chosen.getRGB()))));
		out.add(pick, BorderLayout.CENTER);
		if (argb != null)
		{
			JButton reset = new JButton("x");
			reset.setName(name + "Reset");
			reset.setToolTipText("Use the color from the plugin's settings");
			reset.setPreferredSize(new Dimension(24, 20));
			reset.addActionListener(e -> restyle(t, style -> setter.accept(style, null)));
			out.add(reset, BorderLayout.EAST);
		}
		return out;
	}

	private void restyle(Target t, Consumer<Style> change)
	{
		Style style = t.getStyle().copy();
		change.accept(style);
		actions.setStyle(t.getId(), style);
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

	/** "TAB:14286882:Cast Teleport to House > DIALOG:...:Continue#1" → "Cast Teleport to House → Continue". */
	static String describe(String chain)
	{
		List<String> parts = new ArrayList<>();
		for (String click : chain.split(RouteBook.CHAIN_SEPARATOR))
		{
			String[] p = click.split(":", 3);
			String option = p.length == 3 ? p[2] : click;
			int at = option.indexOf('@');
			option = at >= 0 ? option.substring(0, at) : option;
			int pick = option.indexOf('#');
			parts.add(pick >= 0 ? option.substring(0, pick) : option);
		}
		return String.join(" → ", parts);
	}

	private void exportToClipboard()
	{
		ui.copy(actions.export());
		ui.tell(this, "Copied to the clipboard.", false);
	}

	private void importFromClipboard()
	{
		String json = ui.clipboard();
		if (json == null)
		{
			ui.tell(this, "The clipboard holds no text.", true);
			return;
		}
		if (!ui.confirm(this, "Replace all destinations and targets with the ones on the clipboard?"))
		{
			return;
		}
		String error = actions.importJson(json);
		if (error != null)
		{
			ui.tell(this, error, true);
		}
	}
}
