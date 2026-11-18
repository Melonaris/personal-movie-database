package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The aggregates over seasons (a Spring Data fragment of {@link SeriesSeasonRepository}, implemented with the Criteria
 * API in {@link SeriesSeasonAggregatesImpl}): Specifications can't group. Filtered with
 * {@code VisibilitySpecs.ownerVisibleTo} like every other season query (review R24).
 */
public interface SeriesSeasonAggregates {

	/** Number of seasons and episodes of one series. */
	record SeasonTotals(UUID entryId, long seasonCount, long totalEpisodes) {
	}

	/** Season and episode totals of each given entry the session may see; entries without seasons are left out. */
	List<SeasonTotals> totals(SessionContext ctx, Collection<UUID> entryIds);

}
