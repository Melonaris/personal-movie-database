package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.TagBrowseQuery;
import com.pmdb.model.TagUsage;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.Tag;
import com.pmdb.model.enums.TagSort;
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
 * {@link TagAggregates}: the entries joined to their tags, grouped by tag. The entry side is
 * {@code ownerVisibleTo} (live and, in normal mode, not hidden), the tag side {@code linkedLabelVisibleTo} (normal
 * mode: not hidden). An inner join, so a tag no visible live entry carries is never listed.
 */
class TagAggregatesImpl implements TagAggregates {

	private final EntityManager em;

	TagAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<TagUsage> browse(SessionContext ctx, TagBrowseQuery query) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Objects.requireNonNull(query, "TagBrowseQuery is required");
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> criteria = cb.createTupleQuery();
		Root<Entry> entry = criteria.from(Entry.class);
		Join<Entry, Tag> tag = entry.join("tags");
		Expression<Long> count = cb.countDistinct(entry.get("id"));
		criteria.multiselect(tag, count)
			.where(filter(ctx, query, cb, entry, tag))
			.groupBy(tag.get("id"))
			.orderBy(order(query.sort(), cb, tag, count));
		return em.createQuery(criteria)
			.getResultList()
			.stream()
			.map(t -> new TagUsage(t.get(0, Tag.class), t.get(1, Long.class)))
			.toList();
	}

	private static Predicate[] filter(SessionContext ctx, TagBrowseQuery query, CriteriaBuilder cb,
			Root<Entry> entry, Join<Entry, Tag> tag) {
		List<Predicate> where = new ArrayList<>();
		where.add(cb.isNull(entry.get("deletedAt")));
		where.add(VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		where.add(VisibilitySpecs.linkedLabelVisibleTo(ctx, tag, cb));
		where.add(LabelSpecs.nameContains(cb, tag, query.q()));
		return where.toArray(Predicate[]::new);
	}

	private static List<Order> order(TagSort sort, CriteriaBuilder cb, Join<Entry, Tag> tag,
			Expression<Long> count) {
		List<Order> order = new ArrayList<>();
		if (sort == TagSort.ENTRIES) {
			order.add(cb.desc(count));
		}
		order.add(cb.asc(cb.lower(tag.get("name"))));
		order.add(cb.asc(tag.get("id")));
		return order;
	}

}
