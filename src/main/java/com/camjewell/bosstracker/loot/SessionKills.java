package com.camjewell.bosstracker.loot;

import com.camjewell.bosstracker.boss.Boss;
import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import net.runelite.client.game.ItemStack;

/**
 * The running session's boss loot, one entry per kill, for the side panel's By Kill view. Kept
 * only while the session runs: History stores a session's loot as totals.
 *
 * <p>Written on the client thread and read on the Swing thread, hence the copy-on-write list of
 * immutable entries.
 */
final class SessionKills
{
	/**
	 * How many ticks after a kill's loot its pet message can still arrive. Within that, the pet
	 * joins the kill; otherwise it waits for the next kill's loot, as the message usually comes
	 * first.
	 */
	private static final int PET_AFTER_LOOT_TICKS = 2;

	private final List<KillLoot> kills = new CopyOnWriteArrayList<>();

	/** The last kill count message's boss and count, until a kill of that boss takes it. */
	private Boss killCountBoss;
	private int killCount = -1;

	/** A pet whose message came before its kill's loot, or -1. */
	private int pendingPetItemId = -1;

	/** Called on the client thread for each kill count message. */
	void onKillCount(Boss boss, int count)
	{
		killCountBoss = boss;
		killCount = count;
	}

	/**
	 * Called on the client thread with one kill's boss loot, and the perfect-kill bonus split off
	 * it (empty unless the kill was perfect). A kill that dropped nothing but supplies still takes
	 * its kill count, but isn't listed.
	 */
	void onBossLoot(Boss boss, Collection<ItemStack> items, Collection<ItemStack> perfectBonus, int tick, Instant time)
	{
		int count = boss == killCountBoss ? killCount : -1;
		killCountBoss = null;
		killCount = -1;

		Map<Integer, Integer> merged = merge(items);
		if (pendingPetItemId > 0)
		{
			merged.merge(pendingPetItemId, 1, Integer::sum);
			pendingPetItemId = -1;
		}
		if (!merged.isEmpty())
		{
			kills.add(new KillLoot(count, time, tick, merged, merge(perfectBonus)));
		}
	}

	private static Map<Integer, Integer> merge(Collection<ItemStack> stacks)
	{
		Map<Integer, Integer> merged = new LinkedHashMap<>();
		for (ItemStack stack : stacks)
		{
			if (stack.getQuantity() > 0)
			{
				merged.merge(stack.getId(), stack.getQuantity(), Integer::sum);
			}
		}
		return merged;
	}

	/** Called on the client thread when the tracked boss's pet drops. */
	void onPet(int petItemId, int tick)
	{
		int last = kills.size() - 1;
		if (last >= 0 && tick - kills.get(last).getTick() <= PET_AFTER_LOOT_TICKS)
		{
			kills.set(last, kills.get(last).withItem(petItemId, 1));
		}
		else
		{
			pendingPetItemId = petItemId;
		}
	}

	/**
	 * For a new session. The kill count is kept: the message that starts a session arrives
	 * before the session does, and its loot comes after.
	 */
	void clear()
	{
		kills.clear();
		pendingPetItemId = -1;
	}

	/** Oldest first. */
	List<KillLoot> list()
	{
		return Collections.unmodifiableList(kills);
	}
}
