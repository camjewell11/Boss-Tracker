package com.camjewell.bosstracker.loot;

import com.camjewell.bosstracker.boss.Boss;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemStack;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class SessionKillsTest
{
	private static final Instant NOW = Instant.parse("2026-12-03T18:00:00Z");
	private static final List<ItemStack> HIDES = Collections.singletonList(new ItemStack(ItemID.DRAGONHIDE_BLUE, 2));
	private static final List<ItemStack> NO_BONUS = Collections.emptyList();

	private final SessionKills kills = new SessionKills();

	@Test
	public void eachLootEventIsOneKillWithItsKillCount()
	{
		kills.onKillCount(Boss.VORKATH, 100);
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 10, NOW);
		kills.onKillCount(Boss.VORKATH, 101);
		kills.onBossLoot(Boss.VORKATH, Arrays.asList(new ItemStack(ItemID.DRAGON_BONES_SUPERIOR, 1),
			new ItemStack(ItemID.DRAGON_BONES_SUPERIOR, 1)), NO_BONUS, 30, NOW);

		assertEquals(2, kills.list().size());
		assertEquals(100, kills.list().get(0).getKillCount());
		assertEquals(Integer.valueOf(2), kills.list().get(0).getItems().get(ItemID.DRAGONHIDE_BLUE));
		assertEquals(101, kills.list().get(1).getKillCount());
		assertEquals(Integer.valueOf(2), kills.list().get(1).getItems().get(ItemID.DRAGON_BONES_SUPERIOR));
	}

	/** Another boss's kill count, or one already taken, isn't given to this kill. */
	@Test
	public void killCountIsUsedOnceAndOnlyForItsBoss()
	{
		kills.onKillCount(Boss.ZULRAH, 50);
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 10, NOW);
		kills.onKillCount(Boss.VORKATH, 100);
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 20, NOW);
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 30, NOW);

		assertEquals(-1, kills.list().get(0).getKillCount());
		assertEquals(100, kills.list().get(1).getKillCount());
		assertEquals(-1, kills.list().get(2).getKillCount());
	}

	/** The kill count that starts a session comes before the session, and survives its clear. */
	@Test
	public void clearKeepsAWaitingKillCount()
	{
		kills.onKillCount(Boss.VORKATH, 100);
		kills.clear();
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 10, NOW);

		assertEquals(100, kills.list().get(0).getKillCount());
	}

	@Test
	public void petMessageBeforeTheLootJoinsThatKill()
	{
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 10, NOW);
		kills.onPet(ItemID.VORKATHPET, 40);
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 42, NOW);

		assertTrue(!kills.list().get(0).getItems().containsKey(ItemID.VORKATHPET));
		assertEquals(Integer.valueOf(1), kills.list().get(1).getItems().get(ItemID.VORKATHPET));
	}

	@Test
	public void petMessageJustAfterTheLootJoinsThatKill()
	{
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 10, NOW);
		kills.onPet(ItemID.VORKATHPET, 11);

		assertEquals(1, kills.list().size());
		assertEquals(Integer.valueOf(1), kills.list().get(0).getItems().get(ItemID.VORKATHPET));
	}

	/** A kill of only supplies has nothing to list, but still uses up its kill count. */
	@Test
	public void emptyKillIsNotListed()
	{
		kills.onKillCount(Boss.VORKATH, 100);
		kills.onBossLoot(Boss.VORKATH, Collections.emptyList(), NO_BONUS, 10, NOW);
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 20, NOW);

		assertEquals(1, kills.list().size());
		assertEquals(-1, kills.list().get(0).getKillCount());
	}

	@Test
	public void clearDropsKillsAndAWaitingPet()
	{
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 10, NOW);
		kills.onPet(ItemID.VORKATHPET, 40);
		kills.clear();
		kills.onBossLoot(Boss.VORKATH, HIDES, NO_BONUS, 50, NOW);

		assertEquals(1, kills.list().size());
		assertTrue(!kills.list().get(0).getItems().containsKey(ItemID.VORKATHPET));
	}

	@Test
	public void perfectBonusIsKeptApartOnItsKill()
	{
		kills.onBossLoot(Boss.VARDORVIS, Collections.singletonList(new ItemStack(ItemID.RUNITE_ORE, 18)),
			Collections.singletonList(new ItemStack(ItemID.RUNITE_ORE, 9)), 10, NOW);
		kills.onBossLoot(Boss.VARDORVIS, HIDES, NO_BONUS, 20, NOW);

		assertEquals(Integer.valueOf(18), kills.list().get(0).getItems().get(ItemID.RUNITE_ORE));
		assertEquals(Integer.valueOf(9), kills.list().get(0).getPerfectBonus().get(ItemID.RUNITE_ORE));
		assertTrue(kills.list().get(1).getPerfectBonus().isEmpty());
	}

	/** A pet joining a perfect kill keeps the kill's bonus. */
	@Test
	public void petKeepsThePerfectBonus()
	{
		kills.onBossLoot(Boss.VARDORVIS, Collections.singletonList(new ItemStack(ItemID.RUNITE_ORE, 18)),
			Collections.singletonList(new ItemStack(ItemID.RUNITE_ORE, 9)), 10, NOW);
		kills.onPet(ItemID.VARDORVISPET, 11);

		assertEquals(Integer.valueOf(1), kills.list().get(0).getItems().get(ItemID.VARDORVISPET));
		assertEquals(Integer.valueOf(9), kills.list().get(0).getPerfectBonus().get(ItemID.RUNITE_ORE));
	}
}
