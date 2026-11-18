package com.pmdb.repository;

import static com.pmdb.repository.spec.VisibilitySpecs.savedSearchVisibleTo;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.SavedSearch;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Saved searches. Read only through the methods that take a {@link SessionContext}; they add
 * {@code VisibilitySpecs.savedSearchVisibleTo(ctx)}.
 */
public interface SavedSearchRepository extends JpaRepository<SavedSearch, UUID>, JpaSpecificationExecutor<SavedSearch> {

	/** The saved searches the session may see, by name (ignoring case), then oldest first. */
	default List<SavedSearch> findAllVisible(SessionContext ctx) {
		return findAll(Specification.where(savedSearchVisibleTo(ctx)),
				Sort.by(Sort.Order.asc("name").ignoreCase(), Sort.Order.asc("createdAt"), Sort.Order.asc("id")));
	}

	/** A saved search the session may see. */
	default Optional<SavedSearch> find(SessionContext ctx, UUID id) {
		return findOne(Specification.where(savedSearchVisibleTo(ctx))
			.and((root, query, cb) -> cb.equal(root.get("id"), id)));
	}

	/** Deletes a saved search the session may see; false if there is none. */
	default boolean deleteVisible(SessionContext ctx, UUID id) {
		Optional<SavedSearch> found = find(ctx, id);
		found.ifPresent(this::delete);
		return found.isPresent();
	}

}
