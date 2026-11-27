package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.collectionContentHiddenFrom;
import static com.pmdb.repository.spec.VisibilitySpecs.collectionVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.spec.CollectionSpecs;
import com.pmdb.repository.spec.VisibilitySpecs;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Collections (step 28, plan.md → Feature 20). Read only through the methods that take a {@link SessionContext}; they
 * add the existence rule {@code VisibilitySpecs.collectionVisibleTo(ctx)}, so a collection without a member the
 * session sees (recursively), and in normal mode a hidden one or one reached only through hidden ones, is simply not
 * found, exactly like an unknown id. Every list is by name ignoring case, then id ({@link CollectionSpecs#BY_NAME}).
 */
public interface CollectionRepository extends JpaRepository<EntryCollection, UUID>,
		JpaSpecificationExecutor<EntryCollection>, CollectionAggregates {

	/** A collection that exists for the session. */
	default Optional<EntryCollection> find(SessionContext ctx, UUID id) {
		return findOne(Specification.where(collectionVisibleTo(ctx)).and(CollectionSpecs.hasId(id)));
	}

	/** Every collection that exists for the session, flat. */
	default List<EntryCollection> findAllVisible(SessionContext ctx) {
		return findAll(collectionVisibleTo(ctx), CollectionSpecs.BY_NAME);
	}

	/** The direct sub-collections of {@code parentId} that exist for the session. */
	default List<EntryCollection> childrenOf(SessionContext ctx, UUID parentId) {
		return findAll(Specification.where(collectionVisibleTo(ctx)).and(CollectionSpecs.childOf(parentId)),
				CollectionSpecs.BY_NAME);
	}

	/**
	 * The direct parents of {@code childId} that exist for the session (hidden and invisible parents left out in normal
	 * mode).
	 */
	default List<EntryCollection> visibleParentsOf(SessionContext ctx, UUID childId) {
		return findAll(Specification.where(collectionVisibleTo(ctx)).and(CollectionSpecs.parentOf(childId)),
				CollectionSpecs.BY_NAME);
	}

	/**
	 * <b>For the removal rule only:</b> the direct parents of {@code childId} the session can reach
	 * ({@code VisibilitySpecs.collectionReachable}: in full mode all, in normal mode those reached from the top level
	 * through non-hidden collections), whether or not they still have a member it sees: when a collection is deleted
	 * for lack of members, the parents it filled vanish with it and must be checked next. Never returned to a client;
	 * only {@code CollectionService} calls it (ArchitectureTest, {@code LINK_ONLY_CALLERS}).
	 */
	default List<EntryCollection> reachableParentsOf(SessionContext ctx, UUID childId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<EntryCollection> reachable = (root, query, cb) -> VisibilitySpecs.collectionReachable(ctx, root,
				query, cb);
		return findAll(Specification.where(reachable).and(CollectionSpecs.parentOf(childId)), CollectionSpecs.BY_NAME);
	}

	/**
	 * <b>For the removal rule only:</b> the collections the session can reach ({@code VisibilitySpecs.collectionReachable})
	 * that directly hold an entry in the trash the session sees: {@code entryId}, or any when it is null. Read before a
	 * permanent delete or Empty trash takes those memberships away (by the cascade), so the removal rule can check them
	 * afterwards; a collection normal mode can't reach is never one of them, so normal mode never deletes it. Never
	 * returned to a client; only {@code CollectionService} calls it (ArchitectureTest, {@code LINK_ONLY_CALLERS}).
	 */
	default List<EntryCollection> reachableHoldersOfTrashed(SessionContext ctx, UUID entryId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<EntryCollection> reachable = (root, query, cb) -> VisibilitySpecs.collectionReachable(ctx, root,
				query, cb);
		return findAll(Specification.where(reachable).and(CollectionSpecs.holdsTrashedEntry(ctx, entryId)),
				CollectionSpecs.BY_NAME);
	}

	/**
	 * The collections that exist for the session and directly hold the entry, when it is a live entry the session sees
	 * (the entry page's Collections tab); none for a trashed entry or, in normal mode, a hidden one.
	 */
	default List<EntryCollection> collectionsOfEntry(SessionContext ctx, UUID entryId) {
		return findAll(Specification.where(collectionVisibleTo(ctx)).and(CollectionSpecs.holdsLiveEntry(ctx, entryId)),
				CollectionSpecs.BY_NAME);
	}

	/**
	 * Whether {@code collection} holds something the session can't see (the delete rule: a normal-mode delete of such a
	 * collection strips and hides it instead): in normal mode a hidden member entry (live or trashed), a hidden child,
	 * or a parent the session can't reach ({@code VisibilitySpecs.collectionReachable}: hidden, or reached only through
	 * hidden collections); in full mode never. The caller got {@code collection} through a {@code ctx} method.
	 */
	default boolean hasContentHiddenFrom(SessionContext ctx, EntryCollection collection) {
		Specification<EntryCollection> hidden = collectionContentHiddenFrom(ctx);
		return exists(Specification.where(hidden).and(CollectionSpecs.hasId(collection.getId())));
	}

	/**
	 * <b>For the loop check only:</b> whether {@code from} reaches {@code to} through child links (itself included, so
	 * {@code reaches(ctx, c, c)} is true for every collection), on the <i>full</i> graph in both modes, hidden
	 * collections on the way included. Adding child C to parent P is refused when {@code reaches(ctx, C, P)}: the
	 * database must never hold a loop, so normal mode can't be given its own answer (plan.md → Feature 3, residual risk
	 * 10). The answer is turned into the refusal and never returned as data; only {@code CollectionService} calls it
	 * (ArchitectureTest, {@code LINK_ONLY_CALLERS}). {@code ctx} is only null-checked.
	 */
	default boolean reaches(SessionContext ctx, UUID from, UUID to) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return exists(Specification.where(CollectionSpecs.hasId(from)).and(CollectionSpecs.reaches(to)));
	}

	/**
	 * Deletes {@code collection} (got through a {@code ctx} method, so {@code ctx} is only null-checked): its
	 * memberships, its links to parents and children and its reach rows go by the cascade. Only
	 * {@code CollectionService} decides when (the delete rules of plan.md → Feature 20, "Deleting").
	 */
	default void remove(SessionContext ctx, EntryCollection collection) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		delete(collection);
	}

}
