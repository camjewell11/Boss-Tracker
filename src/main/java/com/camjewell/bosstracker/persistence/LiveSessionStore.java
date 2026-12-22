package com.camjewell.bosstracker.persistence;

import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLite;

/**
 * Keeps a copy of the running session on disk, at {@code boss-tracker/<accountHash>/live-session.json},
 * so it survives the client being killed (a crash, or the machine restarting) before it could end
 * the session. A session that ends normally deletes its copy, so one still here at the next login
 * was cut off, and goes into History from where Resume Session picks it back up.
 * <p>
 * {@link #save}, {@link #delete} and {@link #take} do blocking file IO and must not run on the
 * client thread; {@link #generation} and {@link #invalidate} do none.
 */
@Slf4j
@Singleton
public class LiveSessionStore
{
	private static final String FILE_NAME = "live-session.json";

	private final Gson gson;
	private final File baseDir;
	/** Held while touching the file, so a delete can't land in the middle of a save. */
	private final Object fileLock = new Object();
	/** Bumped when the session ends, so a save queued before then doesn't bring its copy back. */
	private final AtomicLong generation = new AtomicLong();

	@Inject
	public LiveSessionStore(Gson gson)
	{
		this(gson, new File(RuneLite.RUNELITE_DIR, "boss-tracker"));
	}

	LiveSessionStore(Gson gson, File baseDir)
	{
		this.gson = gson;
		this.baseDir = baseDir;
	}

	/** Read before queueing a {@link #save}, which then only writes if the session hasn't ended since. */
	public long generation()
	{
		return generation.get();
	}

	/**
	 * Turns the session into the JSON {@link #save} writes. Call it on the thread that changes the
	 * session, as the open trip's loot is still being added to.
	 */
	public String toJson(SessionHistoryEntry entry)
	{
		return gson.toJson(entry);
	}

	public void save(long accountHash, String json, long expectedGeneration)
	{
		synchronized (fileLock)
		{
			if (generation.get() != expectedGeneration)
			{
				return;
			}
			try
			{
				JsonFiles.write(file(accountHash), json);
			}
			catch (IOException e)
			{
				log.warn("Failed to save the running session", e);
			}
		}
	}

	/** Stops saves queued before now from writing. No IO, so safe on the client thread. */
	public void invalidate()
	{
		generation.incrementAndGet();
	}

	/**
	 * For a session that ended normally: its copy is no longer needed. Call {@link #invalidate}
	 * first, when the session ends, so no save still queued for it writes the copy back.
	 */
	public void delete(long accountHash)
	{
		synchronized (fileLock)
		{
			File file = file(accountHash);
			if (file.exists() && !file.delete())
			{
				log.warn("Failed to delete {}", file);
			}
		}
	}

	/**
	 * Removes and returns a session that was still running when the client was killed, ended as of
	 * its last save: a trip that was still open ends then too. Null if there isn't one.
	 */
	public SessionHistoryEntry take(long accountHash)
	{
		synchronized (fileLock)
		{
			File file = file(accountHash);
			// An unreadable copy is moved aside rather than lost.
			SessionHistoryEntry entry = JsonFiles.read(gson, file, SessionHistoryEntry.class);
			if (file.exists() && !file.delete())
			{
				log.warn("Failed to delete {}", file);
			}
			if (entry == null)
			{
				return null;
			}
			for (Trip trip : entry.getTrips())
			{
				if (trip.isOpen())
				{
					trip.setEndedAtEpochMilli(entry.getEndedAtEpochMilli());
					trip.setEndReason(TripEndReason.SESSION_ENDED);
				}
			}
			return entry;
		}
	}

	private File file(long accountHash)
	{
		return new File(new File(baseDir, String.valueOf(accountHash)), FILE_NAME);
	}
}
