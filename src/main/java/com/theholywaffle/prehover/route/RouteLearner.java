package com.theholywaffle.prehover.route;

import java.util.List;
import lombok.Getter;

/**
 * Turns a {@link TransitionTracker}'s arrivals into routes, and says where the clicks so far lead. No client: the
 * plugin feeds it, and so do replays of recorded sessions.
 */
public class RouteLearner
{
	private final TransitionTracker tracker;
	private final RouteBook book;

	/** A menu a key or script can pick from was up for the clicks so far, so a pick may have gone unseen. */
	private boolean menuShown;
	/** {@link #menuShown} for the arrival that hasn't landed yet. */
	private boolean arrivalMenuShown;
	/** Arrived but not landed yet: a teleport's animation can wind down for a few ticks after it. */
	@Getter
	private Arrival arriving;
	/** The last arrival once the player stood still: the POH moves them a tick after the load. */
	@Getter
	private Arrival lastLanded;
	/** Where {@link #lastLanded} was recorded. */
	@Getter
	private Destination landedAt;

	public RouteLearner(TransitionTracker tracker, RouteBook book)
	{
		this.tracker = tracker;
		this.book = book;
	}

	/** Before the tracker sees the click; null for a walk. */
	public void clicked(ClickKey key)
	{
		if (key == null || !key.continuesChain())
		{
			menuShown = false;
		}
	}

	/** A menu that opened on {@code openedTick} shows entries to pick from. */
	public void menuShown(int openedTick)
	{
		if (!tracker.getPending().isEmpty() && openedTick >= tracker.getPendingClickTick())
		{
			menuShown = true;
		}
	}

	public void arrived(Arrival arrival)
	{
		arrivalMenuShown = menuShown;
		menuShown = false;
		arriving = arrival;
	}

	/** Records the arrival and returns where. */
	public Destination landed(Arrival arrival)
	{
		String before = cameFrom();
		lastLanded = arrival;
		arriving = null;
		landedAt = book.record(arrival.getTrigger(), before, arrival.getFrom(), arrival.getLanding(),
			arrival.getTailTicks(), arrival.getMoveTicks(), arrivalMenuShown);
		return landedAt;
	}

	/** Where the clicks so far lead, for the player on {@code here} (null when unknown); null when unknown. */
	public RouteBook.Route predict(int minArrivals, Tile here)
	{
		List<ClickKey> pending = tracker.getPending();
		if (pending.isEmpty() || tracker.chainInterfaceOpen() && book.ringWithoutCode(pending))
		{
			// Choosing a code in the ring's dialog: any code may follow.
			return null;
		}
		return book.predict(pending, cameFrom(), minArrivals, here);
	}

	/** The destination of the arrival that hasn't landed yet, for the player on {@code here}; null when none. */
	public Destination arrivingDestination(Tile here)
	{
		return arriving == null ? null : book.destinationFor(arriving.getTrigger(), here);
	}

	/** The chain key of the last arrival: how the player got to where the next transition starts. */
	public String cameFrom()
	{
		return lastLanded == null ? null : RouteBook.chainKey(lastLanded.getTrigger());
	}
}
