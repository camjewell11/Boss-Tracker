package com.camjewell.bosstracker.history;

import java.util.HashMap;
import java.util.Map;

/**
 * Values a boss's all-time loot at what it was worth when it dropped, for the boss search. The
 * all-time loot keeps only quantities, so the prices come from the saved sessions (and the running
 * one), each of which saved every item's price when it dropped. Some of an item's all-time
 * quantity may have no saved price: from sessions saved before prices were, deleted from History,
 * or opened outside a session. That part is valued at today's price.
 */
public final class EarnedValues
{
	private final Map<Integer, Integer> pricedQuantities = new HashMap<>();
	private final Map<Integer, Double> pricedValues = new HashMap<>();

	/** Adds one session's loot, valued at its prices when it dropped; items it saved no price for are skipped. */
	public void add(Map<Integer, Integer> loot, Map<Integer, Long> pricesAtDrop)
	{
		if (loot == null || pricesAtDrop == null)
		{
			return;
		}
		for (Map.Entry<Integer, Integer> item : loot.entrySet())
		{
			Long price = pricesAtDrop.get(item.getKey());
			if (price != null)
			{
				pricedQuantities.merge(item.getKey(), item.getValue(), Integer::sum);
				pricedValues.merge(item.getKey(), (double) price * item.getValue(), Double::sum);
			}
		}
	}

	/** What {@code quantity} of an item, its all-time total, earned. */
	public double value(int itemId, int quantity, long currentPrice)
	{
		int priced = pricedQuantities.getOrDefault(itemId, 0);
		if (priced == 0)
		{
			return (double) currentPrice * quantity;
		}
		double pricedValue = pricedValues.get(itemId);
		if (priced >= quantity)
		{
			// The sessions hold more than the all-time total (some of it was deleted): scale down
			return pricedValue * quantity / priced;
		}
		return pricedValue + (double) currentPrice * (quantity - priced);
	}
}
