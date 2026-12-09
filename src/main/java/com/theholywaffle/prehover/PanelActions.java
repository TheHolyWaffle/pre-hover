package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Target;
import java.util.concurrent.Executor;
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
		String routesJson = gson.toJson(routes.getBook());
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
		clientThread.execute(() ->
		{
			Target t = routes.getBook().find(target);
			if (t != null)
			{
				t.setEnabled(enabled);
				routesChanged.run();
				routes.save();
			}
			else
			{
				refresh();
			}
		});
	}

	@Override
	public void removeTarget(Target target)
	{
		clientThread.execute(() ->
		{
			Target t = routes.getBook().find(target);
			if (t != null)
			{
				routes.getBook().remove(t);
				routesChanged.run();
				routes.save();
			}
		});
	}

	@Override
	public void resetLandings(int destinationId)
	{
		clientThread.execute(() ->
		{
			Destination d = routes.getBook().destination(destinationId);
			if (d != null)
			{
				routes.getBook().resetLandings(d);
				routesChanged.run();
				routes.save();
			}
		});
	}

	@Override
	public void forget(int destinationId)
	{
		clientThread.execute(() ->
		{
			Destination d = routes.getBook().destination(destinationId);
			if (d != null)
			{
				routes.getBook().forget(d);
				routesChanged.run();
				routes.save();
			}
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
