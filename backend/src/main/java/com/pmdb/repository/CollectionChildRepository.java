package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.criteria.Join;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The sub-collection links (step 28, plan.md → Feature 20). Guarded: a link names collections normal mode may not see,
 * so outside this package it is only written ({@code save}, {@code flush}) or read and removed through methods that
 * take a {@link SessionContext} (ArchitectureTest). A deleted collection takes its links with it
 * ({@code ON DELETE CASCADE}).
 * <p>
 * The methods take collections the caller got through a {@code ctx} method of {@code CollectionRepository} (the
 * {@code remove(ctx, x)} pattern), so a link between two collections the session sees is no secret. A link only ever
 * joins two collections of the same hidden flag (the table's foreign keys; new links come from
 * {@code CollectionChild.between}).
 */
public interface CollectionChildRepository
		extends JpaRepository<CollectionChild, CollectionChild.Key>, JpaSpecificationExecutor<CollectionChild> {

	/** The parent's name ignoring case, then its id (the order of a collection's parents). */
	Sort BY_PARENT_NAME = Sort.by(Sort.Order.asc("parent.name").ignoreCase(), Sort.Order.asc("parentId"));

	/**
	 * Every link whose parent and child both exist for the session ({@link VisibilitySpecs#collectionExists} on both
	 * ends), by the parent's name: the export's parents (step 28, file version 9). A parent of an existing collection
	 * always exists itself, so for an existing child these are all its links to parents; a link to a child that doesn't
	 * exist for the session (in normal mode every hidden one) is left out.
	 */
	default List<CollectionChild> findAllVisible(SessionContext ctx) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<CollectionChild> bothExist = (root, query, cb) -> {
			Join<CollectionChild, EntryCollection> parent = root.join("parent");
			Join<CollectionChild, EntryCollection> child = root.join("child");
			return cb.and(VisibilitySpecs.collectionExists(ctx, parent, query, cb),
					VisibilitySpecs.collectionExists(ctx, child, query, cb));
		};
		return findAll(bothExist, BY_PARENT_NAME);
	}

	/** Whether {@code child} is a direct sub-collection of {@code parent} (both got through a {@code ctx} method). */
	default boolean linked(SessionContext ctx, EntryCollection parent, EntryCollection child) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		return existsById(new CollectionChild.Key(parent.getId(), child.getId()));
	}

	/** Removes the link {@code parent} → {@code child} if there is one (both got through a {@code ctx} method). */
	default void unlink(SessionContext ctx, EntryCollection parent, EntryCollection child) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		findById(new CollectionChild.Key(parent.getId(), child.getId())).ifPresent(this::delete);
	}

}
