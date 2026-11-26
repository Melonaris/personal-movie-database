package com.pmdb.repository;

import com.pmdb.model.GenreBrowseQuery;
import com.pmdb.model.GenreUsage;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Genre;
import com.pmdb.model.enums.GenreSort;
import com.pmdb.repository.spec.LabelSpecs;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * {@link GenreAggregates}: the entries joined to their genres, grouped by genre. The entry side is
 * {@code ownerVisibleTo} (live and, in normal mode, not hidden), the genre side {@code linkedLabelVisibleTo} (normal
 * mode: not hidden). An inner join, so a genre no visible live entry carries is never listed.
 */
class GenreAggregatesImpl implements GenreAggregates {

	private final EntityManager em;

	GenreAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<GenreUsage> browse(SessionContext ctx, GenreBrowseQuery query) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Objects.requireNonNull(query, "GenreBrowseQuery is required");
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> criteria = cb.createTupleQuery();
		Root<Entry> entry = criteria.from(Entry.class);
		Join<Entry, Genre> genre = entry.join("genres");
		Expression<Long> count = cb.countDistinct(entry.get("id"));
		criteria.multiselect(genre, count)
			.where(filter(ctx, query, cb, entry, genre))
			.groupBy(genre.get("id"))
			.orderBy(order(query.sort(), cb, genre, count));
		return em.createQuery(criteria)
			.getResultList()
			.stream()
			.map(t -> new GenreUsage(t.get(0, Genre.class), t.get(1, Long.class)))
			.toList();
	}

	private static Predicate[] filter(SessionContext ctx, GenreBrowseQuery query, CriteriaBuilder cb,
			Root<Entry> entry, Join<Entry, Genre> genre) {
		List<Predicate> where = new ArrayList<>();
		where.add(cb.isNull(entry.get("deletedAt")));
		where.add(VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		where.add(VisibilitySpecs.linkedLabelVisibleTo(ctx, genre, cb));
		where.add(LabelSpecs.nameContains(cb, genre, query.q()));
		return where.toArray(Predicate[]::new);
	}

	private static List<Order> order(GenreSort sort, CriteriaBuilder cb, Join<Entry, Genre> genre,
			Expression<Long> count) {
		List<Order> order = new ArrayList<>();
		if (sort == GenreSort.ENTRIES) {
			order.add(cb.desc(count));
		}
		order.add(cb.asc(cb.lower(genre.get("name"))));
		order.add(cb.asc(genre.get("id")));
		return order;
	}

}
