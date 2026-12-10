package com.theholywaffle.prehover;

import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

/**
 * Overview and cleanup of what Pre-Hover learned: destinations with their triggers and targets, and import/export.
 * Runs on the Swing thread; it shows a copy of the routes and hands every change to {@link Actions}.
 */
class PreHoverPanel extends PluginPanel
{
	private static final long serialVersionUID = 1L;

	/** Changes to the routes, carried out on the client thread. */
	interface Actions
	{
		void rename(int destinationId, String name);

		/** {@code target} is the panel's copy; the routes' own one is found by its objects. */
		void setEnabled(int targetId, boolean enabled);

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

		void tell(Component parent, String message, boolean error);

		/** Null when the clipboard holds no text. */
		String clipboard();

		void copy(String text);
	}

	static final Ui SWING = new Ui()
	{
		@Override
		public boolean confirm(Component parent, String question)
		{
			return JOptionPane.showConfirmDialog(parent, question, "Pre-Hover", JOptionPane.OK_CANCEL_OPTION)
				== JOptionPane.OK_OPTION;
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

	private final Actions actions;
	private final Ui ui;
	private final JPanel destinations = new JPanel();

	PreHoverPanel(Actions actions)
	{
		this(actions, SWING);
	}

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

		JTextField name = new JTextField(d.getName());
		name.setName("name");
		name.setToolTipText("Rename this destination");
		name.addActionListener(e -> actions.rename(d.getId(), name.getText()));
		name.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				if (!name.getText().equals(d.getName()))
				{
					actions.rename(d.getId(), name.getText());
				}
			}
		});
		box.add(row(name));

		box.add(row(small(d.arrivals() + " arrivals over " + d.getLandings().size() + " tiles")));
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
		JPanel row = new JPanel(new BorderLayout(4, 0));
		row.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		String objects = t.getObjects().size() > 1 ? " (" + t.getObjects().size() + ")" : "";
		JCheckBox enabled = new JCheckBox(t.getName() + objects, t.isEnabled());
		enabled.setName("enabled");
		enabled.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		enabled.setToolTipText(t.getSource() == Target.Source.LEARNED ? "Learned from your clicks" : "Added by hand");
		enabled.addActionListener(e -> actions.setEnabled(t.getId(), enabled.isSelected()));
		JLabel badge = small(t.getSource() == Target.Source.LEARNED ? "learned" : "manual");
		JButton remove = new JButton("x");
		remove.setName("remove");
		remove.setToolTipText("Stop pre-hovering this");
		remove.setPreferredSize(new Dimension(24, 20));
		remove.addActionListener(e -> actions.removeTarget(t.getId()));
		JPanel right = new JPanel(new BorderLayout(4, 0));
		right.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		right.add(badge, BorderLayout.WEST);
		right.add(remove, BorderLayout.EAST);
		row.add(enabled, BorderLayout.CENTER);
		row.add(right, BorderLayout.EAST);
		return row;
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
