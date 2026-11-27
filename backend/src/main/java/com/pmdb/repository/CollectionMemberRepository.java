package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionMember;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.criteria.Join;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The member entries of collections (step 28, plan.md → Feature 20). Guarded like the watch data: a membership names
 * an entry, hidden ones included, so outside this package it is only written ({@code save}, {@code flush}) or read and
 * removed through methods that take a {@link SessionContext} (ArchitectureTest); the entry side is filtered with
 * {@link VisibilitySpecs#ownerVisibleTo} like every row reached through its entry. A permanently deleted entry or a
 * deleted collection takes its rows with it ({@code ON DELETE CASCADE}).
 */
public interface CollectionMemberRepository
		extends JpaRepository<CollectionMember, CollectionMember.Key>, JpaSpecificationExecutor<CollectionMember> {

	/** Entry title ignoring case, then id. */
	Sort BY_ENTRY_TITLE = Sort.by(Sort.Order.asc("entry.title").ignoreCase(), Sort.Order.asc("entryId"));

	/**
	 * The ids of the live entries the session sees that are direct members of {@code collectionId} (the collection
	 * page's "Already in" marks), by title.
	 */
	default List<UUID> entryIdsOf(SessionContext ctx, UUID collectionId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<CollectionMember> live = (root, query, cb) -> {
			Join<CollectionMember, Entry> entry = root.join("entry");
			return cb.and(cb.equal(root.get("collectionId"), collectionId), cb.isNull(entry.get("deletedAt")),
					VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		};
		return findAll(live, BY_ENTRY_TITLE).stream().map(CollectionMember::getEntryId).toList();
	}

	/** Whether {@code entry} is a direct member of {@code collection} (both got through a {@code ctx} method). */
	default boolean linked(SessionContext ctx, EntryCollection collection, Entry entry) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return existsById(new CollectionMember.Key(collection.getId(), entry.getId()));
	}

	/** Removes {@code entry} from {@code collection} if it is a member (both got through a {@code ctx} method). */
	default void unlink(SessionContext ctx, EntryCollection collection, Entry entry) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		findById(new CollectionMember.Key(collection.getId(), entry.getId())).ifPresent(this::delete);
	}

	/**
	 * The strip of a normal-mode delete: removes the memberships of {@code collection} (got through a {@code ctx}
	 * method) whose entry the session sees, live or in the trash; the hidden members stay (plan.md → Feature 20,
	 * "Deleting").
	 */
	default void removeVisibleMembers(SessionContext ctx, EntryCollection collection) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<CollectionMember> visible = (root, query, cb) -> {
			Join<CollectionMember, Entry> entry = root.join("entry");
			return cb.and(cb.equal(root.get("collectionId"), collection.getId()),
					VisibilitySpecs.ownerVisibleTo(ctx, entry, cb));
		};
		deleteAll(findAll(visible));
	}

}
