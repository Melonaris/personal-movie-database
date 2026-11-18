package com.pmdb.repository;

import com.pmdb.model.entity.WatchEvent;
import com.pmdb.security.SessionContext;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Watch events of movies. Queries join to the entry and filter on {@code hidden} from the {@link SessionContext}. */
public interface WatchEventRepository extends JpaRepository<WatchEvent, UUID> {

	/** The latest viewing of one entry. */
	interface LastWatched {

		UUID getEntryId();

		LocalDate getLastWatched();

	}

	/** The latest {@code watched_on} of each given entry the session may see; entries without one are left out. */
	default List<LastWatched> lastWatched(SessionContext ctx, Collection<UUID> entryIds) {
		return findLastWatched(entryIds, ctx.fullAccess());
	}

	/** Use {@link #lastWatched(SessionContext, Collection)}. */
	@Query("select w.entry.id as entryId, max(w.watchedOn) as lastWatched from WatchEvent w"
			+ " where w.entry.id in :entryIds and (:fullAccess = true or w.entry.hidden = false) group by w.entry.id")
	List<LastWatched> findLastWatched(Collection<UUID> entryIds, boolean fullAccess);

	/** The viewings of one entry the session may see, newest first (none if it can't see the entry). */
	default List<WatchEvent> findForEntry(SessionContext ctx, UUID entryId) {
		return findEvents(entryId, ctx.fullAccess());
	}

	/** Use {@link #findForEntry}. */
	@Query("select w from WatchEvent w where w.entry.id = :entryId and (:fullAccess = true or w.entry.hidden = false)"
			+ " order by w.watchedOn desc, w.createdAt desc, w.id")
	List<WatchEvent> findEvents(UUID entryId, boolean fullAccess);

	/** One viewing of the given entry, if the session may see the entry. */
	default Optional<WatchEvent> findOwned(SessionContext ctx, UUID entryId, UUID eventId) {
		return findOneOwned(entryId, eventId, ctx.fullAccess());
	}

	/** Use {@link #findOwned}. */
	@Query("select w from WatchEvent w where w.id = :eventId and w.entry.id = :entryId"
			+ " and (:fullAccess = true or w.entry.hidden = false)")
	Optional<WatchEvent> findOneOwned(UUID entryId, UUID eventId, boolean fullAccess);

	/** Deletes a viewing the caller got from {@link #findOwned} (so the session may see it). */
	default void remove(SessionContext ctx, WatchEvent event) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(event);
	}

}
