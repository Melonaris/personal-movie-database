package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.entryVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.WatchEvent;
import com.pmdb.repository.spec.WatchSpecs;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Watch events of movies. Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.entryVisibleTo(ctx)} (the aggregate {@code lastWatched} comes from
 * {@link WatchEventAggregates}, filtered the same way).
 */
public interface WatchEventRepository
		extends JpaRepository<WatchEvent, UUID>, JpaSpecificationExecutor<WatchEvent>, WatchEventAggregates {

	/** The viewings of one entry the session may see, newest first (none if it can't see the entry). */
	default List<WatchEvent> findForEntry(SessionContext ctx, UUID entryId) {
		return findAll(Specification.<WatchEvent>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntry(entryId)),
				Sort.by(Sort.Order.desc("watchedOn"), Sort.Order.desc("createdAt"), Sort.Order.asc("id")));
	}

	/** Every viewing of an entry the session may see, oldest first (the export). */
	default List<WatchEvent> findAllVisible(SessionContext ctx) {
		return findAll(Specification.<WatchEvent>where(entryVisibleTo(ctx)),
				Sort.by(Sort.Order.asc("watchedOn"), Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
	}

	/** One viewing of the given entry, if the session may see the entry. */
	default Optional<WatchEvent> findOwned(SessionContext ctx, UUID entryId, UUID eventId) {
		return findOne(Specification.<WatchEvent>where(entryVisibleTo(ctx))
			.and(WatchSpecs.ofEntry(entryId))
			.and(WatchSpecs.hasId(eventId)));
	}

	/** Deletes a viewing the caller got from {@link #findOwned} (so the session may see it). */
	default void remove(SessionContext ctx, WatchEvent event) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(event);
	}

}
