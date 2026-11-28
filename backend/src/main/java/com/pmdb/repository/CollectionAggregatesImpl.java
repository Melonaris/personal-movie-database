package com.pmdb.repository;

import com.pmdb.model.CollectionInfo;
import com.pmdb.model.CoverEntry;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.CollectionReach;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * {@link CollectionAggregates}: one grouped query per part (entry counts, child counts, parents, posters) over the ids
 * of the given collections.
 * <ul>
 * <li>Entries: the direct members joined to their entry, live and {@code ownerVisibleTo}, counted distinct.</li>
 * <li>Children and parents: the links joined to the other collection, which must exist for the session
 * ({@code collectionExists}).</li>
 * <li>Cover: the reach rows from the collection (itself included) to the collections whose live member entries the
 * session sees (with or without a poster, step 28.17), by title ignoring case, then id; the first {@link CollectionInfo#MAX_POSTERS} distinct
 * entries per collection. A normal collection only reaches normal ones (plan.md → Feature 20, decision 4).</li>
 * </ul>
 */
class CollectionAggregatesImpl implements CollectionAggregates {

	private final EntityManager em;

	CollectionAggregatesImpl(EntityManager em) {
		this.em = em;
	}

	@Override
	public List<CollectionInfo> summarize(SessionContext ctx, List<EntryCollection> collections) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		if (collections.isEmpty()) {
			return List.of();
		}
		Set<UUID> ids = new LinkedHashSet<>();
		collections.forEach(c -> ids.add(c.getId()));
		Map<UUID, Integer> entryCounts = entryCounts(ctx, ids);
		Map<UUID, Integer> childCounts = childCounts(ctx, ids);
		Map<UUID, List<UUID>> parents = parents(ctx, ids);
		Map<UUID, List<CoverEntry>> covers = covers(ctx, ids);
		List<CollectionInfo> result = new ArrayList<>();
		for (EntryCollection c : collections) {
			UUID id = c.getId();
			result.add(new CollectionInfo(c, parents.getOrDefault(id, List.of()), childCounts.getOrDefault(id, 0),
					entryCounts.getOrDefault(id, 0), covers.getOrDefault(id, List.of())));
		}
		return result;
	}

	/** Live direct member entries the session sees, per collection. */
	private Map<UUID, Integer> entryCounts(SessionContext ctx, Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> q = cb.createTupleQuery();
		Root<CollectionMember> member = q.from(CollectionMember.class);
		Join<CollectionMember, Entry> entry = member.join("entry");
		q.multiselect(member.get("collectionId"), cb.countDistinct(entry.get("id")))
			.where(member.get("collectionId").in(ids), cb.isNull(entry.get("deletedAt")),
					VisibilitySpecs.ownerVisibleTo(ctx, entry, cb))
			.groupBy(member.get("collectionId"));
		return counts(q);
	}

	/** Direct sub-collections that exist for the session, per parent. */
	private Map<UUID, Integer> childCounts(SessionContext ctx, Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> q = cb.createTupleQuery();
		Root<CollectionChild> link = q.from(CollectionChild.class);
		Join<CollectionChild, EntryCollection> child = link.join("child");
		q.multiselect(link.get("parentId"), cb.countDistinct(link.get("childId")))
			.where(link.get("parentId").in(ids), VisibilitySpecs.collectionExists(ctx, child, q, cb))
			.groupBy(link.get("parentId"));
		return counts(q);
	}

	private Map<UUID, Integer> counts(CriteriaQuery<Tuple> q) {
		Map<UUID, Integer> counts = new HashMap<>();
		for (Tuple t : em.createQuery(q).getResultList()) {
			counts.put(t.get(0, UUID.class), Math.toIntExact(t.get(1, Long.class)));
		}
		return counts;
	}

	/** Parents that exist for the session, per child, by name ignoring case, then id. */
	private Map<UUID, List<UUID>> parents(SessionContext ctx, Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> q = cb.createTupleQuery();
		Root<CollectionChild> link = q.from(CollectionChild.class);
		Join<CollectionChild, EntryCollection> parent = link.join("parent");
		q.multiselect(link.get("childId"), link.get("parentId"))
			.where(link.get("childId").in(ids), VisibilitySpecs.collectionExists(ctx, parent, q, cb))
			.orderBy(cb.asc(cb.lower(parent.get("name"))), cb.asc(parent.get("id")));
		Map<UUID, List<UUID>> parents = new HashMap<>();
		for (Tuple t : em.createQuery(q).getResultList()) {
			parents.computeIfAbsent(t.get(0, UUID.class), k -> new ArrayList<>()).add(t.get(1, UUID.class));
		}
		return parents;
	}

	/**
	 * The first four live entries the session sees within each collection, by title, with their posters or none
	 * (step 28.17: an entry without a poster takes its tile too, with its own placeholder).
	 */
	private Map<UUID, List<CoverEntry>> covers(SessionContext ctx, Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> q = cb.createTupleQuery();
		Root<CollectionReach> reach = q.from(CollectionReach.class);
		Root<CollectionMember> member = q.from(CollectionMember.class);
		Join<CollectionMember, Entry> entry = member.join("entry");
		q.multiselect(reach.get("ancestorId"), entry.get("id"), entry.get("title"), entry.get("posterPath"))
			.where(reach.get("ancestorId").in(ids), cb.equal(member.get("collectionId"), reach.get("descendantId")),
					cb.isNull(entry.get("deletedAt")), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb))
			.orderBy(cb.asc(cb.lower(entry.get("title"))), cb.asc(entry.get("id")));
		Map<UUID, Set<UUID>> seen = new HashMap<>();
		Map<UUID, List<CoverEntry>> covers = new HashMap<>();
		for (Tuple t : em.createQuery(q).getResultList()) {
			UUID collection = t.get(0, UUID.class);
			List<CoverEntry> tiles = covers.computeIfAbsent(collection, k -> new ArrayList<>());
			if (tiles.size() < CollectionInfo.MAX_POSTERS
					&& seen.computeIfAbsent(collection, k -> new HashSet<>()).add(t.get(1, UUID.class))) {
				tiles.add(new CoverEntry(t.get(2, String.class), t.get(3, String.class)));
			}
		}
		return covers;
	}

}
