package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.EntryScore;
import com.pmdb.model.PlacedRound;
import com.pmdb.model.RankingScores;
import com.pmdb.model.RankingState;
import com.pmdb.model.RankingStatus;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.repository.EntryRepository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link RankingService} on the session's pool (step 23.3, plan.md → Feature 14 "Picking and updating"; spec 15.2,
 * 15.3), with hidden data seeded: normal mode never picks a hidden entry, its build-up check and its scores ignore
 * hidden entries; full mode sees them. Every test starts from an empty library (deleted inside the test's transaction,
 * which rolls back).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class RankingServiceTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntryRepository entries;

	@Autowired
	RankingService ranking;

	@BeforeEach
	void emptyLibrary() {
		jdbc.update("delete from entry");
	}

	private UUID eligible(boolean hidden, double rating, double rd, int rounds) {
		UUID id = entry(hidden, false, rating, rd, rounds);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				id);
		return id;
	}

	private UUID entry(boolean hidden, boolean trashed, double rating, double rd, int rounds) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden, deleted_at, rank_rating, rank_rd, rank_rounds)"
				+ " values (?, 'MOVIE', ?, ?, case when ? then now() end, ?, ?, ?)", id, "Ranked " + id, hidden, trashed,
				rating, rd, rounds);
		return id;
	}

	private List<UUID> visibleNew(int count) {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			ids.add(eligible(false, 1500, 500, 0));
		}
		return ids;
	}

	private static List<UUID> ids(List<Entry> round) {
		return round.stream().map(Entry::getId).toList();
	}

	@Test
	void noRoundBelowFiveEligibleEntries() {
		visibleNew(4);
		eligible(true, 1500, 500, 0);
		entry(false, false, 1500, 500, 0); // no watch history
		UUID trashed = entry(false, true, 1500, 500, 0);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				trashed);

		assertThat(ranking.pickRound(SessionContext.NORMAL, null)).isEmpty();
		assertThat(ranking.status(SessionContext.NORMAL)).isEqualTo(new RankingStatus(false, false, 4));
		// full mode also has the hidden entry: 5 eligible
		assertThat(ranking.pickRound(SessionContext.FULL, null)).get().asList().hasSize(5);
		assertThat(ranking.status(SessionContext.FULL)).isEqualTo(new RankingStatus(true, true, 5));
	}

	@Test
	void normalModeNeverPicksAHiddenEntryEvenWhenAskedToIncludeIt() {
		List<UUID> visible = visibleNew(5);
		UUID hidden = eligible(true, 1500, 500, 0);
		for (int i = 0; i < 30; i++) {
			assertThat(ids(ranking.pickRound(SessionContext.NORMAL, null).orElseThrow()))
				.containsExactlyInAnyOrderElementsOf(visible);
			assertThat(ids(ranking.pickRound(SessionContext.NORMAL, hidden).orElseThrow()))
				.containsExactlyInAnyOrderElementsOf(visible);
		}
		assertThat(ids(ranking.pickRound(SessionContext.FULL, hidden).orElseThrow())).contains(hidden);
	}

	@Test
	void anIncludedEntryIsAlwaysInTheRound() {
		visibleNew(6);
		List<UUID> ranked = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			ranked.add(eligible(false, 1100 + 80 * i, 150, 4));
		}
		UUID include = ranked.get(9);
		for (int i = 0; i < 20; i++) {
			assertThat(ids(ranking.pickRound(SessionContext.NORMAL, include).orElseThrow())).contains(include)
				.doesNotHaveDuplicates()
				.hasSize(5);
		}
	}

	@Test
	void aHiddenEntryBelowSixRoundsDoesNotCauseLoginRoundsInNormalMode() {
		for (int i = 0; i < 5; i++) {
			eligible(false, 1300 + 100 * i, 80, 6);
		}
		eligible(true, 1500, 500, 0);
		assertThat(ranking.needsRounds(SessionContext.NORMAL)).isFalse();
		assertThat(ranking.status(SessionContext.NORMAL)).isEqualTo(new RankingStatus(false, true, 0));
		assertThat(ranking.needsRounds(SessionContext.FULL)).isTrue();
		assertThat(ranking.status(SessionContext.FULL)).isEqualTo(new RankingStatus(true, true, 1));
	}

	@Test
	void scoresCompareOnlyAgainstTheRankedEntriesTheSessionSees() {
		List<UUID> visible = new ArrayList<>();
		for (double rating : new double[] { 1900, 1700, 1500, 1300, 1100 }) {
			visible.add(eligible(false, rating, 100, 3));
		}
		UUID unranked = eligible(false, 1500, 500, 0);
		UUID hiddenStrong = eligible(true, 2300, 100, 3);
		UUID notEligible = entry(false, false, 2000, 100, 3); // lost its watch history: keeps its values, no score

		RankingScores normal = ranking.scores(SessionContext.NORMAL);
		assertThat(normal.ranked().keySet()).containsExactlyInAnyOrderElementsOf(visible);
		assertThat(normal.unranked()).containsExactly(unranked);
		assertThat(normal.isUnranked(unranked)).isTrue();
		assertThat(normal.scoreOf(unranked)).isNull();
		assertThat(normal.scoreOf(hiddenStrong)).isNull();
		assertThat(normal.scoreOf(notEligible)).isNull();
		// the spec's example (percentiles 0.907 / 0.720 / 0.5 / 0.280 / 0.093) on the default curve (median 6.5, spread
		// 0.8; plan.md → Feature 14 "Score")
		double[] expected = { 9.023059181907714, 7.883052359328939, 6.5, 4.884862469539156, 3.080590398050514 };
		for (int i = 0; i < visible.size(); i++) {
			EntryScore score = normal.scoreOf(visible.get(i));
			assertThat(score.score()).isCloseTo(expected[i], within(1e-9));
			assertThat(score.certainty()).isEqualTo(80);
			assertThat(score.low()).isLessThan(score.score());
			assertThat(score.high()).isGreaterThan(score.score());
		}

		// full mode compares against the hidden entry too, so the same entries score lower
		RankingScores full = ranking.scores(SessionContext.FULL);
		assertThat(full.ranked().keySet()).contains(hiddenStrong).doesNotContain(unranked, notEligible);
		assertThat(full.scoreOf(visible.get(0)).score()).isLessThan(normal.scoreOf(visible.get(0)).score());
	}

	@Test
	void applyingARoundUpdatesTheFiveEntriesAndTheyStayInThePool() {
		List<UUID> ids = visibleNew(5);
		List<Entry> round = ranking.pickRound(SessionContext.NORMAL, null).orElseThrow();
		Map<Entry, Integer> places = new LinkedHashMap<>();
		for (Entry entry : round) {
			places.put(entry, ids.indexOf(entry.getId()) + 1); // the order of creation, best first
		}
		ranking.applyRound(SessionContext.NORMAL, places);
		entries.flush();

		double[] expected = { 1957.4, 1728.7, 1500.0, 1271.3, 1042.6 };
		for (int i = 0; i < ids.size(); i++) {
			Map<String, Object> row = jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?",
					ids.get(i));
			assertThat((Double) row.get("rank_rating")).isCloseTo(expected[i], within(0.05));
			assertThat((Double) row.get("rank_rd")).isCloseTo(273.0, within(0.05));
			assertThat(row.get("rank_rounds")).isEqualTo(1);
		}
		assertThat(ranking.status(SessionContext.NORMAL)).isEqualTo(new RankingStatus(true, true, 0));
		assertThat(ranking.scores(SessionContext.NORMAL).ranked()).hasSize(5);
	}

	@Test
	void applyRefusesInvalidPlaces() {
		visibleNew(5);
		List<Entry> round = ranking.pickRound(SessionContext.NORMAL, null).orElseThrow();
		Map<Entry, Integer> places = new LinkedHashMap<>();
		round.forEach(entry -> places.put(entry, 2));
		assertThatThrownBy(() -> ranking.applyRound(SessionContext.NORMAL, places)).isInstanceOf(IllegalArgumentException.class);
		places.remove(round.getFirst());
		assertThatThrownBy(() -> ranking.applyRound(SessionContext.NORMAL, places)).isInstanceOf(IllegalArgumentException.class);
		assertThat(round).allMatch(entry -> entry.getRankRounds() == 0);
		assertThat(RankingService.validPlaces(List.of(1, 2, 2, 4, 5))).isTrue();
		assertThat(RankingService.validPlaces(List.of(1, 2, 2, 3, 4))).isFalse();
		// step 32: a stored round may be shorter (2 to 5 places); a submit still needs 5 (RankingApiTest, "four")
		assertThat(RankingService.validPlaces(List.of(1, 2, 2, 4))).isTrue();
		assertThat(RankingService.validPlaces(List.of(1, 2, 4, 5))).isFalse();
		assertThat(RankingService.validPlaces(List.of(1))).isFalse();
	}

	/**
	 * Step 32: the import's replay stores and replays rounds of 2 to 5 entries (each its own size's competition
	 * numbering, ties kept) with the same math as a submit, and refuses one entry or a gap.
	 */
	@Test
	void storeAndReplayTakesRoundsOfTwoToFiveEntries() {
		List<UUID> ids = visibleNew(5);
		List<Entry> five = ids.stream().map(id -> entries.findLive(SessionContext.NORMAL, id).orElseThrow()).toList();
		Instant t = Instant.parse("2026-11-01T10:00:00Z");
		List<PlacedRound> rounds = List.of(
				new PlacedRound(t, placed(five.subList(0, 2), 1, 2)),
				new PlacedRound(t.plusSeconds(1), placed(five.subList(1, 4), 1, 1, 3)),
				new PlacedRound(t.plusSeconds(2), placed(five.subList(0, 4), 1, 2, 2, 4)),
				new PlacedRound(t.plusSeconds(3), placed(five, 5, 4, 3, 2, 1)));
		ranking.storeAndReplay(SessionContext.NORMAL, rounds);

		assertThat(jdbc.queryForObject("select count(distinct round_id) from round_entry", Integer.class)).isEqualTo(4);
		assertThat(jdbc.queryForObject("select count(*) from round_entry", Integer.class)).isEqualTo(2 + 3 + 4 + 5);
		assertThat(jdbc.queryForList("select place from round_entry where submitted_at = ? order by place", Integer.class,
				Timestamp.from(t.plusSeconds(2)))).containsExactly(1, 2, 2, 4);
		// the same values as the math applied round by round
		List<RankingState> states = new ArrayList<>(ids.stream()
			.map(id -> new RankingState(id, 1500, 500, 0))
			.toList());
		int[][] members = { { 0, 1 }, { 1, 2, 3 }, { 0, 1, 2, 3 }, { 0, 1, 2, 3, 4 } };
		int[][] places = { { 1, 2 }, { 1, 1, 3 }, { 1, 2, 2, 4 }, { 5, 4, 3, 2, 1 } };
		for (int r = 0; r < members.length; r++) {
			List<RankingState> before = Arrays.stream(members[r]).mapToObj(states::get).toList();
			List<RankingState> after = RankingMath.update(before,
					Arrays.stream(places[r]).boxed().toList());
			for (int i = 0; i < members[r].length; i++) {
				states.set(members[r][i], after.get(i));
			}
		}
		for (int i = 0; i < 5; i++) {
			Map<String, Object> row = jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?",
					ids.get(i));
			assertThat((Double) row.get("rank_rating")).isCloseTo(states.get(i).rating(), within(1e-9));
			assertThat((Double) row.get("rank_rd")).isCloseTo(states.get(i).rd(), within(1e-9));
			assertThat(row.get("rank_rounds")).isEqualTo(states.get(i).rounds());
		}
		assertThat(states.stream().mapToInt(RankingState::rounds).toArray()).containsExactly(3, 4, 3, 3, 1);

		Entry first = five.getFirst();
		assertThatThrownBy(() -> ranking.storeAndReplay(SessionContext.NORMAL,
				List.of(new PlacedRound(t, placed(List.of(first), 1)))))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ranking.storeAndReplay(SessionContext.NORMAL,
				List.of(new PlacedRound(t, placed(five.subList(0, 4), 1, 2, 4, 5)))))
			.isInstanceOf(IllegalArgumentException.class);
	}

	private static Map<Entry, Integer> placed(List<Entry> round, int... places) {
		Map<Entry, Integer> result = new LinkedHashMap<>();
		for (int i = 0; i < round.size(); i++) {
			result.put(round.get(i), places[i]);
		}
		return result;
	}

}
