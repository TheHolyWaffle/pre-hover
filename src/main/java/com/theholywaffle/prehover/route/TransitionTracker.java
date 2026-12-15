package com.theholywaffle.prehover.route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns clicks, animations, scene loads and the player's tile per tick into arrivals. No client: the plugin feeds it.
 * <p>
 * An arrival is reported twice: {@link Listener#arrived} on the tick the transition moves the player (to switch to
 * the live clickbox), and {@link Listener#landed} once they stand still with no animation playing. Some transitions keep moving the player
 * without a click: the POH a tick after the load, agility shortcuts in several hops.
 */
public class TransitionTracker
{
	public interface Listener
	{
		void arrived(Arrival arrival);

		void landed(Arrival arrival);
	}

	/** The most a walk or run moves the player in a tick. */
	static final int JUMP_TILES = 2;
	/** A safety net: stop following an arrival that has neither landed nor been clicked away from in a minute. */
	static final int MAX_SETTLE_TICKS = 100;
	/** An animation this soon after a click, or after the player stopped walking up to its object, belongs to it. */
	static final int ANIMATION_AFTER_CLICK_TICKS = 5;
	/**
	 * A widget or dialog click this soon after the previous click continues its chain (fairy ring code, Confirm), or
	 * later while an interface the chain opened is still open.
	 */
	static final int CHAIN_STEP_TICKS = 10;
	/**
	 * A chain is stale this long after its last click, or after the player last got closer to its object, unless an
	 * interface it opened is still open.
	 */
	static final int CHAIN_TIMEOUT_TICKS = 30;

	private final Listener listener;

	private final List<ClickKey> chain = new ArrayList<>();
	private int lastClickTick = -1000;
	private int chainStartTick = -1000;
	/** The last tick the player got closer to the object the chain starts at, walking up to it. */
	private int approachTick = -1000;
	private int approachDistance = Integer.MAX_VALUE;
	/** Interface → tick it opened, while open. */
	private final Map<Integer, Integer> openInterfaces = new HashMap<>();
	/**
	 * The same object clicked twice in one tick, before the first click moved the player: the game does both, as a
	 * shortcut crossed there and back. Starts the next chain once the first arrives.
	 */
	private ClickKey queued;
	/** The chain is a {@link #queued} click: dropped if the player comes to rest without it moving them. */
	private boolean fromQueue;
	/**
	 * A walk was clicked on this tick: the chain ends once the tick's move is seen. The game still does a click made
	 * earlier in the same tick (Cross, then Walk here: the hop, then the walk).
	 */
	private int resetTick = -1;
	/** The tick of the last walk click. */
	private int walkClickTick = -1000;
	/**
	 * The chain whose animation is playing. Spam-casting clicks the next cast before this one lands, so the chain
	 * moves here when its animation starts.
	 */
	private List<ClickKey> flight;
	private int flightClickTick;
	private int lastMoveTick = -1000;
	private Tile lastWorld;
	private Tile lastKey;
	/** A blocked 1-tile step with no animation: walking onto the object clicked, or the first of a climb's. */
	private int blockedStepTick = -1000;
	/** The last tick the player made a move walking can't make. */
	private int blockedMoveTick = -1000;
	private Tile blockedStepFrom;
	private boolean loading;

	private boolean castPending;
	private boolean castPlaying;
	private boolean castSpotAnim;
	private int castEndTick = -1000;

	/** Any animation of the player, click-triggered or not: forced movement keeps going while one plays. */
	private boolean animating;
	private int animationEndTick = -1000;

	/** Arrived but still moving; landing follows the player. */
	private Arrival unsettled;
	private int unsettledMoveTick;
	/** {dx, dy} of {@link #unsettled}'s last move when it was a 1-tile step walking can't make; else null. */
	private int[] balanceStep;
	/** The world tile {@link #unsettled} first put the player on. */
	private Tile appeared;
	/** A click came while {@link #unsettled} could still be moved by its load, so the player may walk off instead. */
	private boolean clickedWhileSettling;

	public TransitionTracker(Listener listener)
	{
		this.listener = listener;
	}

	/** The clicks of the transition that may be under way, oldest first; empty when none. */
	public List<ClickKey> getPending()
	{
		return Collections.unmodifiableList(flight != null ? flight : chain);
	}

	/** Tick of the last click of {@link #getPending()}. */
	public int getPendingClickTick()
	{
		return flight != null ? flightClickTick : lastClickTick;
	}

	/** Whether the last arrival was a scene load the player may still be moved after, as the POH does a tick later. */
	public boolean isSettlingAfterLoad()
	{
		return unsettled != null && unsettled.getReason() == Arrival.Reason.LOADING;
	}

	public int getLastMoveTick()
	{
		return lastMoveTick;
	}

	/** A click that sent something to the server; null for one that can't start a transition, like walking. */
	public void click(ClickKey key, int tick)
	{
		if (unsettled != null && inLoadSettle(tick))
		{
			// The game may still move the player onto the landing (the POH a tick after its load); that move decides.
			clickedWhileSettling = true;
		}
		else if (unsettled != null && key != null && !onBalance(tick))
		{
			// A walk lands it only with a move walking can make: the game finishes a climb or balance first.
			land();
		}
		if (key != null && key.getKind() == ClickKey.Kind.OBJECT && tick == lastClickTick && chain.size() == 1
			&& key.equals(chain.get(0)))
		{
			queued = key;
			return;
		}
		queued = null;
		fromQueue = false;
		if (key == null)
		{
			resetTick = chain.isEmpty() ? -1 : tick;
			walkClickTick = tick;
			return;
		}
		resetTick = -1;
		// Walking up to a menu and reading it can take longer than a step; a pick is only made from a menu the chain
		// opened.
		int step = key.getKind() == ClickKey.Kind.PICK ? CHAIN_TIMEOUT_TICKS : CHAIN_STEP_TICKS;
		boolean continues = !chain.isEmpty() && (tick - lastClickTick <= step || chainInterfaceOpen())
			&& key.continuesChain() && !key.equals(chain.get(chain.size() - 1));
		if (!continues)
		{
			chain.clear();
			if (!key.isRoot())
			{
				return;
			}
			chainStartTick = tick;
			approachTick = -1000;
			approachDistance = distanceToChainObject(key, lastKey);
		}
		chain.add(key);
		lastClickTick = tick;
	}

	public void animationStarted(int tick, boolean spotAnim)
	{
		animating = true;
		if (tick - Math.max(lastClickTick, approachTick) > ANIMATION_AFTER_CLICK_TICKS || chain.isEmpty())
		{
			return;
		}
		// Spam-casting starts the next cast before the end-of-cast check would have run. Not on a load tick: the
		// old cast's end and the new scene's animation can come together there.
		if (!loading)
		{
			resolveSameTile(tick);
		}
		castPending = true;
		castPlaying = true;
		castSpotAnim = spotAnim;
		flight = new ArrayList<>(chain);
		flightClickTick = lastClickTick;
		chain.clear();
	}

	public void animationEnded(int tick)
	{
		if (animating)
		{
			animating = false;
			animationEndTick = tick;
		}
		if (castPlaying)
		{
			castPlaying = false;
			castEndTick = tick;
		}
	}

	public void spotAnimChanged(boolean present)
	{
		castSpotAnim |= castPending && present;
	}

	public void loading()
	{
		loading = true;
	}

	public void interfaceOpened(int group, int tick)
	{
		openInterfaces.put(group, tick);
	}

	public void interfaceClosed(int group)
	{
		openInterfaces.remove(group);
	}

	/**
	 * An interface the chain opened is still open: the player is still reading it. One that opened in reply to its
	 * clicks, not an overlay that loads on its own later.
	 */
	public boolean chainInterfaceOpen()
	{
		int lastStep = Math.max(lastClickTick, approachTick);
		return !chain.isEmpty() && openInterfaces.values().stream()
			.anyMatch(t -> t >= chainStartTick && t <= lastStep + CHAIN_STEP_TICKS);
	}

	/** Tiles from {@code at} to the object the chain starting with {@code first} was clicked on; none for other clicks. */
	private static int distanceToChainObject(ClickKey first, Tile at)
	{
		Tile object = first.getLocation();
		return object == null || at == null || object.getPlane() != at.getPlane() ? Integer.MAX_VALUE
			: object.chebyshev(at);
	}

	/** Once per game tick with the player's world tile and its key tile (the template tile in instances). */
	public void tick(int tick, Tile world, Tile key)
	{
		tick(tick, world, key, TickSignals.NONE);
	}

	/** As {@link #tick(int, Tile, Tile)}, with what the client shows of the player. */
	public void tick(int tick, Tile world, Tile key, TickSignals signals)
	{
		boolean moved = lastWorld != null && !world.equals(lastWorld);
		if (moved)
		{
			boolean plane = world.getPlane() != lastWorld.getPlane();
			int tiles = world.chebyshev(lastWorld);
			boolean walk = !plane && tiles <= JUMP_TILES && signals.isWalkable();
			boolean blockedOne = !plane && tiles == 1 && !signals.isWalkable();
			int[] step = blockedOne ? new int[]{world.getX() - lastWorld.getX(), world.getY() - lastWorld.getY()} : null;
			boolean blockedStep = blockedOne && !castPlaying;
			if (!signals.isWalkable())
			{
				blockedMoveTick = tick;
			}
			// Another blocked step right after: crossing rocks that play no animation, from before the first.
			boolean blockedRun = blockedStep && tick == blockedStepTick + 1;
			Arrival.Reason reason =
				// The map reloads as the player walks on, too.
				loading && !walk ? Arrival.Reason.LOADING
				: plane ? Arrival.Reason.PLANE
				// A run moves 2 tiles too; one that walking can't make went over an obstacle. So did a blocked
				// 1-tile step while the click's animation plays (a stile); before it, the step is walking into the
				// object clicked (a fairy ring), before its own teleport.
				: tiles > JUMP_TILES || !signals.isWalkable() && (tiles == JUMP_TILES || castPlaying)
					|| blockedRun ? Arrival.Reason.JUMP
				// A teleport moves the player as its animation ends; a step while it plays is the walk before it, and
				// one later is a walk after an animation that wasn't a teleport. Without a teleport graphic, a step
				// right after picking or composting is the walk to the next patch.
				: castPending && !castPlaying && tick - castEndTick <= 1 && castSpotAnim ? Arrival.Reason.CAST
				: null;
			// Only a move walking can make: the game finishes a balance before it walks the player anywhere.
			boolean walked = unsettled != null && walkClickTick >= unsettled.getTick() && !inLoadSettle(tick)
				&& walk && !stepsOffBalance(world);
			// The click queued behind it crosses back; one moving on the same way is the same crossing (a tightrope
			// clicked again while walking up to it).
			boolean queuedStarts = fromQueue && !continuesArrival(key);
			if (unsettled != null && (queuedStarts || walked || !partOfArrival(tick, world, signals)))
			{
				// Walking off: minimap clicks send no menu event, so this is the first sign of them.
				land();
			}
			if (unsettled != null)
			{
				unsettled = new Arrival(unsettled.getTrigger(), unsettled.getFrom(), key, unsettled.getTick(),
					unsettled.getReason(), unsettled.getTailTicks(), null, 0);
				unsettledMoveTick = tick;
				balanceStep = step;
			}
			else if (reason != null && (flight != null || !chain.isEmpty()))
			{
				arrive(tick, world, key, reason, blockedRun ? blockedStepFrom : lastKey);
				balanceStep = step;
			}
			else
			{
				lastMoveTick = tick;
				if (blockedStep)
				{
					blockedStepTick = tick;
					blockedStepFrom = lastKey;
				}
			}
		}
		// Not while the game moves the player over the object clicked: it ignores the walk (onto a tightrope).
		if (resetTick >= 0 && tick >= resetTick && tick != blockedMoveTick)
		{
			chain.clear();
			resetTick = -1;
		}
		if (!chain.isEmpty())
		{
			int distance = distanceToChainObject(chain.get(0), key);
			if (distance < approachDistance)
			{
				approachTick = tick;
				approachDistance = distance;
			}
		}
		loading = false;
		lastWorld = world;
		lastKey = key;
		boolean still = tick > unsettledMoveTick && !animating && tick > animationEndTick && signals.isDrawnOnTile();
		if (unsettled != null && (still || tick - unsettled.getTick() >= MAX_SETTLE_TICKS))
		{
			if (fromQueue)
			{
				// At rest without the queued click moving them: the game did the first one only.
				chain.clear();
				fromQueue = false;
			}
			land();
		}
		if (tick > castEndTick + 1)
		{
			resolveSameTile(tick);
		}
		if (!chain.isEmpty() && (tick - Math.max(lastClickTick, approachTick) > CHAIN_TIMEOUT_TICKS
			&& !chainInterfaceOpen() || castDidNotStart(tick)))
		{
			chain.clear();
		}
		if (flight != null && !castPending && tick - flightClickTick > CHAIN_TIMEOUT_TICKS)
		{
			flight = null;
		}
	}

	/** A move from the last key tile to {@code key} goes the way {@link #unsettled} moved the player, on both axes. */
	private boolean continuesArrival(Tile key)
	{
		Tile from = unsettled == null ? null : unsettled.getFrom();
		Tile to = unsettled == null ? null : unsettled.getLanding();
		return from != null && to != null && lastKey != null
			&& Integer.signum(key.getX() - lastKey.getX()) == Integer.signum(to.getX() - from.getX())
			&& Integer.signum(key.getY() - lastKey.getY()) == Integer.signum(to.getY() - from.getY());
	}

	/** On a tightrope: the game moves the player on whatever they click, so a click doesn't end its arrival. */
	private boolean onBalance(int tick)
	{
		return balanceStep != null && tick <= unsettledMoveTick + 1;
	}

	/**
	 * The step off a tightrope's or rocks' end: on in the same direction before the player came to rest (the arrival
	 * lands then), though walking could make it.
	 */
	private boolean stepsOffBalance(Tile world)
	{
		return balanceStep != null
			&& world.getX() - lastWorld.getX() == balanceStep[0] && world.getY() - lastWorld.getY() == balanceStep[1];
	}

	/**
	 * A spell or item teleport starts its animation right away (or opens a menu, whose click continues the chain).
	 * Without either it didn't go through: a spell cast where it can't be.
	 */
	private boolean castDidNotStart(int tick)
	{
		ClickKey last = chain.get(chain.size() - 1);
		return (last.getKind() == ClickKey.Kind.TAB || last.getKind() == ClickKey.Kind.ITEM)
			&& tick - lastClickTick > ANIMATION_AFTER_CLICK_TICKS;
	}

	/**
	 * Forced movement: while the transition's animation plays, or a move walking can't make (a balance). Or the
	 * POH's settle right after the load. Not a move that starts while the last still plays: a run is drawn tiles
	 * behind too.
	 */
	private boolean partOfArrival(int tick, Tile world, TickSignals signals)
	{
		if (animating || tick == animationEndTick || !signals.isWalkable() || stepsOffBalance(world))
		{
			return true;
		}
		if (!inLoadSettle(tick))
		{
			return false;
		}
		// After a click, a step a walk can make is the walk; the load's own move changes plane or jumps.
		return !clickedWhileSettling || world.getPlane() != lastWorld.getPlane()
			|| world.chebyshev(lastWorld) > JUMP_TILES;
	}

	private boolean inLoadSettle(int tick)
	{
		return unsettled.getReason() == Arrival.Reason.LOADING && tick - unsettled.getTick() <= 1;
	}

	private void resolveSameTile(int tick)
	{
		if (castPending && !castPlaying)
		{
			castPending = false;
			if (castSpotAnim && flight != null && lastKey != null)
			{
				arrive(tick, lastWorld, lastKey, Arrival.Reason.CAST_SAME_TILE, lastKey);
				land();
			}
			else
			{
				// An animation that ended without moving the player or a teleport graphic (drinking from a pool)
				// wasn't a transition.
				flight = null;
			}
		}
	}

	private void arrive(int tick, Tile world, Tile landing, Arrival.Reason reason, Tile from)
	{
		castPending = false;
		castPlaying = false;
		List<ClickKey> trigger;
		int clickTick;
		if (flight != null)
		{
			trigger = flight;
			clickTick = flightClickTick;
			flight = null;
		}
		else
		{
			trigger = new ArrayList<>(chain);
			clickTick = lastClickTick;
			chain.clear();
		}
		fromQueue = false;
		if (queued != null && chain.isEmpty())
		{
			chain.add(queued);
			lastClickTick = tick;
			fromQueue = true;
		}
		queued = null;
		unsettled = new Arrival(trigger, from, landing, tick, reason, tick - Math.max(clickTick, lastMoveTick),
			null, 0);
		unsettledMoveTick = tick;
		balanceStep = null;
		appeared = world;
		clickedWhileSettling = false;
		listener.arrived(unsettled);
	}

	private void land()
	{
		Arrival a = unsettled;
		unsettled = null;
		int[] standIn = appeared == null || appeared.chebyshev(lastWorld) == 0 ? null
			: new int[]{appeared.getX() - lastWorld.getX(), appeared.getY() - lastWorld.getY()};
		listener.landed(a.withStandIn(standIn).withMoveTicks(unsettledMoveTick - a.getTick()));
	}
}
