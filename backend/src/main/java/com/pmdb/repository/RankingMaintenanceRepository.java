package com.pmdb.repository;

import com.pmdb.model.entity.RoundEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ranking's maintenance statements (step 30, plan.md → Feature 14 "Permanent delete and the rounds"): its advisory
 * lock and the rebuild after a permanent delete. A <b>documented unfiltered exception</b> like
 * {@code CollectionReachRepository.rebuild} / {@code lock}: the ratings are one shared ranking over all entries (spec
 * 15.1), so the rebuild works on every round and every entry, trashed, hidden and not eligible ones included, whichever
 * mode deletes. Nothing here is ever returned to a session: only {@code RankingService} calls these methods
 * (ArchitectureTest, {@code RANKING_MAINTENANCE_ONLY_FROM_THE_RANKING}), and it answers nothing from them. Unguarded
 * for that reason ({@code UNGUARDED_REPOSITORIES}).
 * <p>
 * Every method runs in the caller's transaction (mandatory). The writes are native bulk statements, so they flush the
 * persistence context before and clear it after: a later read sees the database, never a stale entity.
 */
public interface RankingMaintenanceRepository extends Repository<RoundEntry, RoundEntry.Key> {

	/** The key of the ranking's transaction-level advisory lock (the collections' is {@code 20_281_127}). */
	long LOCK_KEY = 20_301_128L;

	/**
	 * <b>Maintenance statement:</b> takes the ranking's advisory lock ({@code pg_advisory_xact_lock}) for the rest of
	 * the caller's transaction, so a permanent delete with its rebuild, a submit and an import's replay run one after
	 * the other and none overwrites another's ratings. Taken before a permanent delete, before a submit reads the pool
	 * and before an import stores its rounds; where the collections' lock is also taken, this one comes first. Released
	 * by the commit or rollback. Always answers 1: the call returns once the lock is taken.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Query(nativeQuery = true, value = "SELECT count(*) FROM pg_advisory_xact_lock(" + LOCK_KEY + ")")
	long lock();

	/**
	 * <b>Maintenance write:</b> deletes every round left with fewer than 2 rows (a permanent delete took the others; one
	 * entry alone is no duel). Also cleans such rounds that a database holds from before step 30.
	 *
	 * @return the rows deleted
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			DELETE FROM round_entry
			WHERE round_id IN (SELECT round_id FROM round_entry GROUP BY round_id HAVING count(*) < 2)
			""")
	int deleteRoundsBelowTwoRows();

	/**
	 * <b>Maintenance write:</b> renumbers every round's places to competition numbering over the rows it has
	 * ({@code rank()} by place), closing the gaps a permanent delete left: 1, 2, 4, 5 becomes 1, 2, 3, 4, and 1, 2, 2, 5
	 * becomes 1, 2, 2, 4 (ties stay ties). Writes only the rows whose place changes.
	 *
	 * @return the rows renumbered
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			UPDATE round_entry r
			SET place = n.place
			FROM (SELECT round_id, entry_id,
			             CAST(rank() OVER (PARTITION BY round_id ORDER BY place) AS smallint) AS place
			      FROM round_entry) n
			WHERE r.round_id = n.round_id AND r.entry_id = n.entry_id AND r.place <> n.place
			""")
	int renumberPlaces();

	/**
	 * Every stored row, for the replay: oldest round first ({@code submitted_at}, then round id), each round's rows by
	 * place, then entry id. Read after the statements above, which cleared the persistence context, so the rows are the
	 * database's. Never returned to a session.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Query("select r from RoundEntry r order by r.submittedAt, r.roundId, r.place, r.entryId")
	List<RoundEntry> allRowsInReplayOrder();

	/**
	 * <b>Maintenance write:</b> puts every entry that is in no stored round back to the starting values (1500, 500, 0
	 * rounds: unranked), trashed and hidden ones included; only the {@code rank_*} columns ({@code updated_at} never
	 * moves: ranking is not an edit) and only on rows that differ.
	 *
	 * @return the entries reset
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			UPDATE entry e
			SET rank_rating = 1500, rank_rd = 500, rank_rounds = 0
			WHERE (e.rank_rating <> 1500 OR e.rank_rd <> 500 OR e.rank_rounds <> 0)
			  AND NOT EXISTS (SELECT 1 FROM round_entry r WHERE r.entry_id = e.id)
			""")
	int resetEntriesWithoutRounds();

	/**
	 * <b>Maintenance write:</b> one entry's replayed values, whatever the entry (trashed, hidden, not eligible); only the
	 * {@code rank_*} columns, so {@code updated_at} never moves.
	 *
	 * @return 1, or 0 for an id that isn't an entry
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(nativeQuery = true, value = """
			UPDATE entry SET rank_rating = :rating, rank_rd = :rd, rank_rounds = :rounds WHERE id = :id
			""")
	int writeRanking(@Param("id") UUID id, @Param("rating") double rating, @Param("rd") double rd,
			@Param("rounds") int rounds);

}
