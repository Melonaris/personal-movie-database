package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.controller.TestData;
import com.pmdb.exception.NotFoundException;
import com.pmdb.model.RankingState;
import com.pmdb.model.SessionContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Step 32 (plan.md → Feature 14 "Permanent delete and the rounds"): after a permanent delete (one entry, or Empty
 * trash) the ranking is rebuilt from the rounds left. Rounds left with one row are deleted, the places of shortened
 * rounds are renumbered (ties kept), and every entry's values equal a replay from scratch of the remaining rounds in
 * {@code submitted_at} order; entries without rounds are unranked. Global: trashed, hidden and not eligible entries
 * keep their rounds and are rebuilt too, also when normal mode deletes. Only the {@code rank_*} columns change. Rounds
 * a database holds from before step 32 (gaps, a single row) are cleaned by the same rebuild.
 * <p>
 * The rounds are inserted directly (with made-up stored ratings, which the rebuild must replace); the expected values
 * come from {@link RankingMath#update} applied to the expected rounds, independent of the service.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class RankingRebuildTest {

	/** The replay is the same math in the same order; rounding only. */
	static final double TOLERANCE = 1e-9;

	static final Instant T = Instant.parse("2026-11-01T10:00:00Z");

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TrashService trash;

	@BeforeEach
	void setUp() {
		TestData.wipe(jdbc);
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Helpers
	// -----------------------------------------------------------------------------------------------------------------

	/** An entry with made-up stored ranking values (rebuilt by the test's delete); {@code watched} adds a watch event. */
	private UUID entry(String title, boolean hidden, boolean trashed, boolean watched) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden, deleted_at, rank_rating, rank_rd, rank_rounds,"
				+ " updated_at) values (?, 'MOVIE', ?, ?, case when ? then now() end, 1234.5, 321.0, 9,"
				+ " '2020-01-01T00:00:00Z')", id, title, hidden, trashed);
		if (watched) {
			jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')",
					UUID.randomUUID(), id);
		}
		return id;
	}

	private UUID round(int minute, Object... entryPlace) {
		UUID round = UUID.randomUUID();
		for (int i = 0; i < entryPlace.length; i += 2) {
			jdbc.update("insert into round_entry (round_id, entry_id, place, submitted_at) values (?, ?, ?, ?)", round,
					entryPlace[i], entryPlace[i + 1], Timestamp.from(T.plusSeconds(60L * minute)));
		}
		return round;
	}

	/** One expected round after the rebuild: entry, place, entry, place, ... */
	private static List<Object> expect(Object... entryPlace) {
		return List.of(entryPlace);
	}

	/** The values a replay from the starting values of these rounds, in this order, gives. */
	private static Map<UUID, RankingState> replay(List<List<Object>> rounds) {
		Map<UUID, RankingState> states = new HashMap<>();
		for (List<Object> round : rounds) {
			List<RankingState> before = new ArrayList<>();
			List<Integer> places = new ArrayList<>();
			for (int i = 0; i < round.size(); i += 2) {
				UUID id = (UUID) round.get(i);
				before.add(states.getOrDefault(id, new RankingState(id, 1500, 500, 0)));
				places.add((Integer) round.get(i + 1));
			}
			RankingMath.update(before, places).forEach(state -> states.put(state.id(), state));
		}
		return states;
	}

	/** Every entry in the database has the replayed values, or the starting values if no round names it. */
	private void assertRatings(Map<UUID, RankingState> expected) {
		jdbc.query("select id, title, rank_rating, rank_rd, rank_rounds from entry", rs -> {
			UUID id = rs.getObject(1, UUID.class);
			RankingState want = expected.getOrDefault(id, new RankingState(id, 1500, 500, 0));
			assertThat(rs.getDouble(3)).as(rs.getString(2) + " rating").isCloseTo(want.rating(), within(TOLERANCE));
			assertThat(rs.getDouble(4)).as(rs.getString(2) + " rd").isCloseTo(want.rd(), within(TOLERANCE));
			assertThat(rs.getInt(5)).as(rs.getString(2) + " rounds").isEqualTo(want.rounds());
		});
	}

	/** The places of a round by entry. */
	private Map<UUID, Integer> places(UUID round) {
		Map<UUID, Integer> result = new LinkedHashMap<>();
		jdbc.query("select entry_id, place from round_entry where round_id = ? order by place, entry_id",
				rs -> {
					result.put(rs.getObject(1, UUID.class), rs.getInt(2));
				}, round);
		return result;
	}

	private int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}

	private void assertNoUpdatedAtMoved() {
		assertThat(count("select count(*) from entry where updated_at <> '2020-01-01T00:00:00Z'"))
			.as("ranking is not an edit")
			.isZero();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Tests
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * One permanent delete: the deleted entry's rows leave its rounds (shortened to 4, 4 and 4 rows, renumbered with
	 * ties kept), a round left with one row is deleted (its other entry becomes unranked), the legacy rounds (a single
	 * row, a gap) are cleaned, an entry without rounds but with old values is reset, and every entry, hidden, trashed
	 * and not eligible ones included, ends with the values of a replay from scratch.
	 */
	@Test
	void aPermanentDeleteRebuildsEveryRatingFromTheRoundsLeft() {
		UUID a = entry("A", false, false, true);
		UUID b = entry("B", false, false, true);
		UUID c = entry("C", false, false, true);
		UUID d = entry("D", false, false, true);
		UUID e = entry("E", false, false, true);
		UUID hidden = entry("Hidden", true, false, true);
		UUID trashed = entry("Trashed, kept", false, true, true);
		UUID notEligible = entry("No watch history", false, false, false);
		UUID lonely = entry("Only with the deleted one", false, false, true);
		UUID stale = entry("No rounds, old values", false, false, true);
		UUID deleted = entry("Deleted", false, true, true);

		UUID full = round(0, a, 1, b, 2, c, 3, d, 4, e, 5);
		UUID tie = round(1, a, 1, b, 2, c, 2, d, 4, deleted, 5);
		UUID gapAtTop = round(2, deleted, 1, b, 2, c, 3, d, 4, e, 5);
		UUID mixed = round(3, hidden, 1, deleted, 1, trashed, 3, a, 4, notEligible, 4);
		UUID pair = round(4, deleted, 1, lonely, 2);
		UUID legacySingle = round(5, e, 3);
		UUID legacyGap = round(6, c, 1, d, 3, hidden, 5);
		// step 30's shorts: the deleted entry's go with it (cascade), the kept trashed entry's stay
		jdbc.update("insert into entry_short (id, entry_id, video_key, position) values (?, ?, 'xizCjjwdhIw', 0)",
				UUID.randomUUID(), deleted);
		jdbc.update("insert into entry_short (id, entry_id, video_key, position) values (?, ?, 'auQMz7wBCM0', 0)",
				UUID.randomUUID(), trashed);

		trash.deletePermanently(SessionContext.FULL, deleted);

		assertThat(count("select count(*) from entry where id = '" + deleted + "'")).isZero();
		assertThat(count("select count(*) from entry_short where entry_id = '" + deleted + "'")).isZero();
		assertThat(count("select count(*) from entry_short where entry_id = '" + trashed + "'")).isEqualTo(1);
		assertThat(places(full)).containsEntry(a, 1).containsEntry(b, 2).containsEntry(c, 3).containsEntry(d, 4)
			.containsEntry(e, 5)
			.hasSize(5);
		assertThat(places(tie)).containsEntry(a, 1).containsEntry(b, 2).containsEntry(c, 2).containsEntry(d, 4)
			.hasSize(4);
		assertThat(places(gapAtTop)).containsEntry(b, 1).containsEntry(c, 2).containsEntry(d, 3).containsEntry(e, 4)
			.hasSize(4);
		assertThat(places(mixed)).containsEntry(hidden, 1).containsEntry(trashed, 2).containsEntry(a, 3)
			.containsEntry(notEligible, 3)
			.hasSize(4);
		assertThat(places(pair)).as("one row left: no round").isEmpty();
		assertThat(places(legacySingle)).as("a legacy single row").isEmpty();
		assertThat(places(legacyGap)).containsEntry(c, 1).containsEntry(d, 2).containsEntry(hidden, 3).hasSize(3);
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(5);
		assertThat(count("select count(*) from round_entry")).isEqualTo(5 + 4 + 4 + 4 + 3);

		Map<UUID, RankingState> expected = replay(List.of(expect(a, 1, b, 2, c, 3, d, 4, e, 5),
				expect(a, 1, b, 2, c, 2, d, 4), expect(b, 1, c, 2, d, 3, e, 4),
				expect(hidden, 1, trashed, 2, a, 3, notEligible, 3), expect(c, 1, d, 2, hidden, 3)));
		assertRatings(expected);
		assertThat(expected).doesNotContainKeys(lonely, stale);
		assertThat(expected.get(a).rounds()).isEqualTo(3);
		assertThat(expected.get(hidden).rounds()).isEqualTo(2);
		assertThat(expected.get(trashed).rounds()).as("a trashed entry keeps its rounds").isEqualTo(1);
		assertNoUpdatedAtMoved();
	}

	/**
	 * Empty trash (normal mode): every visible trashed entry goes in one transaction and the ranking is rebuilt once
	 * from what is left. A round that keeps only one entry is deleted; the hidden trashed entry stays in the trash
	 * with its rounds (normal mode can't empty it) and is rebuilt like every other entry.
	 */
	@Test
	void emptyTrashRebuildsOnceFromTheRoundsLeftAlsoInNormalMode() {
		UUID a = entry("A", false, false, true);
		UUID b = entry("B", false, false, true);
		UUID c = entry("C", false, false, true);
		UUID d = entry("D", false, false, true);
		UUID live = entry("Live", false, false, true);
		UUID hiddenTrashed = entry("Hidden in the trash", true, true, true);
		UUID hiddenLive = entry("Hidden", true, false, true);
		List<UUID> gone = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			gone.add(entry("Gone " + i, false, true, true));
		}

		UUID allButOne = round(0, gone.get(0), 1, gone.get(1), 2, live, 3, gone.get(2), 4, gone.get(3), 5);
		UUID oneGone = round(1, gone.get(0), 1, a, 1, b, 3, c, 4, d, 5);
		UUID twoGone = round(2, hiddenTrashed, 1, a, 2, gone.get(1), 3, b, 3, gone.get(2), 5);
		UUID untouched = round(3, a, 5, b, 4, c, 3, d, 2, hiddenLive, 1);

		trash.empty(SessionContext.NORMAL);

		assertThat(count("select count(*) from entry where deleted_at is not null")).as("the hidden one stays")
			.isEqualTo(1);
		assertThat(places(allButOne)).isEmpty();
		assertThat(places(oneGone)).containsEntry(a, 1).containsEntry(b, 2).containsEntry(c, 3).containsEntry(d, 4)
			.hasSize(4);
		assertThat(places(twoGone)).containsEntry(hiddenTrashed, 1).containsEntry(a, 2).containsEntry(b, 3).hasSize(3);
		assertThat(places(untouched)).hasSize(5);
		assertThat(count("select count(distinct round_id) from round_entry")).isEqualTo(3);

		assertRatings(replay(List.of(expect(a, 1, b, 2, c, 3, d, 4), expect(hiddenTrashed, 1, a, 2, b, 3),
				expect(a, 5, b, 4, c, 3, d, 2, hiddenLive, 1))));
		assertThat(count("select rank_rounds from entry where id = '" + live + "'")).as("left without rounds: unranked")
			.isZero();
		assertNoUpdatedAtMoved();
	}

	/**
	 * Nothing deleted, nothing rebuilt: an empty trash and a refused delete (an id not in the trash, a hidden entry in
	 * normal mode) leave even a legacy round's gaps and the stored values as they are.
	 */
	@Test
	void withoutADeleteNothingIsRebuilt() {
		UUID a = entry("A", false, false, true);
		UUID b = entry("B", false, false, true);
		UUID hiddenTrashed = entry("Hidden in the trash", true, true, true);
		UUID legacyGap = round(0, a, 1, b, 3, hiddenTrashed, 4);

		trash.empty(SessionContext.NORMAL); // only the hidden entry is in the trash
		assertThatThrownBy(() -> trash.deletePermanently(SessionContext.NORMAL, hiddenTrashed))
			.isInstanceOf(NotFoundException.class);
		assertThatThrownBy(() -> trash.deletePermanently(SessionContext.FULL, a)).isInstanceOf(NotFoundException.class);

		assertThat(places(legacyGap)).containsEntry(a, 1).containsEntry(b, 3).containsEntry(hiddenTrashed, 4);
		assertThat(count("select count(*) from entry where rank_rating = 1234.5 and rank_rd = 321 and rank_rounds = 9"))
			.isEqualTo(3);
	}

}
