package com.camjewell.bosstracker.boss;

import com.camjewell.bosstracker.BossTrackerConfig;
import com.camjewell.bosstracker.chat.ChatKillParser;
import com.camjewell.bosstracker.loot.NotableDrops;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class ZalcanoTest
{
	@Test
	public void killCountMessageIsZalcano()
	{
		String message = "Your Zalcano kill count is: <col=ff0000>12</col>.";
		assertEquals(Boss.ZALCANO, ChatKillParser.findKcBoss(message, BossTrackerConfig.DksSelector.KINGS));
		assertEquals(12, ChatKillParser.parseKillCount(message));
	}

	/** RuneLite's loot tracker names Zalcano's drops after the NPC. */
	@Test
	public void lootIsMatchedByTheNpcName()
	{
		assertEquals(Boss.ZALCANO, Boss.byNpcName("Zalcano"));
	}

	@Test
	public void petIsSmolcano()
	{
		assertEquals(ItemID.ZALCANOPET, Boss.ZALCANO.getPetItemId());
	}

	@Test
	public void toolSeedAndShardAreUniques()
	{
		assertTrue(NotableDrops.isNotable(Boss.ZALCANO, ItemID.PRIF_TOOL_SEED, 0));
		assertTrue(NotableDrops.isNotable(Boss.ZALCANO, ItemID.ZALCANO_PICKAXE_KIT, 0));
		assertFalse(NotableDrops.isNotable(Boss.ZALCANO, ItemID.RUNITE_ORE, 12_000));
	}
}
