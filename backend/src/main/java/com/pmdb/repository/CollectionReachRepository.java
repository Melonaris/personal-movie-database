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
 * {@code CollectionService} and {@code ImportService} call them, and {@code TrashService} takes {@link #lock()} for a
 * restore (ArchitectureTest, {@code MAINTENANCE_CALLERS}).
 */
public interface CollectionReachRepository extends Repository<CollectionReach, CollectionReach.Key> {

	/** The key of the transaction-level advisory lock every collection write takes ({@link #lock()}). */
	long LOCK_KEY = 20_281_127L;

	/**
	 * <b>Maintenance statement:</b> takes the collections' advisory lock ({@code pg_advisory_xact_lock}) for the rest of
	 * the caller's transaction, so collection writes run one after the other: two concurrent link requests can't each
	 * pass the loop check and together build a loop, and two rebuilds never interleave. The first statement of every
	 * collection write (under READ COMMITTED every later statement then sees what the previous writer committed), and
	 * of a restore from the trash (step 28.15), which brings memberships back; released by the commit or rollback. Always answers 1: the call returns once the lock is taken.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Query(nativeQuery = true, value = "SELECT count(*) FROM pg_advisory_xact_lock(" + LOCK_KEY + ")")
	long lock();

	/**
	 * <b>Maintenance write</b>, the second documented native statement after {@code EntryRepository.similarTitles} (but
	 * no filtering read, no parameters, no result): brings {@code collection_reach} in line with the links in one
	 * {@code WITH RECURSIVE} statement. Every pair (ancestor, descendant) reachable through child links, (c, c) included
	 * for every collection. Rows no longer reachable are deleted and the new ones inserted in the same statement (the
	 * delete and the insert touch disjoint rows), so afterwards the table equals the recomputation. {@code UNION} keeps
	 * the recursion finite even on a graph with a loop. No path flag: hidden and normal collections are never linked
	 * (plan.md → Feature 20, decision 4), so a normal collection only reaches normal ones.
	 * <p>
	 * Runs in the caller's transaction (mandatory), after the pending link changes are flushed. Only
	 * {@code CollectionService} (after every change of links and deletes, under {@link #lock()}) and
	 * {@code ImportService} (once after an import) call it (ArchitectureTest).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true)
	@Query(nativeQuery = true, value = """
			WITH RECURSIVE reach (ancestor_id, descendant_id) AS (
			        SELECT c.id, c.id
			        FROM collection c
			    UNION
			        SELECT r.ancestor_id, l.child_id
			        FROM reach r
			        JOIN collection_child l ON l.parent_id = r.descendant_id
			),
			gone AS (
			    DELETE FROM collection_reach r
			    WHERE NOT EXISTS (SELECT 1 FROM reach n
			                      WHERE n.ancestor_id = r.ancestor_id AND n.descendant_id = r.descendant_id)
			)
			INSERT INTO collection_reach (ancestor_id, descendant_id)
			SELECT ancestor_id, descendant_id FROM reach
			ON CONFLICT (ancestor_id, descendant_id) DO NOTHING
			""")
	void rebuild();

}
