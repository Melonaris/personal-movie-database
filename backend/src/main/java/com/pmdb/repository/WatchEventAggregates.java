package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The aggregate over watch events (a Spring Data fragment of {@link WatchEventRepository}, implemented with the
 * Criteria API in {@link WatchEventAggregatesImpl}): Specifications can't group. Filtered with
 * {@code VisibilitySpecs.ownerVisibleTo} like every other watch-data query (review R24).
 */
public interface WatchEventAggregates {

	/** The latest viewing of one entry. */
	record LastWatched(UUID entryId, LocalDate lastWatched) {
	}

	/** The latest {@code watched_on} of each given entry the session may see; entries without one are left out. */
	List<LastWatched> lastWatched(SessionContext ctx, Collection<UUID> entryIds);

}
