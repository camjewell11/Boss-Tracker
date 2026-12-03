package com.camjewell.bosstracker.history;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class EarnedValuesTest
{
	private static final int UNIQUE = 1;
	private static final int OTHER = 2;
	private static final double DELTA = 0.001;

	private final EarnedValues earned = new EarnedValues();

	private static Map<Integer, Integer> loot(int itemId, int quantity)
	{
		return Collections.singletonMap(itemId, quantity);
	}

	private static Map<Integer, Long> prices(int itemId, long price)
	{
		Map<Integer, Long> prices = new HashMap<>();
		prices.put(itemId, price);
		return prices;
	}

	/** A unique that's since dropped in price still shows what it was worth. */
	@Test
	public void lootIsValuedAtItsPriceWhenItDropped()
	{
		earned.add(loot(UNIQUE, 1), prices(UNIQUE, 50_000_000L));
		earned.add(loot(UNIQUE, 1), prices(UNIQUE, 40_000_000L));

		assertEquals(90_000_000, earned.value(UNIQUE, 2, 30_000_000L), DELTA);
	}

	@Test
	public void quantityWithNoSavedPriceUsesTodays()
	{
		earned.add(loot(UNIQUE, 1), prices(UNIQUE, 50_000_000L));
		// A session saved before prices were
		earned.add(loot(UNIQUE, 1), null);

		assertEquals(80_000_000, earned.value(UNIQUE, 2, 30_000_000L), DELTA);
		assertEquals(300, earned.value(OTHER, 3, 100), DELTA);
	}

	/** All-time data deleted while History was kept: the sessions hold more than the total. */
	@Test
	public void sessionsHoldingMoreThanTheTotalAreScaledDown()
	{
		earned.add(loot(UNIQUE, 4), prices(UNIQUE, 100));

		assertEquals(200, earned.value(UNIQUE, 2, 999), DELTA);
	}

	@Test
	public void anItemASessionSavedNoPriceForIsSkipped()
	{
		earned.add(loot(UNIQUE, 1), prices(OTHER, 5));

		assertEquals(70, earned.value(UNIQUE, 1, 70), DELTA);
	}
}
