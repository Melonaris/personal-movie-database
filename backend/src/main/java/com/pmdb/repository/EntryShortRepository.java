package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.entryVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryShort;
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
 * The shorts of entries (step 30, plan.md → Feature 22). Read and deleted only through the methods that take a
 * {@link SessionContext}; they add {@code VisibilitySpecs.entryVisibleTo(ctx)} like the watch data. Whether the entry
 * is live (not in the trash) is the service's check: it loads the entry first.
 */
public interface EntryShortRepository extends JpaRepository<EntryShort, UUID>, JpaSpecificationExecutor<EntryShort> {

	/** The order of an entry's shorts: position, then id. */
	Sort ORDER = Sort.by(Sort.Order.asc("position"), Sort.Order.asc("id"));

	/** The shorts of one entry the session may see, in order (none if it can't see the entry). */
	default List<EntryShort> findForEntry(SessionContext ctx, UUID entryId) {
		return findAll(Specification.<EntryShort>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntry(entryId)), ORDER);
	}

	/** Every short of an entry the session may see, in order per entry (the export groups them by entry). */
	default List<EntryShort> findAllVisible(SessionContext ctx) {
		return findAll(Specification.<EntryShort>where(entryVisibleTo(ctx)), ORDER);
	}

	/** One short of the given entry, if the session may see the entry. */
	default Optional<EntryShort> findOwned(SessionContext ctx, UUID entryId, UUID shortId) {
		return findOne(Specification.<EntryShort>where(entryVisibleTo(ctx))
			.and(WatchSpecs.ofEntry(entryId))
			.and(WatchSpecs.hasId(shortId)));
	}

	/** Deletes a short the caller got from {@link #findOwned} (so the session may see it). */
	default void remove(SessionContext ctx, EntryShort entryShort) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(entryShort);
	}

}
