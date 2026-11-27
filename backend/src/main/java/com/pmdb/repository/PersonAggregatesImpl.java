package com.pmdb.repository;

import com.pmdb.model.PersonBrowseQuery;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CastRole;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Person;
import com.pmdb.model.enums.PersonSort;
import com.pmdb.repository.spec.CastSpecs;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/**
 * {@link PersonAggregates}: the actors joined to their roles on live entries, grouped by actor, with the visibility of
 * the role queries ({@code VisibilitySpecs.ownerVisibleTo} on the entry, {@code linkedPersonVisibleTo} on the actor).
 * The Actors page ({@link #browse}) and the actor picture tasks ({@link #pictureTasks}, step 25) share the query.
 */
class PersonAggregatesImpl implements PersonAggregates {

	private final EntityManager em;

	PersonAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	/** The conditions of one counted actor query, built once for the page and once for its total. */
	@FunctionalInterface
	private interface Where {

		Predicate[] of(CriteriaQuery<?> criteria, CriteriaBuilder cb, Root<Person> person, Root<CastRole> role,
				Join<CastRole, Entry> entry);

	}

	@Override
	public Page<Counted> browse(SessionContext ctx, PersonBrowseQuery query) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return counted((criteria, cb, person, role, entry) -> filter(ctx, query, criteria, cb, person, role, entry),
				query.sort(), query.page(), query.size());
	}

	@Override
	public Page<Counted> pictureTasks(SessionContext ctx, int page, int size) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return counted((criteria, cb, person, role, entry) -> new Predicate[] {
				cb.equal(role.get("person").get("id"), person.get("id")), cb.isNull(entry.get("deletedAt")),
				VisibilitySpecs.ownerVisibleTo(ctx, entry, cb), VisibilitySpecs.linkedPersonVisibleTo(ctx, person, cb),
				cb.isNull(person.get("pictureUrl")), cb.isFalse(person.get("pictureUnknown")) }, PersonSort.NAME,
				page, size);
	}

	/**
	 * One page of actors joined to their roles and those roles' entries, grouped by actor, with the count of distinct
	 * entries, whether one of them is hidden, and the total of the same actors.
	 */
	private Page<Counted> counted(Where where, PersonSort sort, int pageNumber, int size) {
		CriteriaBuilder cb = em.getCriteriaBuilder();

		CriteriaQuery<Tuple> page = cb.createTupleQuery();
		Root<Person> person = page.from(Person.class);
		Root<CastRole> role = page.from(CastRole.class);
		Join<CastRole, Entry> entry = role.join("entry");
		Expression<Long> count = cb.countDistinct(entry.get("id"));
		Expression<Integer> onHidden = cb
			.max(cb.<Integer>selectCase().when(cb.isTrue(entry.get("hidden")), 1).otherwise(0));
		page.multiselect(person, count, onHidden)
			.where(where.of(page, cb, person, role, entry))
			.groupBy(person.get("id"))
			.orderBy(order(sort, cb, person, count));
		long offset = (long) pageNumber * size;
		List<Counted> items = offset > Integer.MAX_VALUE ? List.of()
				: em.createQuery(page)
					.setFirstResult((int) offset)
					.setMaxResults(size)
					.getResultList()
					.stream()
					.map(t -> new Counted(t.get(0, Person.class), t.get(1, Long.class), t.get(2, Integer.class) > 0))
					.toList();

		CriteriaQuery<Long> total = cb.createQuery(Long.class);
		Root<Person> countedPerson = total.from(Person.class);
		Root<CastRole> countedRole = total.from(CastRole.class);
		Join<CastRole, Entry> countedEntry = countedRole.join("entry");
		total.select(cb.countDistinct(countedPerson.get("id")))
			.where(where.of(total, cb, countedPerson, countedRole, countedEntry));
		return new PageImpl<>(items, PageRequest.of(pageNumber, size), em.createQuery(total).getSingleResult());
	}

	/**
	 * The role belongs to the actor, its entry is live and visible to the session, the actor is visible (normal mode:
	 * not hidden), plus the query's filters; the full-mode filter only for a full session.
	 */
	private static Predicate[] filter(SessionContext ctx, PersonBrowseQuery query, CriteriaQuery<?> criteria,
			CriteriaBuilder cb, Root<Person> person, Root<CastRole> role, Join<CastRole, Entry> entry) {
		List<Predicate> where = new ArrayList<>();
		where.add(cb.equal(role.get("person").get("id"), person.get("id")));
		where.add(cb.isNull(entry.get("deletedAt")));
		where.add(VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		where.add(VisibilitySpecs.linkedPersonVisibleTo(ctx, person, cb));
		Predicate name = CastSpecs.nameContains(query.q()).toPredicate(person, criteria, cb);
		if (name != null) {
			where.add(name);
		}
		if (query.noPicture()) {
			where.add(cb.isNull(person.get("pictureUrl")));
		}
		if (ctx.fullAccess() && query.hidden() != null) {
			Predicate marked = CastSpecs.hiddenOrOnHiddenEntry().toPredicate(person, criteria, cb);
			where.add(query.hidden() ? marked : cb.not(marked));
		}
		return where.toArray(Predicate[]::new);
	}

	private static List<Order> order(PersonSort sort, CriteriaBuilder cb, Root<Person> person, Expression<Long> count) {
		List<Order> order = new ArrayList<>();
		if (sort == PersonSort.ENTRIES) {
			order.add(cb.desc(count));
		}
		order.add(cb.asc(cb.lower(person.get("name"))));
		order.add(cb.asc(person.get("id")));
		return order;
	}

	@Override
	public List<EntryOfPerson> liveEntriesOf(SessionContext ctx, Collection<UUID> personIds) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		if (personIds.isEmpty()) {
			return List.of();
		}
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<EntryOfPerson> query = cb.createQuery(EntryOfPerson.class);
		Root<CastRole> role = query.from(CastRole.class);
		Join<CastRole, Entry> entry = role.join("entry");
		Join<CastRole, Person> person = role.join("person");
		query
			.select(cb.construct(EntryOfPerson.class, person.<UUID>get("id"), entry.<UUID>get("id"),
					entry.<String>get("title"), entry.<LocalDate>get("releaseDate")))
			.distinct(true)
			.where(person.get("id").in(personIds), cb.isNull(entry.get("deletedAt")),
					VisibilitySpecs.ownerVisibleTo(ctx, entry, cb), VisibilitySpecs.linkedPersonVisibleTo(ctx, person, cb));
		return em.createQuery(query).getResultList();
	}

}
