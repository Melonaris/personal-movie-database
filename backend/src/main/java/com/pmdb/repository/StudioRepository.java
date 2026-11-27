package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.studioHiddenFrom;
import static com.pmdb.repository.spec.VisibilitySpecs.studioVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Studio;
import com.pmdb.repository.spec.LabelSpecs;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Studios (step 21, plan.md → Feature 12: TMDB's production companies), handled exactly like {@link GenreRepository}. Read only through the methods that take a
 * {@link SessionContext}; they add {@code VisibilitySpecs.studioVisibleTo(ctx)}.
 */
public interface StudioRepository extends JpaRepository<Studio, UUID>, JpaSpecificationExecutor<Studio>,
		StudioAggregates {

	/** Studios whose name contains {@code q} (case-insensitive), sorted by name, at most {@code limit}. */
	default List<Studio> search(SessionContext ctx, String q, int limit) {
		return findBy(Specification.where(studioVisibleTo(ctx)).and(LabelSpecs.nameContains(q)),
				query -> query.sortBy(LabelSpecs.BY_NAME).limit(Math.clamp(limit, 1, 500)).all());
	}

	/** A studio the session may see. */
	default Optional<Studio> find(SessionContext ctx, UUID id) {
		return findOne(Specification.where(studioVisibleTo(ctx)).and(LabelSpecs.hasId(id)));
	}

	/**
	 * A studio with this name ignoring case and this hidden flag (TMDB ones first, then the lowest id), for linking it to
	 * an entry. Hidden ones are only ever found for a full session.
	 */
	default Optional<Studio> findNamed(SessionContext ctx, String name, boolean hidden) {
		if (hidden && !ctx.fullAccess()) {
			return Optional.empty();
		}
		return findFirstByNameIgnoreCaseAndHiddenOrderByTmdbIdAscIdAsc(name, hidden);
	}

	/**
	 * <b>For linking only:</b> the studio with this TMDB company id, <i>hidden or not</i>, so a TMDB studio is linked to its
	 * one row instead of a visible duplicate of a hidden one (the TMDB id is unique). Callers link it to an entry and
	 * never return it: what a session is shown comes from {@code LabelService.visibleStudios} / {@link #search}, which
	 * leave hidden ones out in normal mode. Like {@code GenreRepository.findForLinking}.
	 */
	default Optional<Studio> findForLinking(SessionContext ctx, int tmdbId) {
		return findByTmdbId(tmdbId);
	}

	/**
	 * Studios without a TMDB id whose name equals {@code name} ignoring case, for filling in the id when a TMDB studio of
	 * that name is linked. Normal mode only considers the ones it can see ({@code studioVisibleTo}), full mode all of them
	 * (the genres' rule, review R10).
	 */
	default List<Studio> findWithoutTmdbId(SessionContext ctx, String name) {
		return findAll(Specification.where(studioVisibleTo(ctx))
			.and(LabelSpecs.<Studio>tmdbIdIsNull())
			.and(LabelSpecs.nameEqualsIgnoreCase(name)), Sort.by("id"));
	}

	/** Use {@link #findForLinking}. */
	Optional<Studio> findByTmdbId(Integer tmdbId);

	/**
	 * The TMDB ids among {@code tmdbIds} whose studio is hidden and so must not be shown to the session: in normal mode
	 * the hidden ones, in full mode none.
	 */
	default Set<Integer> tmdbIdsHiddenFrom(SessionContext ctx, Collection<Integer> tmdbIds) {
		if (ctx.fullAccess() || tmdbIds.isEmpty()) {
			return Set.of();
		}
		return findAll(Specification.where(studioHiddenFrom(ctx)).and(LabelSpecs.<Studio>tmdbIdIn(tmdbIds))).stream()
			.map(Studio::getTmdbId)
			.collect(Collectors.toUnmodifiableSet());
	}

	/** Use {@link #findNamed}. Postgres sorts nulls last in ascending order, so TMDB ones come first. */
	Optional<Studio> findFirstByNameIgnoreCaseAndHiddenOrderByTmdbIdAscIdAsc(String name, boolean hidden);

}
