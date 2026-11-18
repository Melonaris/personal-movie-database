package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.genreVisibleTo;

import com.pmdb.model.entity.Genre;
import com.pmdb.repository.spec.LabelSpecs;
import com.pmdb.security.SessionContext;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * Genres. Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.genreVisibleTo(ctx)}.
 */
public interface GenreRepository extends JpaRepository<Genre, UUID>, JpaSpecificationExecutor<Genre> {

	/** Genres whose name contains {@code q} (case-insensitive), sorted by name, at most {@code limit}. */
	default List<Genre> search(SessionContext ctx, String q, int limit) {
		return findBy(Specification.where(genreVisibleTo(ctx)).and(LabelSpecs.nameContains(q)),
				query -> query.sortBy(LabelSpecs.BY_NAME).limit(Math.clamp(limit, 1, 500)).all());
	}

	/** A genre the session may see. */
	default Optional<Genre> find(SessionContext ctx, UUID id) {
		return findOne(Specification.where(genreVisibleTo(ctx)).and(LabelSpecs.hasId(id)));
	}

	/**
	 * A genre with exactly this name and hidden flag (TMDB genres first), for linking it to an entry. Hidden genres are
	 * only ever found for a full session.
	 */
	default Optional<Genre> findNamed(SessionContext ctx, String name, boolean hidden) {
		if (hidden && !ctx.fullAccess()) {
			return Optional.empty();
		}
		return findFirstByNameAndHiddenOrderByTmdbGenreIdAscIdAsc(name, hidden);
	}

	/**
	 * <b>For linking only:</b> the genre with this TMDB genre id, <i>hidden or not</i>, so a TMDB import links the one
	 * genre row of a TMDB genre instead of creating a visible duplicate of a hidden one ({@code tmdb_genre_id} is
	 * unique). Callers link it to an entry and never return it: what a session is shown comes from
	 * {@code LabelService.visibleGenres} / {@link #search}, which leave hidden genres out in normal mode.
	 */
	default Optional<Genre> findForLinking(SessionContext ctx, int tmdbGenreId) {
		return findByTmdbGenreId(tmdbGenreId);
	}

	/**
	 * Genres without a TMDB genre id whose name equals {@code name} ignoring case, for filling in the id when a TMDB
	 * genre of that name is applied. A normal session only gets visible ones (it must never change a hidden genre).
	 */
	default List<Genre> findWithoutTmdbId(SessionContext ctx, String name) {
		return ctx.fullAccess() ? findByTmdbGenreIdIsNullAndNameIgnoreCaseOrderByIdAsc(name)
				: findByTmdbGenreIdIsNullAndNameIgnoreCaseAndHiddenFalseOrderByIdAsc(name);
	}

	/** Use {@link #findForLinking}. */
	Optional<Genre> findByTmdbGenreId(Integer tmdbGenreId);

	/** Use {@link #findWithoutTmdbId}. */
	List<Genre> findByTmdbGenreIdIsNullAndNameIgnoreCaseOrderByIdAsc(String name);

	/** Use {@link #findWithoutTmdbId}. */
	List<Genre> findByTmdbGenreIdIsNullAndNameIgnoreCaseAndHiddenFalseOrderByIdAsc(String name);

	/**
	 * The TMDB genre ids among {@code tmdbGenreIds} whose genre is hidden and so must not be shown to the session: in
	 * normal mode the hidden ones, in full mode none.
	 */
	default Set<Integer> tmdbGenreIdsHiddenFrom(SessionContext ctx, Collection<Integer> tmdbGenreIds) {
		if (ctx.fullAccess() || tmdbGenreIds.isEmpty()) {
			return Set.of();
		}
		return Set.copyOf(hiddenTmdbGenreIds(tmdbGenreIds));
	}

	/** Use {@link #tmdbGenreIdsHiddenFrom}. */
	@Query("select g.tmdbGenreId from Genre g where g.hidden = true and g.tmdbGenreId in :tmdbGenreIds")
	List<Integer> hiddenTmdbGenreIds(Collection<Integer> tmdbGenreIds);

	/** Use {@link #findNamed}. Postgres sorts nulls last in ascending order, so TMDB genres come first. */
	Optional<Genre> findFirstByNameAndHiddenOrderByTmdbGenreIdAscIdAsc(String name, boolean hidden);

}
