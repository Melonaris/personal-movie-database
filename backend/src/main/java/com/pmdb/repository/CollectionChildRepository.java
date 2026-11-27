package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.CollectionChild;
import com.pmdb.model.entity.EntryCollection;
import java.util.Objects;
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
