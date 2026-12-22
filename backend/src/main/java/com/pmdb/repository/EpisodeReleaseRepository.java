package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.entryVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EpisodeRelease;
import com.pmdb.repository.spec.WatchSpecs;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Released episodes and whether their message was sent (step 35). Read only through the method that takes a
 * {@link SessionContext}; only the daily check uses it, nothing of it reaches a session.
 */
public interface EpisodeReleaseRepository
		extends JpaRepository<EpisodeRelease, UUID>, JpaSpecificationExecutor<EpisodeRelease> {

	/** The unsent releases of live entries the caller may see, oldest first (a trashed entry's stay unsent). */
	default List<EpisodeRelease> findUnsent(SessionContext ctx) {
		return findAll(Specification.<EpisodeRelease>where(entryVisibleTo(ctx))
			.and(WatchSpecs.ofLiveEntry())
			.and((root, query, cb) -> cb.isNull(root.get("sentAt"))), Sort.by("createdAt", "id"));
	}

	/** Marks releases the caller got from {@link #findUnsent} as sent, all or none. */
	default void markSent(SessionContext ctx, List<EpisodeRelease> releases, Instant at) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		releases.forEach(r -> r.setSentAt(at));
		saveAll(releases);
	}

}
