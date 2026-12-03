package com.camjewell.bosstracker.loot;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Getter;

/**
 * One kill's drops in the running session, for the side panel's By Kill view. Only the boss's own
 * loot (and a pet that came with it): minion drops, perfect-kill bonuses, caches and supplies stay
 * in their own totals. Immutable, so the panel can read it while the client thread adds more.
 */
@Getter
public final class KillLoot
{
	/** The kill count from the kill's chat message, or -1 if none came with it. */
	private final int killCount;
	private final Instant time;
	/** The game tick it dropped, to match a pet message to it. */
	private final int tick;
	private final Map<Integer, Integer> items;

	KillLoot(int killCount, Instant time, int tick, Map<Integer, Integer> items)
	{
		this.killCount = killCount;
		this.time = time;
		this.tick = tick;
		this.items = Collections.unmodifiableMap(new LinkedHashMap<>(items));
	}

	KillLoot withItem(int itemId, int quantity)
	{
		Map<Integer, Integer> updated = new LinkedHashMap<>(items);
		updated.merge(itemId, quantity, Integer::sum);
		return new KillLoot(killCount, time, tick, updated);
	}
}
