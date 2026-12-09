package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;

/** Carries out the side panel's changes to the routes on the client thread, and sends the panel copies of them. */
@Slf4j
final class PanelActions implements PreHoverPanel.Actions
{
	private final Gson gson;
	private final Executor clientThread;
	private final Executor swing;
	/** Drops the route being shown, on the client thread, after a change that may affect it. */
	private final Runnable routesChanged;
	private Routes routes;
	private PreHoverPanel panel;
	/** The routes as JSON at the last change, for export from the Swing thread. */
	private volatile String json;

	PanelActions(Gson gson, Executor clientThread, Executor swing, Runnable routesChanged)
	{
		this.gson = gson;
		this.clientThread = clientThread;
		this.swing = swing;
		this.routesChanged = routesChanged;
	}

	void attach(Routes routes, PreHoverPanel panel)
	{
		this.routes = routes;
		this.panel = panel;
	}

	/** Sends a copy of the routes to the panel. Client thread. */
	void refresh()
	{
		refresh(gson.toJson(routes.getBook()));
	}

	/** Sends the panel a copy of the routes stored as {@code routesJson}. Client thread. */
	void refresh(String routesJson)
	{
		json = routesJson;
		RouteBook copy = gson.fromJson(routesJson, RouteBook.class);
		swing.execute(() -> panel.show(copy));
	}

	@Override
	public void rename(int destinationId, String name)
	{
		clientThread.execute(() ->
		{
			Destination d = routes.getBook().destination(destinationId);
			if (d != null && !name.isBlank())
			{
				d.setName(name.trim());
				routes.save();
			}
			else
			{
				// Put the old name back in the panel.
				refresh();
			}
		});
	}

	@Override
	public void setEnabled(Target target, boolean enabled)
	{
		changeTarget(target, t -> t.setEnabled(enabled));
	}

	@Override
	public void removeTarget(Target target)
	{
		changeTarget(target, t -> routes.getBook().remove(t));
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

	private void changeTarget(Target copy, Consumer<Target> change)
	{
		change(() -> routes.getBook().find(copy), change);
	}

	private void changeDestination(int id, Consumer<Destination> change)
	{
		change(() -> routes.getBook().destination(id), change);
	}

	/** Applies {@code change} to what {@code find} finds on the client thread, or shows the panel it's gone. */
	private <T> void change(Supplier<T> find, Consumer<T> change)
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
			routesChanged.run();
			routes.save();
		});
	}

	@Override
	public String export()
	{
		return json == null ? "{}" : json;
	}

	@Override
	public String importJson(String imported)
	{
		RouteBook book;
		try
		{
			book = RouteBook.fromJson(gson, imported);
		}
		catch (IllegalArgumentException e)
		{
			log.debug("Rejected import", e);
			return "That isn't a Pre-Hover export.";
		}
		clientThread.execute(() ->
		{
			routesChanged.run();
			routes.replace(book);
		});
		return null;
	}
}
