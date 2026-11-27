package com.pmdb.repository.spec;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.CollectionReach;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryCollection;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * Building blocks for collection queries (step 28, plan.md → Feature 20). None of them is a visibility rule: the
 * repository methods compose them with {@link VisibilitySpecs#collectionVisibleTo}.
 */
public final class CollectionSpecs {

	/** Name ignoring case, then id: the order of every collection list. */
	public static final Sort BY_NAME = Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("id"));

	private CollectionSpecs() {
	}

	public static Specification<EntryCollection> hasId(UUID id) {
		return (root, query, cb) -> cb.equal(root.get("id"), id);
	}

	/** The collection is a direct sub-collection of {@code parentId} (a {@code collection_child} row). */
	public static Specification<EntryCollection> childOf(UUID parentId) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CollectionChild> link = sq.from(CollectionChild.class);
			sq.select(cb.literal(1))
				.where(cb.equal(link.get("parentId"), parentId), cb.equal(link.get("childId"), root.get("id")));
			return cb.exists(sq);
		};
	}

	/** The collection is a direct parent of {@code childId} (a {@code collection_child} row). */
	public static Specification<EntryCollection> parentOf(UUID childId) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CollectionChild> link = sq.from(CollectionChild.class);
			sq.select(cb.literal(1))
				.where(cb.equal(link.get("childId"), childId), cb.equal(link.get("parentId"), root.get("id")));
			return cb.exists(sq);
		};
	}

	/**
	 * The collection directly holds the entry {@code entryId}, and that entry is live and one the session may see
	 * ({@link VisibilitySpecs#ownerVisibleTo}): a trashed or (in normal mode) hidden entry is in no collection.
	 */
	public static Specification<EntryCollection> holdsLiveEntry(SessionContext ctx, UUID entryId) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CollectionMember> member = sq.from(CollectionMember.class);
			Join<CollectionMember, Entry> entry = member.join("entry");
			sq.select(cb.literal(1))
				.where(cb.equal(member.get("collectionId"), root.get("id")), cb.equal(entry.get("id"), entryId),
						cb.isNull(entry.get("deletedAt")), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
			return cb.exists(sq);
		};
	}

	/**
	 * The collection directly holds an entry in the trash that the session may see
	 * ({@link VisibilitySpecs#ownerVisibleTo}): the entry {@code entryId}, or any such entry when it is null. Only for the
	 * removal rule after a permanent delete or Empty trash ({@code CollectionRepository.reachableHoldersOfTrashed});
	 * never a filter of what a session sees.
	 */
	public static Specification<EntryCollection> holdsTrashedEntry(SessionContext ctx, UUID entryId) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CollectionMember> member = sq.from(CollectionMember.class);
			Join<CollectionMember, Entry> entry = member.join("entry");
			sq.select(cb.literal(1))
				.where(cb.equal(member.get("collectionId"), root.get("id")),
						entryId == null ? cb.conjunction() : cb.equal(entry.get("id"), entryId),
						cb.isNotNull(entry.get("deletedAt")), VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
			return cb.exists(sq);
		};
	}

	/**
	 * The collection reaches {@code descendantId} through child links, itself included (a {@code collection_reach} row,
	 * on the full graph: hidden collections on the way count). Only for the loop check
	 * ({@code CollectionRepository.reaches}); never a filter of what a session sees.
	 */
	public static Specification<EntryCollection> reaches(UUID descendantId) {
		return (root, query, cb) -> {
			Subquery<Integer> sq = query.subquery(Integer.class);
			Root<CollectionReach> reach = sq.from(CollectionReach.class);
			sq.select(cb.literal(1))
				.where(cb.equal(reach.get("ancestorId"), root.get("id")),
						cb.equal(reach.get("descendantId"), descendantId));
			return cb.exists(sq);
		};
	}

}
