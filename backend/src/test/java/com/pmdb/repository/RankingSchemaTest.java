package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.entity.RoundEntry;
import com.pmdb.model.enums.EntryType;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.Savepoint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code V11__ranking.sql} (step 23.2, plan.md → Feature 14, "Data model"): the {@code rank_*} columns and the entity
 * fields, the {@code round_entry} constraints and cascade, the {@code round_duel} view and the {@link RoundEntry}
 * mapping. Every test rolls back.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class RankingSchemaTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	EntityManager em;

	@Autowired
	RoundEntryRepository rounds;

	@Autowired
	EntryRepository entries;

	@Test
	void aNewEntryStartsUnrankedAndKeepsItsRankingValues() {
		Entry entry = new Entry(EntryType.MOVIE, "Heat");
		em.persist(entry);
		em.flush();
		assertThat(jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?", entry.getId()))
			.isEqualTo(Map.of("rank_rating", 1500.0, "rank_rd", 500.0, "rank_rounds", 0));

		// step 23.4: the columns aren't updatable, so changing a stored entity writes nothing and doesn't touch updated_at
		Instant updatedAt = jdbc.queryForObject("select updated_at from entry where id = ?", java.sql.Timestamp.class,
				entry.getId()).toInstant();
		entry.setRanking(1623.4, 187.5, 3);
		em.flush();
		assertThat(jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?", entry.getId()))
			.isEqualTo(Map.of("rank_rating", 1500.0, "rank_rd", 500.0, "rank_rounds", 0));
		// the repository's update writes them, and only them
		assertThat(entries.updateRanking(SessionContext.NORMAL, entry.getId(), 1623.4, 187.5, 3)).isTrue();
		em.clear();
		Entry loaded = em.find(Entry.class, entry.getId());
		assertThat(loaded.getRankRating()).isEqualTo(1623.4);
		assertThat(loaded.getRankRd()).isEqualTo(187.5);
		assertThat(loaded.getRankRounds()).isEqualTo(3);
		assertThat(loaded.getUpdatedAt()).isEqualTo(updatedAt);
		assertThatThrownBy(() -> loaded.setRanking(1500, 500, -1)).isInstanceOf(IllegalArgumentException.class);

		// a new entry is inserted with the values it has (the import's replay)
		Entry replayed = new Entry(EntryType.MOVIE, "Ronin");
		replayed.setRanking(1400, 200, 2);
		em.persist(replayed);
		em.flush();
		assertThat(jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?", replayed.getId()))
			.isEqualTo(Map.of("rank_rating", 1400.0, "rank_rd", 200.0, "rank_rounds", 2));
	}

	@Test
	void theRankingUpdateOnlyReachesLiveEntriesTheSessionMaySee() {
		UUID hidden = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'MOVIE', 'Secret', true)", hidden);
		UUID trashed = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, deleted_at) values (?, 'MOVIE', 'Trashed', now())", trashed);
		assertThat(entries.updateRanking(SessionContext.NORMAL, hidden, 1600, 200, 1)).isFalse();
		assertThat(entries.updateRanking(SessionContext.FULL, trashed, 1600, 200, 1)).isFalse();
		assertThat(entries.updateRanking(SessionContext.NORMAL, UUID.randomUUID(), 1600, 200, 1)).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from entry where rank_rounds > 0", Integer.class)).isZero();
		assertThat(entries.updateRanking(SessionContext.FULL, hidden, 1600, 200, 1)).isTrue();
		assertThat(jdbc.queryForObject("select rank_rounds from entry where id = ?", Integer.class, hidden)).isEqualTo(1);
	}

	@Test
	void anEntryInsertedWithoutRankingValuesGetsTheDefaults() {
		UUID id = movie("Ronin");
		assertThat(jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?", id))
			.isEqualTo(Map.of("rank_rating", 1500.0, "rank_rd", 500.0, "rank_rounds", 0));
		assertRefused("negative round count",
				() -> jdbc.update("update entry set rank_rounds = -1 where id = ?", id));
		assertRefused("null rating", () -> jdbc.update("update entry set rank_rating = null where id = ?", id));
		assertRefused("null RD", () -> jdbc.update("update entry set rank_rd = null where id = ?", id));
	}

	@Test
	void roundEntryChecksThePlaceAndTheKey() {
		UUID entry = movie("Heat");
		UUID other = movie("Ronin");
		UUID round = UUID.randomUUID();
		insert(round, entry, 1);
		insert(round, other, 5);
		assertRefused("place 0", () -> insert(UUID.randomUUID(), entry, 0));
		assertRefused("place 6", () -> insert(UUID.randomUUID(), entry, 6));
		assertRefused("no place", () -> jdbc.update(
				"insert into round_entry (round_id, entry_id, submitted_at) values (?, ?, now())", UUID.randomUUID(),
				entry));
		assertRefused("no submit time", () -> jdbc.update(
				"insert into round_entry (round_id, entry_id, place) values (?, ?, 1)", UUID.randomUUID(), entry));
		assertRefused("the same entry twice in a round", () -> insert(round, entry, 2));
		assertRefused("an unknown entry", () -> insert(UUID.randomUUID(), UUID.randomUUID(), 1));
		assertThat(jdbc.queryForObject("select count(*) from round_entry where round_id = ?", Integer.class, round))
			.isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from pg_indexes where tablename = 'round_entry'"
				+ " and indexname = 'round_entry_entry_idx'", Integer.class)).isEqualTo(1);
	}

	@Test
	void aPermanentlyDeletedEntryTakesItsRowsButLeavesTheOthersRatings() {
		List<UUID> entries = movies(5);
		UUID round = UUID.randomUUID();
		for (int i = 0; i < 5; i++) {
			insert(round, entries.get(i), i + 1);
		}
		jdbc.update("update entry set rank_rating = 1700, rank_rd = 300, rank_rounds = 1 where id = ?", entries.get(1));

		jdbc.update("delete from entry where id = ?", entries.get(0));

		assertThat(jdbc.queryForList("select entry_id from round_entry where round_id = ?", UUID.class, round))
			.containsExactlyInAnyOrderElementsOf(entries.subList(1, 5));
		assertThat(jdbc.queryForMap("select rank_rating, rank_rd, rank_rounds from entry where id = ?", entries.get(1)))
			.isEqualTo(Map.of("rank_rating", 1700.0, "rank_rd", 300.0, "rank_rounds", 1));
		assertThat(jdbc.queryForObject("select count(*) from round_duel where round_id = ?", Integer.class, round))
			.as("4 entries left: 6 duels").isEqualTo(6);
	}

	@Test
	void theViewGivesTenDuelsPerRoundWithWinDrawAndLoss() {
		List<UUID> entries = movies(5);
		UUID round = UUID.randomUUID();
		int[] places = { 1, 2, 2, 4, 5 }; // a tie for place 2
		for (int i = 0; i < 5; i++) {
			insert(round, entries.get(i), places[i]);
		}
		UUID second = UUID.randomUUID();
		for (int i = 0; i < 5; i++) {
			insert(second, entries.get(i), 5 - i);
		}

		assertThat(jdbc.queryForObject("select count(*) from round_duel where round_id = ?", Integer.class, round))
			.isEqualTo(10);
		assertThat(jdbc.queryForObject("select count(*) from round_duel where round_id = ?", Integer.class, second))
			.isEqualTo(10);
		for (int i = 0; i < 5; i++) {
			for (int j = 0; j < 5; j++) {
				if (i == j) {
					continue;
				}
				String expected = places[i] < places[j] ? "win" : places[i] == places[j] ? "draw" : "loss";
				assertThat(outcome(round, entries.get(i), entries.get(j))).as("%d against %d", i, j)
					.isEqualTo(expected);
			}
		}
		assertThat(jdbc.queryForList("select outcome_for_a from round_duel where round_id = ?", String.class, round))
			.containsOnly("win", "draw", "loss")
			.filteredOn("draw"::equals)
			.hasSize(1);
	}

	@Test
	void roundEntriesAreStoredOnceThroughTheRepository() {
		UUID entry = movie("Heat");
		UUID round = UUID.randomUUID();
		Instant submitted = Instant.now().truncatedTo(ChronoUnit.MICROS);
		rounds.save(new RoundEntry(round, entry, 3, submitted));
		rounds.flush();
		em.clear();

		RoundEntry loaded = em.find(RoundEntry.class, new RoundEntry.Key(round, entry));
		assertThat(loaded.getPlace()).isEqualTo(3);
		assertThat(loaded.getSubmittedAt()).isEqualTo(submitted);
		assertThat(loaded.getEntry().getTitle()).isEqualTo("Heat");

		// Persistable: a second save of the same round and entry is an insert that fails, never a silent overwrite
		assertRefused("the same round stored twice", () -> {
			rounds.save(new RoundEntry(round, entry, 1, submitted));
			rounds.flush();
		});
		assertThatThrownBy(() -> new RoundEntry(round, entry, 6, submitted))
			.isInstanceOf(IllegalArgumentException.class);
	}

	/** The outcome for {@code a} against {@code b}; the view lists each pair once (entry_a < entry_b in Postgres' order). */
	private String outcome(UUID round, UUID a, UUID b) {
		String sql = "select outcome_for_a from round_duel where round_id = ? and entry_a = ? and entry_b = ?";
		List<String> direct = jdbc.queryForList(sql, String.class, round, a, b);
		List<String> reverse = jdbc.queryForList(sql, String.class, round, b, a);
		assertThat(direct.size() + reverse.size()).as("the pair is listed exactly once").isEqualTo(1);
		if (!direct.isEmpty()) {
			return direct.get(0);
		}
		return switch (reverse.get(0)) {
			case "win" -> "loss";
			case "loss" -> "win";
			default -> "draw";
		};
	}

	private void insert(UUID round, UUID entry, int place) {
		jdbc.update("insert into round_entry (round_id, entry_id, place, submitted_at) values (?, ?, ?, now())", round,
				entry, place);
	}

	private List<UUID> movies(int n) {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			ids.add(movie("Movie " + i));
		}
		return ids;
	}

	private UUID movie(String title) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title) values (?, 'MOVIE', ?)", id, title);
		return id;
	}

	/**
	 * The statement fails with a constraint violation; a savepoint keeps the test's transaction usable for the next
	 * statement (Postgres aborts a transaction after an error).
	 */
	private void assertRefused(String what, Runnable statement) {
		Savepoint savepoint = jdbc.execute((ConnectionCallback<Savepoint>) Connection::setSavepoint);
		assertThatThrownBy(statement::run).as(what).isInstanceOf(DataIntegrityViolationException.class);
		jdbc.execute((ConnectionCallback<Void>) c -> {
			c.rollback(savepoint);
			return null;
		});
	}

}
