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
import org.springframework.data.domain.Sort;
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
	 * A genre with this name ignoring case and this hidden flag (TMDB genres first, then the lowest id), for linking it
	 * to an entry (review R12: names are compared ignoring case everywhere). Hidden genres are only ever found for a
	 * full session.
	 */
	default Optional<Genre> findNamed(SessionContext ctx, String name, boolean hidden) {
		if (hidden && !ctx.fullAccess()) {
			return Optional.empty();
		}
		return findFirstByNameIgnoreCaseAndHiddenOrderByTmdbGenreIdAscIdAsc(name, hidden);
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
	 * genre of that name is applied. Normal mode only considers genres it can see ({@code genreVisibleTo}: not hidden
	 * and carried by a visible live entry), so it never changes a hidden genre and a genre only hidden or trashed
	 * entries carry never makes a visible name ambiguous (review R10). Full mode considers all of them.
	 */
	default List<Genre> findWithoutTmdbId(SessionContext ctx, String name) {
		return findAll(Specification.where(genreVisibleTo(ctx))
			.and(LabelSpecs.tmdbGenreIdIsNull())
			.and(LabelSpecs.nameEqualsIgnoreCase(name)), Sort.by("id"));
	}

	/** Use {@link #findForLinking}. */
	Optional<Genre> findByTmdbGenreId(Integer tmdbGenreId);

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
	Optional<Genre> findFirstByNameIgnoreCaseAndHiddenOrderByTmdbGenreIdAscIdAsc(String name, boolean hidden);

}
