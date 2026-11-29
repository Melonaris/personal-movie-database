package com.pmdb.repository;

import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.RoundEntry;
import com.pmdb.repository.spec.RoundSpecs;
import java.util.List;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * The rows of submitted ranking rounds (step 23, plan.md → Feature 14). Guarded like the watch data: a round names
 * entries, hidden ones included, so outside this package it is only written ({@code save}, {@code flush}) or read
 * through methods that take a {@link SessionContext} (ArchitectureTest). A permanently deleted entry takes its rows
 * with it ({@code ON DELETE CASCADE}); {@code RankingService} then rebuilds the ranking from the rounds left through
 * {@link RankingMaintenanceRepository} (step 32).
 */
public interface RoundEntryRepository
		extends JpaRepository<RoundEntry, RoundEntry.Key>, JpaSpecificationExecutor<RoundEntry> {

	/**
	 * The rows of every round the session's export carries (step 23.6; step 32, {@link RoundSpecs#exportableRounds}):
	 * whole rounds of live entries the session may see, never partial; 5 rows in normal mode, 2 to 5 in full mode.
	 * Oldest round first (by {@code submitted_at}, then round id), each round's rows by place, then entry id.
	 */
	default List<RoundEntry> findExportableRounds(SessionContext ctx) {
		return findAll(RoundSpecs.exportableRounds(ctx), Sort.by("submittedAt", "roundId", "place", "entryId"));
	}

}
