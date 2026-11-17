package com.pmdb.repository;

import static com.pmdb.repository.spec.EntrySpecs.hasId;
import static com.pmdb.repository.spec.EntrySpecs.inTrash;
import static com.pmdb.repository.spec.EntrySpecs.notDeleted;
import static com.pmdb.repository.spec.VisibilitySpecs.visibleTo;

import com.pmdb.model.entity.Entry;
import com.pmdb.security.SessionContext;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.DeleteSpecification;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * Entries. <b>Read and delete only through the methods that take a {@link SessionContext}</b>: they always add
 * {@code VisibilitySpecs.visibleTo(ctx)} and the trash condition, so hidden entries stay hidden in normal mode and
 * deleted ones stay in the trash. (The inherited {@code findById} / {@code findAll} have no hidden filter; the
 * ArchitectureTest forbids calling them outside this package.)
 */
public interface EntryRepository extends JpaRepository<Entry, UUID>, JpaSpecificationExecutor<Entry> {

	/** A live (not deleted) entry the session may see. A hidden entry in normal mode is reported like a missing one. */
	default Optional<Entry> findLive(SessionContext ctx, UUID id) {
		return findOne(Specification.where(visibleTo(ctx)).and(notDeleted()).and(hasId(id)));
	}

	/**
	 * One page of live entries the session may see that match {@code filter}. The page's total counts the same
	 * entries, so hidden ones are never counted in normal mode.
	 */
	default Page<Entry> findLive(SessionContext ctx, Specification<Entry> filter, Pageable pageable) {
		return findAll(Specification.where(visibleTo(ctx)).and(notDeleted()).and(filter), pageable);
	}

	/** An entry in the trash the session may see. */
	default Optional<Entry> findInTrash(SessionContext ctx, UUID id) {
		return findOne(Specification.where(visibleTo(ctx)).and(inTrash()).and(hasId(id)));
	}

	/** One page of the trash the session may see. */
	default Page<Entry> findTrash(SessionContext ctx, Pageable pageable) {
		return findAll(Specification.where(visibleTo(ctx)).and(inTrash()), pageable);
	}

	/**
	 * Permanently deletes one entry in the trash the session may see; watch events, watchthroughs, seasons, tag and
	 * genre links and unknown markers go with it ({@code ON DELETE CASCADE}). Returns whether a row was deleted.
	 */
	default boolean deletePermanently(SessionContext ctx, UUID id) {
		return delete(DeleteSpecification.where(visibleTo(ctx)).and(inTrash()).and(hasId(id))) > 0;
	}

	/** Permanently deletes everything in the trash the session may see; returns how many entries. */
	default long emptyTrash(SessionContext ctx) {
		return delete(DeleteSpecification.where(visibleTo(ctx)).and(inTrash()));
	}

}
