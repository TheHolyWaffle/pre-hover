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
	/** The last arrival, until the ticks it took to free the player are counted; else null. */
	private Arrival uncounted;
	/** What {@link #uncounted} was recorded under, once it landed; else null. */
	private Destination.TriggerStats uncountedStats;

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
		uncounted = arrival;
		uncountedStats = null;
	}

	/** After the tracker saw a game tick: counts how long the last arrival took to free the player, once it did. */
	public void ticked()
	{
		if (uncountedStats != null && tracker.getFreeTick() >= 0)
		{
			if (uncountedStats.getFreeTicks() == null)
			{
				uncountedStats.setFreeTicks(new FreeTicks());
			}
			uncountedStats.getFreeTicks().add(tracker.getArrivalProgress(), tracker.getFreeTick(),
				startsAtObject(uncounted.getTrigger()));
			uncounted = null;
			uncountedStats = null;
		}
	}

	/**
	 * The tick the transition to {@code d} should free the player on, as known after game tick {@code now}: the
	 * first on which the game takes clicks again. -1 when there's no telling: the first time, when it varied, while a
	 * menu or dialog the clicks opened is still up, or when it's over in a tick anyway. {@code covered}: a fade or
	 * loading interface is up, so what opened came with that and isn't a menu.
	 */
	public int expectedFreeTick(Destination d, int now, boolean covered, FreeTicks.Walk walk)
	{
		boolean arrived = isHeld();
		List<ClickKey> clicks = arrived ? uncounted.getTrigger() : tracker.getPending();
		Progress p = arrived ? tracker.getArrivalProgress() : tracker.getPendingProgress();
		if (p == null || !arrived && p.getAnimationTick() < 0 && !covered && tracker.chainInterfaceOpen())
		{
			return -1;
		}
		Destination.TriggerStats stats = d.getTriggers().get(RouteBook.chainKey(clicks));
		if (stats == null || stats.getFreeTicks() == null)
		{
			return -1;
		}
		// An NPC moves about, so there's no telling where the walk up to it ends.
		boolean npc = clicks.get(0).getKind() == ClickKey.Kind.NPC;
		return stats.getFreeTicks().expected(p, now, npc ? null : walk, npc || startsAtObject(clicks));
	}

	/**
	 * The last arrival hasn't freed the player yet. A teleport cast since shows it did, though nothing told: an
	 * animation that went on right into the cast's, as planting a seed right before it.
	 */
	boolean isHeld()
	{
		if (uncounted == null || tracker.getFreeTick() >= 0)
		{
			return false;
		}
		Progress next = tracker.getPendingProgress();
		if (next == null || next.getAnimationTick() <= tracker.getArrivalProgress().getArrivalTick())
		{
			return true;
		}
		ClickKey.Kind kind = tracker.getPending().get(0).getKind();
		return kind != ClickKey.Kind.TAB && kind != ClickKey.Kind.ITEM;
	}

	/** The player walks up to an object clicked, but not once a menu it opened was picked from. */
	private static boolean startsAtObject(List<ClickKey> clicks)
	{
		return clicks.size() == 1 && clicks.get(0).getKind() == ClickKey.Kind.OBJECT;
	}

	/** Records the arrival and returns where. */
	public Destination landed(Arrival arrival)
	{
		String before = cameFrom();
		lastLanded = arrival;
		arriving = null;
		landedAt = book.record(arrival.getTrigger(), before, arrival.getFrom(), arrival.getLanding(),
			arrival.getTailTicks(), arrival.getMoveTicks(), arrivalMenuShown);
		if (uncounted != null)
		{
			// Null when filed under another way in, as a pick went unseen: its ticks would count from the wrong click.
			uncountedStats = landedAt.getTriggers().get(RouteBook.chainKey(arrival.getTrigger()));
			ticked();
		}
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
