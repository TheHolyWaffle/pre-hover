package com.theholywaffle.prehover.route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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

	static final int JUMP_TILES = 2;
	/** Stop following an arrival's moves after this many ticks, still or not. */
	static final int MAX_SETTLE_TICKS = 8;
	/** An animation this soon after a click belongs to it. */
	static final int ANIMATION_AFTER_CLICK_TICKS = 5;
	/** A widget or dialog click this soon after the previous click continues its chain (fairy ring code, Confirm). */
	static final int CHAIN_STEP_TICKS = 10;
	/** A chain with no transition this long after its last click is stale. */
	static final int CHAIN_TIMEOUT_TICKS = 30;

	private final Listener listener;

	private final List<ClickKey> chain = new ArrayList<>();
	private int lastClickTick = -1000;
	/**
	 * The chain whose animation is playing. Spam-casting clicks the next cast before this one lands, so the chain
	 * moves here when its animation starts.
	 */
	private List<ClickKey> flight;
	private int flightClickTick;
	private int lastMoveTick = -1000;
	private Tile lastWorld;
	private Tile lastKey;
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
		else if (unsettled != null)
		{
			land();
		}
		if (key == null)
		{
			chain.clear();
			return;
		}
		// Walking up to a menu and reading it can take longer than a step; a pick is only made from a menu the chain
		// opened.
		int step = key.getKind() == ClickKey.Kind.PICK ? CHAIN_TIMEOUT_TICKS : CHAIN_STEP_TICKS;
		boolean continues = !chain.isEmpty() && tick - lastClickTick <= step && key.continuesChain()
			&& !key.equals(chain.get(chain.size() - 1));
		if (!continues)
		{
			chain.clear();
			if (!key.isRoot())
			{
				return;
			}
		}
		chain.add(key);
		lastClickTick = tick;
	}

	public void animationStarted(int tick, boolean spotAnim)
	{
		animating = true;
		if (tick - lastClickTick > ANIMATION_AFTER_CLICK_TICKS || chain.isEmpty())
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

	/** Once per game tick with the player's world tile and its key tile (the template tile in instances). */
	public void tick(int tick, Tile world, Tile key)
	{
		boolean moved = lastWorld != null && !world.equals(lastWorld);
		if (moved)
		{
			boolean plane = world.getPlane() != lastWorld.getPlane();
			Arrival.Reason reason = loading ? Arrival.Reason.LOADING
				: plane ? Arrival.Reason.PLANE
				: world.chebyshev(lastWorld) > JUMP_TILES ? Arrival.Reason.JUMP
				// A teleport moves the player as its animation ends; a step while it plays is the walk before it, and
				// one later is a walk after an animation that wasn't a teleport. Without a teleport graphic, a step
				// right after picking or composting is the walk to the next patch.
				: castPending && !castPlaying && tick - castEndTick <= 1 && castSpotAnim ? Arrival.Reason.CAST
				: null;
			if (unsettled != null && !partOfArrival(tick, world))
			{
				// Walking off; minimap clicks send no menu event, so this is the first sign of it.
				land();
			}
			if (unsettled != null)
			{
				unsettled = new Arrival(unsettled.getTrigger(), unsettled.getFrom(), key, unsettled.getTick(),
					unsettled.getReason(), unsettled.getTailTicks(), null);
				unsettledMoveTick = tick;
			}
			else if (reason != null && (flight != null || !chain.isEmpty()))
			{
				arrive(tick, world, key, reason);
			}
			else
			{
				lastMoveTick = tick;
			}
		}
		loading = false;
		lastWorld = world;
		lastKey = key;
		boolean still = tick > unsettledMoveTick && !animating && tick > animationEndTick;
		if (unsettled != null && (still || tick - unsettled.getTick() >= MAX_SETTLE_TICKS))
		{
			land();
		}
		if (tick > castEndTick + 1)
		{
			resolveSameTile(tick);
		}
		if (!chain.isEmpty() && (tick - lastClickTick > CHAIN_TIMEOUT_TICKS || castDidNotStart(tick)))
		{
			chain.clear();
		}
		if (flight != null && !castPending && tick - flightClickTick > CHAIN_TIMEOUT_TICKS)
		{
			flight = null;
		}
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

	/** Forced movement while the transition's animation plays, or the POH's settle right after the load. */
	private boolean partOfArrival(int tick, Tile world)
	{
		if (animating || tick == animationEndTick)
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
				arrive(tick, lastWorld, lastKey, Arrival.Reason.CAST_SAME_TILE);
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

	private void arrive(int tick, Tile world, Tile landing, Arrival.Reason reason)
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
		unsettled = new Arrival(trigger, lastKey, landing, tick, reason, tick - Math.max(clickTick, lastMoveTick),
			null);
		unsettledMoveTick = tick;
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
		listener.landed(a.withStandIn(standIn));
	}
}
