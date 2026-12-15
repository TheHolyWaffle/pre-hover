package com.theholywaffle.prehover;

import com.google.gson.Gson;
import com.theholywaffle.prehover.route.ClickKey;
import com.theholywaffle.prehover.route.Destination;
import com.theholywaffle.prehover.route.RouteBook;
import com.theholywaffle.prehover.route.Tile;
import com.theholywaffle.prehover.route.TransitionTracker;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.client.config.ConfigManager;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The POH's Spiritual Fairy Tree, with a code learned through it both with and without dialling. */
public class RoutesFairyRingTest
{
	private static final Tile TREE = new Tile(1964, 7043, 2);
	private static final Tile LIBRARY = new Tile(1639, 3868, 0);
	private static final ClickKey CONFIGURE = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-configure", TREE);
	private static final ClickKey LAST_CIS = new ClickKey(ClickKey.Kind.OBJECT, 29229, "Ring-last-destination (CIS)",
		TREE);
	private static final ClickKey USE_CIS = new ClickKey(ClickKey.Kind.WIDGET, 24969357, "Use code C I S", null);
	private static final int CODE_INTERFACE = 398;

	@Test
	public void choosingACodeInTheDialogPredictsNothingUntilOneIsPicked()
	{
		Client client = mock(Client.class);
		Fixtures.worldView(client, 1900, 7000, 2);
		PreHoverConfig config = mock(PreHoverConfig.class);
		when(config.minArrivals()).thenReturn(1);
		Routes routes = new Routes(client, config, mock(ConfigManager.class), new Gson(), null, json -> { }, a -> { });
		RouteBook book = routes.getBook();
		Destination cis = book.record(List.of(LAST_CIS), null, TREE, LIBRARY, 4);
		book.record(List.of(CONFIGURE), null, TREE, LIBRARY, 4);

		TransitionTracker tracker = routes.getTracker();
		tracker.tick(1, TREE, TREE);
		tracker.click(CONFIGURE, 2);
		// Straight to the last destination, before any dialog.
		assertSame(cis, routes.predict().getDestination());

		tracker.interfaceOpened(CODE_INTERFACE, 3);
		assertNull(routes.predict());
		tracker.click(USE_CIS, 10);
		assertSame(cis, routes.predict().getDestination());
	}
}
