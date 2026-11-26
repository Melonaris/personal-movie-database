package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ranking's pool (step 23.2, plan.md → Feature 14 "Decisions", "The pool"):
 * {@link EntryRepository#findEligibleForRanking} / {@link EntryRepository#countEligibleForRanking}. An entry takes part
 * when it is live, visible to the session and has watch history (a watch event, or a watchthrough of any status); the
 * {@code status} field plays no part. Other test classes may have committed entries to the shared database, so the
 * assertions look at this test's entries only and count relative to the start. Every test rolls back.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class EligibleEntriesTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntryRepository entries;

	UUID movieWatched;

	UUID movieWatchedTwice;

	UUID movieWithoutEvent;

	UUID movieOnWatchlistWithEvent;

	UUID seriesInProgress;

	UUID seriesFinished;

	UUID seriesAbandoned;

	UUID seriesWithoutWatchthrough;

	UUID trashedWithEvent;

	UUID hiddenWithEvent;

	UUID hiddenTrashedWithEvent;

	long normalBefore;

	long fullBefore;

	@BeforeEach
	void seed() {
		normalBefore = entries.countEligibleForRanking(SessionContext.NORMAL);
		fullBefore = entries.countEligibleForRanking(SessionContext.FULL);

		movieWatched = entry("MOVIE", "WATCHED", false, false);
		event(movieWatched);
		movieWatchedTwice = entry("MOVIE", "WATCHED", false, false);
		event(movieWatchedTwice);
		event(movieWatchedTwice);
		movieWithoutEvent = entry("MOVIE", "WATCHED", false, false); // status alone
		movieOnWatchlistWithEvent = entry("MOVIE", "WANT_TO_WATCH", false, false); // a log with any status
		event(movieOnWatchlistWithEvent);

		seriesInProgress = entry("SERIES", "WATCHED", false, false);
		watchthrough(seriesInProgress, "IN_PROGRESS");
		seriesFinished = entry("SERIES", "WATCHED", false, false);
		watchthrough(seriesFinished, "FINISHED");
		watchthrough(seriesFinished, "FINISHED");
		seriesAbandoned = entry("SERIES", null, false, false);
		watchthrough(seriesAbandoned, "ABANDONED");
		seriesWithoutWatchthrough = entry("SERIES", "WATCHED", false, false); // status alone

		trashedWithEvent = entry("MOVIE", "WATCHED", false, true);
		event(trashedWithEvent);
		hiddenWithEvent = entry("MOVIE", "WATCHED", true, false);
		event(hiddenWithEvent);
		hiddenTrashedWithEvent = entry("SERIES", "WATCHED", true, true);
		watchthrough(hiddenTrashedWithEvent, "FINISHED");
	}

	private Set<UUID> mine() {
		return Set.of(movieWatched, movieWatchedTwice, movieWithoutEvent, movieOnWatchlistWithEvent, seriesInProgress,
				seriesFinished, seriesAbandoned, seriesWithoutWatchthrough, trashedWithEvent, hiddenWithEvent,
				hiddenTrashedWithEvent);
	}

	private List<UUID> eligible(SessionContext ctx) {
		return entries.findEligibleForRanking(ctx).stream().map(Entry::getId).filter(mine()::contains).toList();
	}

	@Test
	void normalModeGetsTheLiveVisibleEntriesWithWatchHistory() {
		assertThat(eligible(SessionContext.NORMAL)).containsExactlyInAnyOrder(movieWatched, movieWatchedTwice,
				movieOnWatchlistWithEvent, seriesInProgress, seriesFinished, seriesAbandoned);
		assertThat(entries.countEligibleForRanking(SessionContext.NORMAL) - normalBefore).isEqualTo(6);
	}

	@Test
	void fullModeAlsoGetsTheHiddenOne() {
		assertThat(eligible(SessionContext.FULL)).containsExactlyInAnyOrder(movieWatched, movieWatchedTwice,
				movieOnWatchlistWithEvent, seriesInProgress, seriesFinished, seriesAbandoned, hiddenWithEvent);
		assertThat(entries.countEligibleForRanking(SessionContext.FULL) - fullBefore).isEqualTo(7);
	}

	@Test
	void theCountMatchesTheListAndEachEntryIsListedOnce() {
		for (SessionContext ctx : List.of(SessionContext.NORMAL, SessionContext.FULL)) {
			List<UUID> all = entries.findEligibleForRanking(ctx).stream().map(Entry::getId).toList();
			assertThat(all).as("no duplicates for several logs").doesNotHaveDuplicates();
			assertThat(entries.countEligibleForRanking(ctx)).isEqualTo(all.size());
			// Postgres orders uuids by their bytes, which is the order of their lowercase text (not UUID.compareTo)
			assertThat(all).as("by id").isSortedAccordingTo(java.util.Comparator.comparing(UUID::toString));
		}
	}

	@Test
	void theStatusFieldPlaysNoPart() {
		List<UUID> normal = eligible(SessionContext.NORMAL);
		assertThat(normal).doesNotContain(movieWithoutEvent, seriesWithoutWatchthrough).contains(movieOnWatchlistWithEvent,
				seriesAbandoned);
	}

	@Test
	void anEntryLeavesWithItsLastLogAndKeepsItsRankingValues() {
		jdbc.update("update entry set rank_rating = 1700, rank_rd = 120, rank_rounds = 8 where id = ?", movieWatched);
		jdbc.update("delete from watch_event where entry_id = ?", movieWatched);
		assertThat(eligible(SessionContext.FULL)).doesNotContain(movieWatched);

		event(movieWatched);
		Entry back = entries.findEligibleForRanking(SessionContext.NORMAL)
			.stream()
			.filter(e -> e.getId().equals(movieWatched))
			.findFirst()
			.orElseThrow();
		assertThat(back.getRankRating()).isEqualTo(1700);
		assertThat(back.getRankRd()).isEqualTo(120);
		assertThat(back.getRankRounds()).isEqualTo(8);
	}

	@Test
	void aTrashedEntryIsOutInBothModesUntilRestored() {
		assertThat(eligible(SessionContext.FULL)).doesNotContain(trashedWithEvent, hiddenTrashedWithEvent);
		jdbc.update("update entry set deleted_at = null where id = ?", trashedWithEvent);
		assertThat(eligible(SessionContext.NORMAL)).contains(trashedWithEvent);
	}

	private UUID entry(String type, String status, boolean hidden, boolean trashed) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, status, hidden, deleted_at)"
				+ " values (?, ?, ?, ?, ?, case when ? then now() end)", id, type, "Ranked " + id, status, hidden,
				trashed);
		return id;
	}

	private void event(UUID entry) {
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				entry);
	}

	private void watchthrough(UUID entry, String status) {
		jdbc.update("insert into watchthrough (id, entry_id, started_on, finished_on, status)"
				+ " values (?, ?, '2000-01-01', case when ? = 'IN_PROGRESS' then null else date '2000-02-01' end, ?)",
				UUID.randomUUID(), entry, status, status);
	}

}
