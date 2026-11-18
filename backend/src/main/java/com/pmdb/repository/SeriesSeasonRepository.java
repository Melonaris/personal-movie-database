package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.entryVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.repository.spec.WatchSpecs;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Seasons of series. Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.entryVisibleTo(ctx)} (the aggregate {@code totals} comes from {@link SeriesSeasonAggregates},
 * filtered the same way).
 */
public interface SeriesSeasonRepository extends JpaRepository<SeriesSeason, SeriesSeason.Key>,
		JpaSpecificationExecutor<SeriesSeason>, SeriesSeasonAggregates {

	/** The seasons of one series the session may see, by season number (none if it can't see the series). */
	default List<SeriesSeason> findForEntry(SessionContext ctx, UUID entryId) {
		return findAll(Specification.<SeriesSeason>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntry(entryId)),
				Sort.by("seasonNumber"));
	}

	/** Every season of a series the session may see, by entry id and season number (the export). */
	default List<SeriesSeason> findAllVisible(SessionContext ctx) {
		return findAll(Specification.<SeriesSeason>where(entryVisibleTo(ctx)), Sort.by("entryId", "seasonNumber"));
	}

	/**
	 * The seasons of each given series the session may see, by entry id and season number, in one query (none for a
	 * series it can't see).
	 */
	default List<SeriesSeason> findForEntries(SessionContext ctx, Collection<UUID> entryIds) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return entryIds.isEmpty() ? List.of()
				: findAll(Specification.<SeriesSeason>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntries(entryIds)),
						Sort.by("entryId", "seasonNumber"));
	}

	/**
	 * Replaces all seasons of one series the session may see. The caller has loaded the entry through
	 * {@code EntryRepository.findLive(ctx, ...)} (or just created it), so it is the session's.
	 * <p>
	 * The old seasons are removed through their entity instances and flushed, so instances loaded earlier in the same
	 * transaction leave the persistence context, and the new ones are persisted ({@code SeriesSeason} is
	 * {@code Persistable}). A bulk delete would leave them managed, and saving a season with the same number would then
	 * update a deleted row (review R13).
	 */
	default void replace(SessionContext ctx, UUID entryId, List<SeriesSeason> seasons) {
		deleteAll(findForEntry(ctx, entryId));
		flush();
		saveAll(seasons);
	}

}
