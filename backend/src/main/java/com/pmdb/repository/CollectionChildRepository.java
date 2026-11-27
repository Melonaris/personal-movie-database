package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.EntryCollection;
import com.pmdb.repository.spec.VisibilitySpecs;
import jakarta.persistence.criteria.Join;
import java.util.Objects;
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
 * {@code remove(ctx, x)} pattern), so a link between two collections the session sees is no secret; the strip of a
 * normal-mode delete removes only the links the session sees and keeps the others.
 */
public interface CollectionChildRepository
		extends JpaRepository<CollectionChild, CollectionChild.Key>, JpaSpecificationExecutor<CollectionChild> {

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

	/**
	 * The strip of a normal-mode delete, upward: removes the links from the parents of {@code child} the session can
	 * reach ({@link VisibilitySpecs#collectionReachable}: the ones that exist for it, and those that vanish with
	 * {@code child} for lack of members); the links from hidden and invisible parents stay.
	 */
	default void unlinkFromVisibleParents(SessionContext ctx, EntryCollection child) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<CollectionChild> visibleParent = (root, query, cb) -> {
			Join<CollectionChild, EntryCollection> parent = root.join("parent");
			return cb.and(cb.equal(root.get("childId"), child.getId()),
					VisibilitySpecs.collectionReachable(ctx, parent, query, cb));
		};
		deleteAll(findAll(visibleParent));
	}

	/**
	 * The strip of a normal-mode delete, downward: removes the links from {@code parent} to its children that are not
	 * hidden; the links to hidden children stay (plan.md → Feature 20, "Deleting").
	 */
	default void unlinkChildrenNotHidden(SessionContext ctx, EntryCollection parent) {
		Objects.requireNonNull(ctx, "SessionContext is required");
		Specification<CollectionChild> notHiddenChild = (root, query, cb) -> {
			Join<CollectionChild, EntryCollection> child = root.join("child");
			return cb.and(cb.equal(root.get("parentId"), parent.getId()), cb.isFalse(child.get("hidden")));
		};
		deleteAll(findAll(notHiddenChild));
	}

}
