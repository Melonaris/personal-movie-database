package com.pmdb.repository;

import com.pmdb.model.CompanyBrowseQuery;
import com.pmdb.model.CompanyUsage;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CompanyLabel;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.enums.CompanySort;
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
 * The one Criteria query behind {@link StudioAggregates} and {@link NetworkAggregates}, like {@code GenreAggregatesImpl}:
 * the entries joined to their studios (or networks) and grouped by the label. The entry side is {@code ownerVisibleTo}
 * (live and, in normal mode, not hidden), the label side {@code linkedLabelVisibleTo} (normal mode: not hidden). An
 * inner join, so a label no visible live entry carries is never listed.
 */
final class CompanyAggregatesSupport {

	private CompanyAggregatesSupport() {
	}

	/** @param attribute the entry's attribute holding the labels ({@code studios} or {@code networks}) */
	static <L extends CompanyLabel> List<CompanyUsage<L>> browse(EntityManager em, SessionContext ctx,
			CompanyBrowseQuery query, Class<L> type, String attribute) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Objects.requireNonNull(query, "CompanyBrowseQuery is required");
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> criteria = cb.createTupleQuery();
		Root<Entry> entry = criteria.from(Entry.class);
		Join<Entry, L> label = entry.join(attribute);
		Expression<Long> count = cb.countDistinct(entry.get("id"));
		criteria.multiselect(label, count)
			.where(filter(ctx, query, cb, entry, label))
			.groupBy(label.get("id"))
			.orderBy(order(query.sort(), cb, label, count));
		return em.createQuery(criteria)
			.getResultList()
			.stream()
			.map(t -> new CompanyUsage<>(t.get(0, type), t.get(1, Long.class)))
			.toList();
	}

	private static <L> Predicate[] filter(SessionContext ctx, CompanyBrowseQuery query, CriteriaBuilder cb,
			Root<Entry> entry, Join<Entry, L> label) {
		List<Predicate> where = new ArrayList<>();
		where.add(cb.isNull(entry.get("deletedAt")));
		where.add(VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		where.add(VisibilitySpecs.linkedLabelVisibleTo(ctx, label, cb));
		where.add(LabelSpecs.nameContains(cb, label, query.q()));
		return where.toArray(Predicate[]::new);
	}

	private static <L> List<Order> order(CompanySort sort, CriteriaBuilder cb, Join<Entry, L> label,
			Expression<Long> count) {
		List<Order> order = new ArrayList<>();
		if (sort == CompanySort.ENTRIES) {
			order.add(cb.desc(count));
		}
		order.add(cb.asc(cb.lower(label.get("name"))));
		order.add(cb.asc(label.get("id")));
		return order;
	}

}
