package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.entryVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.repository.spec.WatchSpecs;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Watchthroughs of series. Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.entryVisibleTo(ctx)} (or {@code ownerVisibleTo} on the fetched entry).
 */
public interface WatchthroughRepository
		extends JpaRepository<Watchthrough, UUID>, JpaSpecificationExecutor<Watchthrough> {

	/** Newest first: within one series, creation order is the history. */
	Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));

	/**
	 * Most recently started first ("Continue watching"): by {@code startedOn}, which the user can set to an earlier day
	 * and an import takes from the file, then newest first (review R41).
	 */
	Sort RECENTLY_STARTED = Sort.by(Sort.Order.desc("startedOn").nullsLast(), Sort.Order.desc("createdAt"),
			Sort.Order.asc("id"));

	/** The status of one watchthrough. */
	record StatusRow(UUID entryId, WatchthroughStatus status, Instant createdAt) {
	}

	/** Every watchthrough status of the given entries the session may see. */
	default List<StatusRow> statuses(SessionContext ctx, Collection<UUID> entryIds) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		if (entryIds.isEmpty()) {
			return List.of();
		}
		// the entry is not loaded: the id of a lazy association comes from the foreign key
		return findAll(Specification.<Watchthrough>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntries(entryIds)))
			.stream()
			.map(w -> new StatusRow(w.getEntry().getId(), w.getStatus(), w.getCreatedAt()))
			.toList();
	}

	/** The watchthroughs of one entry the session may see, newest first (none if it can't see the entry). */
	default List<Watchthrough> findForEntry(SessionContext ctx, UUID entryId) {
		return findAll(Specification.<Watchthrough>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntry(entryId)),
				NEWEST_FIRST);
	}

	/** Every watchthrough of an entry the session may see, oldest first (the export). */
	default List<Watchthrough> findAllVisible(SessionContext ctx) {
		return findAll(Specification.<Watchthrough>where(entryVisibleTo(ctx)),
				Sort.by(Sort.Order.asc("startedOn"), Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
	}

	/** One watchthrough of the given entry, if the session may see the entry. */
	default Optional<Watchthrough> findOwned(SessionContext ctx, UUID entryId, UUID id) {
		return findOne(Specification.<Watchthrough>where(entryVisibleTo(ctx))
			.and(WatchSpecs.ofEntry(entryId))
			.and(WatchSpecs.hasId(id)));
	}

	/** The IN_PROGRESS watchthrough of one entry the session may see. */
	default Optional<Watchthrough> findRunning(SessionContext ctx, UUID entryId) {
		return findOne(Specification.<Watchthrough>where(entryVisibleTo(ctx))
			.and(WatchSpecs.ofEntry(entryId))
			.and(WatchSpecs.running()));
	}

	/**
	 * Every IN_PROGRESS watchthrough of a live entry the session may see ("Continue watching"), most recently started
	 * first. The entry is fetched with it.
	 */
	default List<Watchthrough> findAllRunning(SessionContext ctx) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return findAll(Specification.where(WatchSpecs.running()).and(WatchSpecs.ofLiveEntryVisibleTo(ctx)),
				RECENTLY_STARTED);
	}

	/** Deletes a watchthrough the caller got from {@link #findOwned} (so the session may see it). */
	default void remove(SessionContext ctx, Watchthrough watchthrough) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(watchthrough);
	}

}
