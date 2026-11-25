package com.pmdb.repository.spec;

import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Building blocks for actors ({@link Person}) and roles ({@link CastRole}), step 13. The hidden filter comes from
 * {@link VisibilitySpecs#personVisibleTo} / {@link VisibilitySpecs#castVisibleTo}, which the repository methods always
 * add.
 */
public final class CastSpecs {

	/**
	 * The order of an entry's roles: TMDB's billing order (roles without one last), then the actor's name ignoring
	 * case, the character (none last), the id.
	 */
	public static final Sort ROLE_ORDER = Sort.by(Sort.Order.asc("billingOrder").nullsLast(),
			Sort.Order.asc("person.name").ignoreCase(), Sort.Order.asc("characterName").nullsLast(),
			Sort.Order.asc("id"));

	/** Actors by name ignoring case, then id. */
	public static final Sort BY_NAME = LabelSpecs.BY_NAME;

	private CastSpecs() {
	}

	/** Roles of the given entry. */
	public static Specification<CastRole> ofEntry(UUID entryId) {
		return (root, query, cb) -> cb.equal(root.get("entry").get("id"), entryId);
	}

	/** Roles of the given actor. */
	public static Specification<CastRole> ofPerson(UUID personId) {
		return (root, query, cb) -> cb.equal(root.get("person").get("id"), personId);
	}

	/** The row (role or actor) with this id. */
	public static <T> Specification<T> hasId(UUID id) {
		return (root, query, cb) -> cb.equal(root.get("id"), id);
	}

	/** Roles whose entry is not in the trash. */
	public static Specification<CastRole> ofLiveEntry() {
		return (root, query, cb) -> cb.isNull(root.get("entry").get("deletedAt"));
	}

	/** Fetches the role's actor in the same query (every role response shows it). */
	public static Specification<CastRole> withPerson() {
		return (root, query, cb) -> {
			if (!Long.class.equals(query.getResultType())) {
				root.fetch("person", JoinType.INNER);
			}
			return cb.conjunction();
		};
	}

	/** Fetches the role's entry in the same query (the person page lists the entries). */
	public static Specification<CastRole> withEntry() {
		return (root, query, cb) -> {
			if (!Long.class.equals(query.getResultType())) {
				root.fetch("entry", JoinType.INNER);
			}
			return cb.conjunction();
		};
	}

	/** Actor name contains {@code q}, ignoring case; a null or blank {@code q} matches everything. */
	public static Specification<Person> nameContains(String q) {
		return LabelSpecs.nameContains(q);
	}

	/**
	 * Full mode only (the Actors page's Only hidden filter, step 22): actors that are hidden themselves or have a role
	 * on a live hidden entry. A filter of what full mode sees anyway, like {@code EntrySpecs.hiddenIs}; never a
	 * visibility rule (that is {@link VisibilitySpecs}).
	 */
	public static Specification<Person> hiddenOrOnHiddenEntry() {
		return (root, query, cb) -> {
			Subquery<Integer> onHidden = query.subquery(Integer.class);
			Root<CastRole> role = onHidden.from(CastRole.class);
			Join<CastRole, Entry> entry = role.join("entry");
			onHidden.select(cb.literal(1))
				.where(cb.equal(role.get("person").get("id"), root.get("id")), cb.isNull(entry.get("deletedAt")),
						cb.isTrue(entry.get("hidden")));
			return cb.or(cb.isTrue(root.get("hidden")), cb.exists(onHidden));
		};
	}

	/** Actors whose TMDB person id is one of {@code tmdbPersonIds}. */
	public static Specification<Person> tmdbPersonIdIn(Collection<Integer> tmdbPersonIds) {
		return (root, query, cb) -> root.get("tmdbPersonId").in(tmdbPersonIds);
	}

}
