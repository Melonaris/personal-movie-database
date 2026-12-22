package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.entryVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.SeriesCheck;
import com.pmdb.repository.spec.WatchSpecs;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The state of the daily episode check (step 35). Read only through the method that takes a {@link SessionContext}; only
 * the check itself uses it, nothing of it reaches a session.
 */
public interface SeriesCheckRepository
		extends JpaRepository<SeriesCheck, UUID>, JpaSpecificationExecutor<SeriesCheck> {

	/** The check state of one series the caller may see; empty = never checked. */
	default Optional<SeriesCheck> findForEntry(SessionContext ctx, UUID entryId) {
		return findOne(Specification.<SeriesCheck>where(entryVisibleTo(ctx)).and(WatchSpecs.ofEntry(entryId)));
	}

}
