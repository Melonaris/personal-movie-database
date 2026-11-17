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
