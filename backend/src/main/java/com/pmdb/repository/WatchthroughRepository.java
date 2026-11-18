package com.pmdb.repository;

import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.security.SessionContext;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Watchthroughs of series. Queries join to the entry and filter on {@code hidden} from the {@link SessionContext}. */
public interface WatchthroughRepository extends JpaRepository<Watchthrough, UUID> {

	/** The status of one watchthrough. */
	interface StatusRow {

		UUID getEntryId();

		WatchthroughStatus getStatus();

		Instant getCreatedAt();

	}

	/** Every watchthrough status of the given entries the session may see. */
	default List<StatusRow> statuses(SessionContext ctx, Collection<UUID> entryIds) {
		return findStatuses(entryIds, ctx.fullAccess());
	}

	/** Use {@link #statuses(SessionContext, Collection)}. */
	@Query("select w.entry.id as entryId, w.status as status, w.createdAt as createdAt from Watchthrough w"
			+ " where w.entry.id in :entryIds and (:fullAccess = true or w.entry.hidden = false)")
	List<StatusRow> findStatuses(Collection<UUID> entryIds, boolean fullAccess);

	/** The watchthroughs of one entry the session may see, newest first (none if it can't see the entry). */
	default List<Watchthrough> findForEntry(SessionContext ctx, UUID entryId) {
		return findByEntry(entryId, ctx.fullAccess());
	}

	/** Use {@link #findForEntry}. */
	@Query("select w from Watchthrough w where w.entry.id = :entryId and (:fullAccess = true or w.entry.hidden = false)"
			+ " order by w.createdAt desc, w.id")
	List<Watchthrough> findByEntry(UUID entryId, boolean fullAccess);

	/** One watchthrough of the given entry, if the session may see the entry. */
	default Optional<Watchthrough> findOwned(SessionContext ctx, UUID entryId, UUID id) {
		return findOneOwned(entryId, id, ctx.fullAccess());
	}

	/** Use {@link #findOwned}. */
	@Query("select w from Watchthrough w where w.id = :id and w.entry.id = :entryId"
			+ " and (:fullAccess = true or w.entry.hidden = false)")
	Optional<Watchthrough> findOneOwned(UUID entryId, UUID id, boolean fullAccess);

	/** The IN_PROGRESS watchthrough of one entry the session may see. */
	default Optional<Watchthrough> findRunning(SessionContext ctx, UUID entryId) {
		return findRunningOf(entryId, ctx.fullAccess());
	}

	/** Use {@link #findRunning}. */
	@Query("select w from Watchthrough w where w.entry.id = :entryId and w.status = com.pmdb.model.enums.WatchthroughStatus.IN_PROGRESS"
			+ " and (:fullAccess = true or w.entry.hidden = false)")
	Optional<Watchthrough> findRunningOf(UUID entryId, boolean fullAccess);

	/**
	 * Every IN_PROGRESS watchthrough of a live entry the session may see ("Continue watching"), most recently started
	 * first. The entry is fetched with it.
	 */
	default List<Watchthrough> findAllRunning(SessionContext ctx) {
		return queryAllRunning(ctx.fullAccess());
	}

	/** Use {@link #findAllRunning}. */
	@Query("select w from Watchthrough w join fetch w.entry e where w.status = com.pmdb.model.enums.WatchthroughStatus.IN_PROGRESS and e.deletedAt is null"
			+ " and (:fullAccess = true or e.hidden = false) order by w.createdAt desc, w.id")
	List<Watchthrough> queryAllRunning(boolean fullAccess);

	/** Deletes a watchthrough the caller got from {@link #findOwned} (so the session may see it). */
	default void remove(SessionContext ctx, Watchthrough watchthrough) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(watchthrough);
	}

}
