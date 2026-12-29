package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Style;
import com.theholywaffle.prehover.route.Target;
import java.awt.Image;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Carries out the side panel's changes to the routes on the client thread, and sends the panel copies of them. */
final class PanelActions implements PreHoverPanel.Actions
{
	private final Gson gson;
	private final Executor clientThread;
	private final Executor swing;
	/** Drops the route being shown, on the client thread, after a change that may affect it. */
	private final Runnable routesChanged;
	/** The panel's pictures for a book, by {@link PreHoverPanel#iconKey}; called on the client thread. */
	private final Function<RouteBook, Map<String, Image>> icons;
	/** Told whether there are suggestions the player hasn't seen, on the Swing thread. */
	private final Consumer<Boolean> unseenSuggestions;
	private Routes routes;
	private PreHoverPanel panel;

	PanelActions(Gson gson, Executor clientThread, Executor swing, Runnable routesChanged,
		Function<RouteBook, Map<String, Image>> icons, Consumer<Boolean> unseenSuggestions)
	{
		this.unseenSuggestions = unseenSuggestions;
		this.gson = gson;
		this.clientThread = clientThread;
		this.swing = swing;
		this.routesChanged = routesChanged;
		this.icons = icons;
	}

	void attach(Routes routes, PreHoverPanel panel)
	{
		this.routes = routes;
		this.panel = panel;
	}

	/** The panel asks for the routes as it opens: it got none while it was closed. */
	@Override
	public void opened()
	{
		clientThread.execute(this::refresh);
	}

	/** Sends a copy of the routes to the panel. Client thread. */
	void refresh()
	{
		refresh(routes.getBook().toTree(gson));
	}

	/** Sends the panel a copy of the routes, stored as {@code stored}, if it's open. Client thread. */
	void refresh(JsonObject stored)
	{
		RouteBook live = routes.getBook();
		if (!panel.isOpen())
		{
			boolean unseen = live.hasUnseenSuggestions();
			swing.execute(() -> unseenSuggestions.accept(unseen));
			return;
		}
		RouteBook copy = gson.fromJson(stored, RouteBook.class);
		// Pictures aren't stored, so the JSON has none.
		for (Destination d : copy.getDestinations())
		{
			Destination own = live.destination(d.getId());
			d.setIcon(own == null ? null : own.getIcon());
		}
		for (Target t : copy.getTargets())
		{
			Target own = live.target(t.getId());
			t.setIcon(own == null ? null : own.getIcon());
		}
		Map<String, Image> pictures = icons.apply(copy);
		boolean unseen = copy.hasUnseenSuggestions();
		Integer last = routes.lastDestinationId();
		swing.execute(() ->
		{
			// First: showing them may mark them seen.
			unseenSuggestions.accept(unseen);
			panel.show(copy, pictures, last);
		});
	}

	@Override
	public void setState(int targetId, Target.State state)
	{
		changeTarget(targetId, t -> t.setState(state));
	}

	@Override
	public void restyle(int targetId, Consumer<Style> change)
	{
		// Drawn from the routes' own target, so the route being shown can stay.
		change(() -> routes.getBook().target(targetId), t -> change.accept(t.getStyle()), false);
	}

	@Override
	public void removeTarget(int targetId)
	{
		changeTarget(targetId, t -> routes.getBook().remove(t));
	}

	@Override
	public void resetLandings(int destinationId)
	{
		changeDestination(destinationId, d -> routes.getBook().resetLandings(d));
	}

	@Override
	public void forget(int destinationId)
	{
		changeDestination(destinationId, d -> routes.getBook().forget(d));
	}

	@Override
	public void rename(int destinationId, String name)
	{
		change(() -> routes.getBook().destination(destinationId), d -> d.setName(name), false);
	}

	@Override
	public void setMuted(int destinationId, boolean muted)
	{
		change(() -> routes.getBook().destination(destinationId), d -> d.setMuted(muted), false);
	}

	@Override
	public void setHidden(int destinationId, boolean hidden)
	{
		changeDestination(destinationId, d -> d.setHidden(hidden));
	}

	@Override
	public void dismissSuggestions()
	{
		change(() -> routes.getBook(), b -> b.suggestions().forEach(b::remove), false);
	}

	@Override
	public void suggestionsSeen()
	{
		change(() -> routes.getBook(), b -> b.suggestions().forEach(t -> t.setSeen(true)), false);
	}

	@Override
	public void addSet(String name, int targetId)
	{
		changeTarget(targetId, t -> t.getSets().add(routes.getBook().addSet(name).getId()));
	}

	@Override
	public void setInSet(int targetId, int setId, boolean in)
	{
		changeTarget(targetId, t -> routes.getBook().setInSet(t, setId, in));
	}

	@Override
	public void setSetOn(int setId, boolean on)
	{
		change(() -> routes.getBook().set(setId), s -> s.setOn(on), true);
	}

	@Override
	public void renameSet(int setId, String name)
	{
		change(() -> routes.getBook().set(setId), s -> s.setName(name), false);
	}

	@Override
	public void removeSet(int setId)
	{
		change(() -> routes.getBook().set(setId), s -> routes.getBook().removeSet(s), true);
	}

	private void changeTarget(int id, Consumer<Target> change)
	{
		change(() -> routes.getBook().target(id), change, true);
	}

	private void changeDestination(int id, Consumer<Destination> change)
	{
		change(() -> routes.getBook().destination(id), change, true);
	}

	/** Applies {@code change} to what {@code find} finds on the client thread, or shows the panel it's gone. */
	private <T> void change(Supplier<T> find, Consumer<T> change, boolean affectsRoute)
	{
		clientThread.execute(() ->
		{
			T item = find.get();
			if (item == null)
			{
				refresh();
				return;
			}
			change.accept(item);
			if (affectsRoute)
			{
				routesChanged.run();
			}
			routes.save();
		});
	}
}
