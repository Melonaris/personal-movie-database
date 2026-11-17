package com.pmdb.repository;

import com.pmdb.model.entity.Watchthrough;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.security.SessionContext;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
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

}
