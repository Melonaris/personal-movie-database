package com.pmdb.service;

import com.pmdb.model.DemoSeed;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.AuthSession;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.AuthSessionRepository;
import com.pmdb.repository.DemoResetRepository;
import com.pmdb.repository.EntryRepository;
import com.pmdb.repository.spec.EntrySorts;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The demo helpers behind {@code /api/demo/**} and the startup seed (demo build only; docs/architecture.md → "Demo
 * build"). None of them returns data, so a normal session learns nothing from them. The seed and the reset always run
 * as a full session (the seed has hidden rows), whoever asked.
 */
@Service
public class DemoService {

	private final AuthSessionRepository sessions;

	private final Clock clock;

	private final DemoResetRepository library;

	private final ImportService importer;

	private final TrashService trash;

	private final EntryRepository entries;

	public DemoService(AuthSessionRepository sessions, Clock clock, DemoResetRepository library,
			ImportService importer, TrashService trash, EntryRepository entries) {
		this.sessions = sessions;
		this.clock = clock;
		this.library = library;
		this.importer = importer;
		this.trash = trash;
		this.entries = entries;
	}

	/**
	 * Ends the session of {@code token} as if its 8 hours had run out: its expiry becomes now, so the next request with
	 * it is the expired session's bare 401 (the row stays until the cleanup job removes it). No-op without a session.
	 */
	@Transactional
	public void expire(String token) {
		if (token == null || token.isBlank()) {
			return;
		}
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		sessions.findById(SessionTokens.hash(token))
			.ifPresent(s -> sessions.save(new AuthSession(s.getTokenHash(), s.isFullAccess(), s.getCreatedAt(), now)));
	}

	/**
	 * Seeds the test data, but only into an empty database (no entry, live or trashed): a demo that already has data,
	 * the user's own changes included, is never touched. Returns whether it seeded.
	 */
	@Transactional
	public boolean seedIfEmpty(DemoSeed seed) {
		if (library.hasEntries()) {
			return false;
		}
		seed(seed);
		return true;
	}

	/** Wipes the library tables and seeds again, in one transaction (sessions, field definitions and the schema stay). */
	@Transactional
	public void reset(DemoSeed seed) {
		library.wipeLibrary();
		seed(seed);
	}

	/** The seed file imported through the normal import as a full session, then its trash positions deleted normally. */
	private void seed(DemoSeed seed) {
		SessionContext ctx = SessionContext.FULL;
		importer.importFile(ctx, seed.file(), Set.of());
		// the import gives entries without a creation time increasing ones, so oldest first is the file's order
		List<Entry> imported = entries.findAllLive(ctx, Specification.unrestricted(), EntrySorts.OLDEST_FIRST);
		if (imported.size() != seed.file().entries().size()) {
			throw new IllegalStateException("The demo seed imported " + imported.size() + " entries, the file has "
					+ seed.file().entries().size());
		}
		for (int position : seed.trashPositions()) {
			if (position < 0 || position >= imported.size()) {
				throw new IllegalStateException(
						"The demo seed's trash list names position " + position + ", which is no entry of the seed");
			}
			trash.moveToTrash(ctx, imported.get(position).getId());
		}
	}

}
