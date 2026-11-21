package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.castVisibleTo;

import com.pmdb.model.RolePair;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.repository.spec.CastSpecs;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * Roles (step 13). Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.castVisibleTo(ctx)}: the role's entry is visible to the session and, in normal mode, its actor
 * is not hidden. The one deliberate exception is {@link #rolePairsOf} (the duplicate skip, never returned).
 */
public interface CastRoleRepository extends JpaRepository<CastRole, UUID>, JpaSpecificationExecutor<CastRole> {

	/**
	 * The roles of one entry the session may see, with their actors, in {@link CastSpecs#ROLE_ORDER}. The caller loaded
	 * the entry live through the same session (a trashed entry's roles are never asked for).
	 */
	default List<CastRole> findForEntry(SessionContext ctx, UUID entryId) {
		return findAll(Specification.where(castVisibleTo(ctx)).and(CastSpecs.ofEntry(entryId)).and(CastSpecs.withPerson()),
				CastSpecs.ROLE_ORDER);
	}

	/** One role of the given entry, if the session may see it (normal mode: never a hidden actor's role). */
	default Optional<CastRole> findOwned(SessionContext ctx, UUID entryId, UUID roleId) {
		return findOne(Specification.where(castVisibleTo(ctx))
			.and(CastSpecs.ofEntry(entryId))
			.and(CastSpecs.hasId(roleId))
			.and(CastSpecs.withPerson()));
	}

	/**
	 * The roles of one actor on live entries the session may see, with their entries and actor fetched (the person
	 * page), in {@link CastSpecs#ROLE_ORDER}.
	 */
	default List<CastRole> findForPerson(SessionContext ctx, UUID personId) {
		return findAll(Specification.where(castVisibleTo(ctx))
			.and(CastSpecs.ofPerson(personId))
			.and(CastSpecs.ofLiveEntry())
			.and(CastSpecs.withPerson())
			.and(CastSpecs.withEntry()), CastSpecs.ROLE_ORDER);
	}

	/**
	 * Every role the session may see, with its actor (the export; the caller keeps the roles of the entries it
	 * exports, which are live).
	 */
	default List<CastRole> findAllVisible(SessionContext ctx) {
		return findAll(Specification.where(castVisibleTo(ctx)).and(CastSpecs.withPerson()), CastSpecs.ROLE_ORDER);
	}

	/**
	 * <b>For the duplicate skip only:</b> the actor and character of every role of the entry, <i>also a hidden
	 * actor's</i>, so attaching a TMDB pick the entry already has (same actor, same character) adds nothing (and says
	 * nothing) in either mode (review R60). The caller loaded the entry through the same session; the pairs are never
	 * returned to the client.
	 */
	default List<RolePair> rolePairsOf(SessionContext ctx, UUID entryId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return rolePairs(entryId);
	}

	/** Use {@link #rolePairsOf}. */
	@Query("select new com.pmdb.model.RolePair(r.person.id, r.characterName) from CastRole r where r.entry.id = :entryId")
	List<RolePair> rolePairs(UUID entryId);

	/** Deletes a role the caller got from {@link #findOwned} (so the session may see it). */
	default void remove(SessionContext ctx, CastRole role) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(role);
	}

}
