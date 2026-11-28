package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.collectionVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.spec.CollectionSpecs;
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
 * session sees (recursively), and in normal mode a hidden one, is simply not found, exactly like an unknown id. The
 * link-only methods ({@link #reaches}, {@link #parentsOf}, {@link #holdersOfTrashed}, {@link #isEmpty}) answer on the
 * whole graph for the service's rules and are never returned to a client. Every list is by name ignoring case, then id ({@link CollectionSpecs#BY_NAME}).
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
	 * The direct parents of {@code childId} that exist for the session; for a collection that exists for it, that is all
	 * of its parents (a parent reaches the same member and has the same hidden flag).
	 */
	default List<EntryCollection> visibleParentsOf(SessionContext ctx, UUID childId) {
		return findAll(Specification.where(collectionVisibleTo(ctx)).and(CollectionSpecs.parentOf(childId)),
				CollectionSpecs.BY_NAME);
	}

	/**
	 * <b>For the removal rule only:</b> all direct parents of {@code childId}, whatever the session sees: when a
	 * collection is deleted for being empty, its parents are checked next, in every mode (an empty collection is
	 * deleted whichever mode emptied it, plan.md → Feature 20, decision 5; a hidden collection's parents are hidden,
	 * a normal one's normal). Never returned to a client; only {@code CollectionService} calls it (ArchitectureTest,
	 * {@code LINK_ONLY_CALLERS}). {@code ctx} is only null-checked.
	 */
	default List<EntryCollection> parentsOf(SessionContext ctx, UUID childId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return findAll(CollectionSpecs.parentOf(childId), CollectionSpecs.BY_NAME);
	}

	/**
	 * <b>For the removal rule only:</b> every collection, whatever the session sees, that directly holds an entry in
	 * the trash the session sees ({@code ownerVisibleTo}): {@code entryId}, or any when it is null. Read before a
	 * permanent delete or Empty trash takes those memberships away (by the cascade), so the removal rule can check them
	 * afterwards; a hidden collection a normal-mode permanent delete empties is deleted too (plan.md → Feature 20,
	 * decision 5). Never returned to a client; only {@code CollectionService} calls it (ArchitectureTest,
	 * {@code LINK_ONLY_CALLERS}).
	 */
	default List<EntryCollection> holdersOfTrashed(SessionContext ctx, UUID entryId) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return findAll(CollectionSpecs.holdsTrashedEntry(ctx, entryId), CollectionSpecs.BY_NAME);
	}

	/**
	 * <b>For the removal rule only:</b> whether collection {@code id} is empty, whatever the session sees: no collection
	 * it reaches (itself included) holds a live entry, hidden or not. For a normal collection that is exactly "doesn't
	 * exist" in both modes; for a hidden one it is full mode's answer, so an empty collection is deleted whichever mode
	 * emptied it (plan.md → Feature 20, decision 5). Never returned to a client; only {@code CollectionService} calls it
	 * (ArchitectureTest, {@code LINK_ONLY_CALLERS}). {@code ctx} is only null-checked.
	 */
	default boolean isEmpty(SessionContext ctx, UUID id) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return !exists(Specification.where(collectionVisibleTo(SessionContext.FULL)).and(CollectionSpecs.hasId(id)));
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
	 * <b>For the loop check only:</b> whether {@code from} reaches {@code to} through child links (itself included, so
	 * {@code reaches(ctx, c, c)} is true for every collection), on the reach table. The service asks it only for two
	 * collections of the same hidden flag, and links never join a hidden and a normal collection, so in normal mode
	 * every path it follows runs through normal collections the session sees in full (residual risk 10 is closed). The
	 * answer is turned into the refusal and never returned as data; only {@code CollectionService} calls it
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
