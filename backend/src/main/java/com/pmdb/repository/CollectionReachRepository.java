package com.pmdb.repository;

import com.pmdb.model.entity.CollectionReach;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The derived reach table {@code collection_reach} (step 28, plan.md → Feature 20, "Data model") and the other
 * maintenance statements of the collection graph. A plain {@link Repository} with no read methods at all: the table is
 * only read inside Criteria subqueries ({@code VisibilitySpecs.collectionVisibleTo}, {@code CollectionRepository.reaches}),
 * so this repository returns nothing a session could see and is unguarded (ArchitectureTest,
 * {@code UNGUARDED_REPOSITORIES}). Every method here is a maintenance statement in the caller's transaction: only
 * {@code CollectionService} and {@code ImportService} call them (ArchitectureTest, {@code MAINTENANCE_CALLERS}).
 */
public interface CollectionReachRepository extends Repository<CollectionReach, CollectionReach.Key> {

	/** The key of the transaction-level advisory lock every collection write takes ({@link #lock()}). */
	long LOCK_KEY = 20_281_127L;

	/**
	 * <b>Maintenance statement:</b> takes the collections' advisory lock ({@code pg_advisory_xact_lock}) for the rest of
	 * the caller's transaction, so collection writes run one after the other: two concurrent link requests can't each
	 * pass the loop check and together build a loop, and two rebuilds never interleave. The first statement of every
	 * collection write (under READ COMMITTED every later statement then sees what the previous writer committed);
	 * released by the commit or rollback. Always answers 1: the call returns once the lock is taken.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Query(nativeQuery = true, value = "SELECT count(*) FROM pg_advisory_xact_lock(" + LOCK_KEY + ")")
	long lock();

	/**
	 * <b>Maintenance write</b>, the second documented native statement after {@code EntryRepository.similarTitles} (but
	 * no filtering read, no parameters, no result): brings {@code collection_reach} in line with the links and hidden
	 * flags in one {@code WITH RECURSIVE} statement. Every pair (ancestor, descendant) reachable through child links,
	 * (c, c) included for every collection, with {@code visible_path} true when at least one path, both ends included,
	 * passes only collections that are not hidden. Rows no longer reachable are deleted and the others inserted or
	 * updated in the same statement (the delete and the upsert touch disjoint rows), so afterwards the table equals the
	 * recomputation. {@code UNION} keeps the recursion finite even on a graph with a loop.
	 * <p>
	 * Runs in the caller's transaction (mandatory), after the pending link and flag changes are flushed. Only
	 * {@code CollectionService} (after every change of links, hidden flags and deletes, under {@link #lock()}) and
	 * {@code ImportService} (once after an import) call it (ArchitectureTest).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true)
	@Query(nativeQuery = true, value = """
			WITH RECURSIVE path (ancestor_id, descendant_id, visible) AS (
			        SELECT c.id, c.id, NOT c.hidden
			        FROM collection c
			    UNION
			        SELECT p.ancestor_id, l.child_id, p.visible AND NOT c.hidden
			        FROM path p
			        JOIN collection_child l ON l.parent_id = p.descendant_id
			        JOIN collection c ON c.id = l.child_id
			),
			reach AS (
			    SELECT ancestor_id, descendant_id, bool_or(visible) AS visible_path
			    FROM path
			    GROUP BY ancestor_id, descendant_id
			),
			gone AS (
			    DELETE FROM collection_reach r
			    WHERE NOT EXISTS (SELECT 1 FROM reach n
			                      WHERE n.ancestor_id = r.ancestor_id AND n.descendant_id = r.descendant_id)
			)
			INSERT INTO collection_reach (ancestor_id, descendant_id, visible_path)
			SELECT ancestor_id, descendant_id, visible_path FROM reach
			ON CONFLICT (ancestor_id, descendant_id) DO UPDATE SET visible_path = EXCLUDED.visible_path
			WHERE collection_reach.visible_path <> EXCLUDED.visible_path
			""")
	void rebuild();

	/**
	 * <b>Maintenance write</b> of the top-level invariant (plan.md → Feature 20, "Top level": a collection without
	 * parents always has the flag): every collection without any parent link gets {@code top_level = true}, whichever
	 * session removed its last parent and whether that session sees the collection or not. {@code CollectionService}
	 * sets the flag itself on the collections it touches that the session sees (the rescue); this statement catches the
	 * rest (the children of a deleted collection the session can't see). Returns how many collections changed.
	 * <p>
	 * Flushes first and clears the persistence context afterwards (the update bypasses the loaded entities), so the
	 * caller runs it last and reads what it answers with afterwards.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			UPDATE collection c SET top_level = true
			WHERE NOT c.top_level
			  AND NOT EXISTS (SELECT 1 FROM collection_child l WHERE l.child_id = c.id)
			""")
	int markParentlessTopLevel();

}
