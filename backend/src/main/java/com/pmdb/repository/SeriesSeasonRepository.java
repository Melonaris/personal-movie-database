package com.pmdb.repository;

import com.pmdb.model.entity.SeriesSeason;
import com.pmdb.security.SessionContext;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Seasons of series. Queries join to the entry and filter on {@code hidden} from the {@link SessionContext}. */
public interface SeriesSeasonRepository extends JpaRepository<SeriesSeason, SeriesSeason.Key> {

	/** Number of seasons and episodes of one series. */
	interface SeasonTotals {

		UUID getEntryId();

		long getSeasonCount();

		long getTotalEpisodes();

	}

	/** The seasons of one series the session may see, by season number (none if it can't see the series). */
	default List<SeriesSeason> findForEntry(SessionContext ctx, UUID entryId) {
		return findSeasons(entryId, ctx.fullAccess());
	}

	/** Use {@link #findForEntry}. */
	@Query("select s from SeriesSeason s where s.entryId = :entryId and (:fullAccess = true or s.entry.hidden = false)"
			+ " order by s.seasonNumber")
	List<SeriesSeason> findSeasons(UUID entryId, boolean fullAccess);

	/**
	 * The seasons of each given series the session may see, by entry id and season number, in one query (none for a
	 * series it can't see).
	 */
	default List<SeriesSeason> findForEntries(SessionContext ctx, Collection<UUID> entryIds) {
		return entryIds.isEmpty() ? List.of() : findSeasonsOf(entryIds, ctx.fullAccess());
	}

	/** Use {@link #findForEntries}. */
	@Query("select s from SeriesSeason s where s.entryId in :entryIds and (:fullAccess = true or s.entry.hidden = false)"
			+ " order by s.entryId, s.seasonNumber")
	List<SeriesSeason> findSeasonsOf(Collection<UUID> entryIds, boolean fullAccess);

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
		deleteAll(findSeasons(entryId, ctx.fullAccess()));
		flush();
		saveAll(seasons);
	}

	/** Season and episode totals of each given entry the session may see; entries without seasons are left out. */
	default List<SeasonTotals> totals(SessionContext ctx, Collection<UUID> entryIds) {
		return findTotals(entryIds, ctx.fullAccess());
	}

	/** Use {@link #totals(SessionContext, Collection)}. */
	@Query("select s.entryId as entryId, count(s) as seasonCount, sum(s.episodeCount) as totalEpisodes"
			+ " from SeriesSeason s where s.entryId in :entryIds and (:fullAccess = true or s.entry.hidden = false)"
			+ " group by s.entryId")
	List<SeasonTotals> findTotals(Collection<UUID> entryIds, boolean fullAccess);

}
