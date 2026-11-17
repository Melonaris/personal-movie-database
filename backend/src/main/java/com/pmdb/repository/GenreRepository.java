package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.genreVisibleTo;

import com.pmdb.model.entity.Genre;
import com.pmdb.repository.spec.LabelSpecs;
import com.pmdb.security.SessionContext;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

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

	/** Use {@link #findNamed}. Postgres sorts nulls last in ascending order, so TMDB genres come first. */
	Optional<Genre> findFirstByNameAndHiddenOrderByTmdbGenreIdAscIdAsc(String name, boolean hidden);

}
