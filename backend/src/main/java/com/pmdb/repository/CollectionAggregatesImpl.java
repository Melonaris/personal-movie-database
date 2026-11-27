package com.pmdb.repository;

import com.pmdb.model.CollectionInfo;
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
 * {@link CollectionAggregates}: one grouped query per part (entry counts, child counts, parents, posters, and in full
 * mode the two marks) over the ids of the given collections.
 * <ul>
 * <li>Entries: the direct members joined to their entry, live and {@code ownerVisibleTo}, counted distinct.</li>
 * <li>Children and parents: the links joined to the other collection, which must exist for the session
 * ({@code collectionExists}).</li>
 * <li>Posters: the reach rows from the collection (itself included; in normal mode only {@code visible_path}) to the
 * collections whose live member entries the session sees, with a poster, by title ignoring case, then id; the first
 * {@link CollectionInfo#MAX_POSTERS} distinct entries per collection.</li>
 * <li>Full mode: "has hidden content" is a live hidden member entry or an existing hidden child; "only in full mode" is
 * a collection that is not hidden and doesn't exist for {@link SessionContext#NORMAL}.</li>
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
		Map<UUID, List<String>> posters = posters(ctx, ids);
		Set<UUID> withHiddenContent = ctx.fullAccess() ? withHiddenContent(ids) : Set.of();
		Set<UUID> existingInNormalMode = ctx.fullAccess() ? existingInNormalMode(ids) : Set.of();
		List<CollectionInfo> result = new ArrayList<>();
		for (EntryCollection c : collections) {
			UUID id = c.getId();
			boolean onlyInFullMode = ctx.fullAccess() && !c.isHidden() && !existingInNormalMode.contains(id);
			result.add(new CollectionInfo(c, parents.getOrDefault(id, List.of()), childCounts.getOrDefault(id, 0),
					entryCounts.getOrDefault(id, 0), posters.getOrDefault(id, List.of()), withHiddenContent.contains(id),
					onlyInFullMode));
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

	/** Up to four posters of the live entries the session sees within each collection, by title. */
	private Map<UUID, List<String>> posters(SessionContext ctx, Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<Tuple> q = cb.createTupleQuery();
		Root<CollectionReach> reach = q.from(CollectionReach.class);
		Root<CollectionMember> member = q.from(CollectionMember.class);
		Join<CollectionMember, Entry> entry = member.join("entry");
		q.multiselect(reach.get("ancestorId"), entry.get("id"), entry.get("posterPath"))
			.where(reach.get("ancestorId").in(ids), cb.equal(member.get("collectionId"), reach.get("descendantId")),
					ctx.fullAccess() ? cb.conjunction() : cb.isTrue(reach.get("visiblePath")),
					cb.isNull(entry.get("deletedAt")), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb),
					cb.isNotNull(entry.get("posterPath")))
			.orderBy(cb.asc(cb.lower(entry.get("title"))), cb.asc(entry.get("id")));
		Map<UUID, Set<UUID>> seen = new HashMap<>();
		Map<UUID, List<String>> posters = new HashMap<>();
		for (Tuple t : em.createQuery(q).getResultList()) {
			UUID collection = t.get(0, UUID.class);
			List<String> paths = posters.computeIfAbsent(collection, k -> new ArrayList<>());
			if (paths.size() < CollectionInfo.MAX_POSTERS
					&& seen.computeIfAbsent(collection, k -> new HashSet<>()).add(t.get(1, UUID.class))) {
				paths.add(t.get(2, String.class));
			}
		}
		return posters;
	}

	/** Full mode: the collections with a live hidden member entry or an existing hidden sub-collection. */
	private Set<UUID> withHiddenContent(Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		Set<UUID> result = new HashSet<>();

		CriteriaQuery<UUID> members = cb.createQuery(UUID.class);
		Root<CollectionMember> member = members.from(CollectionMember.class);
		Join<CollectionMember, Entry> entry = member.join("entry");
		members.select(member.get("collectionId"))
			.distinct(true)
			.where(member.get("collectionId").in(ids), cb.isNull(entry.get("deletedAt")),
					cb.isTrue(entry.get("hidden")));
		result.addAll(em.createQuery(members).getResultList());

		CriteriaQuery<UUID> children = cb.createQuery(UUID.class);
		Root<CollectionChild> link = children.from(CollectionChild.class);
		Join<CollectionChild, EntryCollection> child = link.join("child");
		children.select(link.get("parentId"))
			.distinct(true)
			.where(link.get("parentId").in(ids), cb.isTrue(child.get("hidden")),
					VisibilitySpecs.collectionExists(SessionContext.FULL, child, children, cb));
		result.addAll(em.createQuery(children).getResultList());
		return result;
	}

	/** Full mode: which of the collections exist for a normal session. */
	private Set<UUID> existingInNormalMode(Set<UUID> ids) {
		CriteriaBuilder cb = em.getCriteriaBuilder();
		CriteriaQuery<UUID> q = cb.createQuery(UUID.class);
		Root<EntryCollection> c = q.from(EntryCollection.class);
		q.select(c.get("id"))
			.where(c.get("id").in(ids), VisibilitySpecs.collectionExists(SessionContext.NORMAL, c, q, cb));
		return new HashSet<>(em.createQuery(q).getResultList());
	}

}
