package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.composerVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Composer;
import com.pmdb.repository.spec.LabelSpecs;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Composers (step 15). Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.composerVisibleTo(ctx)}: in normal mode a composer exists only if a visible, live entry names
 * it. The deliberate exceptions are the link-only {@link #findForLinking(SessionContext, int)} and
 * {@link #findForLinking(SessionContext, String)} (never returned, only linked; ArchUnit-checked).
 */
public interface ComposerRepository extends JpaRepository<Composer, UUID>, JpaSpecificationExecutor<Composer> {

	/** Composers the session may see whose name contains {@code q} (ignoring case), by name, at most {@code limit}. */
	default List<Composer> search(SessionContext ctx, String q, int limit) {
		return findBy(Specification.where(composerVisibleTo(ctx)).and(LabelSpecs.nameContains(q)),
				query -> query.sortBy(LabelSpecs.BY_NAME).limit(Math.clamp(limit, 1, 500)).all());
	}

	/**
	 * Every composer the session may see, by name (the export): in normal mode exactly the composers of visible, live
	 * entries; in full mode every composer, also an unused one.
	 */
	default List<Composer> findAllVisible(SessionContext ctx) {
		return findAll(Specification.where(composerVisibleTo(ctx)), LabelSpecs.BY_NAME);
	}

	/**
	 * <b>For linking only:</b> the composer with this TMDB person id, whether the session may see it or not
	 * ({@code tmdb_person_id} is unique, so there is never a second row; plan.md → Feature 6, residual risk 6). Callers
	 * link it to an entry and never return it: what a session is shown comes through the entries it sees.
	 */
	default Optional<Composer> findForLinking(SessionContext ctx, int tmdbPersonId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return findByTmdbPersonId(tmdbPersonId);
	}

	/**
	 * <b>For linking only:</b> the composer of this name ignoring case ({@code lower(name)} is unique), whether the
	 * session may see it or not. Same rules as {@link #findForLinking(SessionContext, int)}.
	 */
	default Optional<Composer> findForLinking(SessionContext ctx, String name) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return findByLowerName(name);
	}

	/**
	 * Creates the composer unless one with this name (ignoring case) or TMDB person id exists, so creating one is never
	 * a unique violation, also when two saves create the same new composer at the same time (step 15 review). Writes
	 * only; the caller reads the row with {@code findForLinking}.
	 */
	default void createIfAbsent(SessionContext ctx, String name, Integer tmdbPersonId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		insertIfAbsent(UUID.randomUUID(), name, tmdbPersonId);
	}

	/** Use {@link #findForLinking(SessionContext, int)}. */
	Optional<Composer> findByTmdbPersonId(Integer tmdbPersonId);

	/**
	 * Use {@link #findForLinking(SessionContext, String)}. Lowered by the database on both sides, exactly like the unique
	 * index on {@code lower(name)} (Java's lowercasing differs from Postgres' for some characters, step 15 review).
	 */
	@Query("select c from Composer c where lower(c.name) = lower(:name)")
	Optional<Composer> findByLowerName(String name);

	/** Use {@link #createIfAbsent}. {@code on conflict do nothing} covers both unique indexes. */
	@Modifying
	@Query(value = "insert into composer (id, name, tmdb_person_id) values (:id, :name, cast(:tmdbPersonId as integer))"
			+ " on conflict do nothing", nativeQuery = true)
	int insertIfAbsent(UUID id, String name, Integer tmdbPersonId);

}
