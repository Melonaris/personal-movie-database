package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.personHiddenFrom;
import static com.pmdb.repository.spec.VisibilitySpecs.personVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Person;
import com.pmdb.repository.spec.CastSpecs;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Actors (step 13). Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.personVisibleTo(ctx)}: in normal mode an actor exists only if it is not hidden and a visible,
 * live entry has a role of it. The one deliberate exception is {@link #findForLinking} (link-only, never returned).
 * The Actors page (step 22) is the fragment {@link PersonAggregates}.
 */
public interface PersonRepository
		extends JpaRepository<Person, UUID>, JpaSpecificationExecutor<Person>, PersonAggregates {

	/** An actor the session may see; a hidden one (or one only hidden or trashed entries use) is like a missing one. */
	default Optional<Person> find(SessionContext ctx, UUID id) {
		return findOne(Specification.where(personVisibleTo(ctx)).and(CastSpecs.hasId(id)));
	}

	/** Actors the session may see whose name contains {@code q} (ignoring case), by name, at most {@code limit}. */
	default List<Person> search(SessionContext ctx, String q, int limit) {
		return findBy(Specification.where(personVisibleTo(ctx)).and(CastSpecs.nameContains(q)),
				query -> query.sortBy(CastSpecs.BY_NAME).limit(Math.clamp(limit, 1, 500)).all());
	}

	/**
	 * Every actor the session may see, by name (the export): in normal mode exactly the actors of the roles it can see
	 * on live entries; in full mode every actor, also one without any role.
	 */
	default List<Person> findAllVisible(SessionContext ctx) {
		return findAll(Specification.where(personVisibleTo(ctx)), CastSpecs.BY_NAME);
	}

	/**
	 * <b>For linking only:</b> the actor with this TMDB person id, <i>hidden or not</i>, so attaching a TMDB role (or
	 * importing one) links the one actor row of a TMDB person instead of creating a visible duplicate of a hidden one
	 * ({@code tmdb_person_id} is unique; plan.md → Feature 5 "Normal-mode linking", residual risks 4 and 7). Callers
	 * link it to a role and never return it: what a session is shown comes from the role queries, which leave hidden
	 * actors out in normal mode.
	 */
	default Optional<Person> findForLinking(SessionContext ctx, int tmdbPersonId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return findByTmdbPersonId(tmdbPersonId);
	}

	/** Use {@link #findForLinking}. */
	Optional<Person> findByTmdbPersonId(Integer tmdbPersonId);

	/**
	 * The TMDB person ids among {@code tmdbPersonIds} whose actor must not be shown to the session (the TMDB cast of the
	 * preview and the comparison screen): in normal mode the hidden actors, in full mode none.
	 */
	default Set<Integer> tmdbPersonIdsHiddenFrom(SessionContext ctx, Collection<Integer> tmdbPersonIds) {
		if (ctx.fullAccess() || tmdbPersonIds.isEmpty()) {
			return Set.of();
		}
		return findAll(Specification.where(personHiddenFrom(ctx)).and(CastSpecs.tmdbPersonIdIn(tmdbPersonIds)))
			.stream()
			.map(Person::getTmdbPersonId)
			.collect(Collectors.toUnmodifiableSet());
	}

}
