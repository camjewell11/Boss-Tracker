package com.camjewell.bosstracker.persistence;

import com.google.gson.Gson;
import java.io.File;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LiveSessionStoreTest
{
	private static final long ACCOUNT = 42L;

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private LiveSessionStore store;

	@Before
	public void setUp()
	{
		store = new LiveSessionStore(new Gson(), folder.getRoot());
	}

	private static SessionHistoryEntry session(int kills)
	{
		SessionHistoryEntry entry = new SessionHistoryEntry();
		entry.setBossName("Maggot King");
		entry.setKillsThisSession(kills);
		entry.setEndedAtEpochMilli(1_000_000L);
		return entry;
	}

	private void save(SessionHistoryEntry entry)
	{
		store.save(ACCOUNT, store.toJson(entry), store.generation());
	}

	@Test
	public void aCutOffSessionIsTakenOnce()
	{
		save(session(3));
		save(session(4));

		assertEquals(4, store.take(ACCOUNT).getKillsThisSession());
		assertNull(store.take(ACCOUNT));
		assertFalse(new File(folder.getRoot(), ACCOUNT + "/live-session.json").exists());
	}

	@Test
	public void aSessionThatEndedLeavesNothing()
	{
		save(session(3));
		store.invalidate();
		store.delete(ACCOUNT);

		assertNull(store.take(ACCOUNT));
	}

	/** A save queued before the session ended mustn't bring its copy back. */
	@Test
	public void aSaveQueuedBeforeTheEndIsDropped()
	{
		long beforeEnd = store.generation();
		String json = store.toJson(session(3));
		store.invalidate();
		store.delete(ACCOUNT);
		store.save(ACCOUNT, json, beforeEnd);

		assertNull(store.take(ACCOUNT));
	}

	@Test
	public void theOpenTripEndsWithTheSession()
	{
		SessionHistoryEntry entry = session(2);
		Trip banked = new Trip(500_000L);
		banked.setEndedAtEpochMilli(600_000L);
		banked.setEndReason(TripEndReason.BANKED);
		entry.getTrips().add(banked);
		entry.getTrips().add(new Trip(700_000L));
		save(entry);

		SessionHistoryEntry taken = store.take(ACCOUNT);

		assertEquals(TripEndReason.BANKED, taken.getTrips().get(0).getEndReason());
		assertEquals(600_000L, taken.getTrips().get(0).getEndedAtEpochMilli());
		assertEquals(TripEndReason.SESSION_ENDED, taken.getTrips().get(1).getEndReason());
		assertEquals(1_000_000L, taken.getTrips().get(1).getEndedAtEpochMilli());
	}
}
