package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** V1__init.sql: extension, base field rows, constraints and cascades. Every test rolls back. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class SchemaTest {

	@Autowired
	JdbcTemplate jdbc;

	@Test
	void pgTrgmIsInstalled() {
		assertThat(jdbc.queryForObject("select count(*) from pg_extension where extname = 'pg_trgm'", Integer.class))
				.isEqualTo(1);
	}

	@Test
	void baseFieldsAreVersionOne() {
		List<String> keys = jdbc.queryForList(
				"select field_key from field_definition where added_in_version = 1 order by field_key", String.class);
		assertThat(keys).containsExactlyInAnyOrder("type", "status", "title", "originalTitle", "releaseDate",
				"description", "posterPath", "tmdbId", "runtimeMinutes", "seriesStatus", "hidden", "genre", "tag");
	}

	@Test
	void deletingAnEntryCascadesToEverythingAttached() {
		UUID id = movie("Heat");
		UUID tag = UUID.randomUUID();
		UUID genre = UUID.randomUUID();
		jdbc.update("insert into tag (id, name) values (?, 'comfort watch')", tag);
		jdbc.update("insert into genre (id, tmdb_genre_id, name) values (?, 80, 'Crime')", genre);
		jdbc.update("insert into entry_tag values (?, ?)", id, tag);
		jdbc.update("insert into entry_genre values (?, ?)", id, genre);
		jdbc.update("insert into entry_unknown_field values (?, 'releaseDate')", id);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, current_date)", UUID.randomUUID(), id);
		UUID series = series("Lost");
		jdbc.update("insert into series_season values (?, 1, 24)", series);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), series);

		jdbc.update("delete from entry where id in (?, ?)", id, series);

		for (String table : List.of("entry_tag", "entry_genre", "entry_unknown_field", "watch_event", "series_season",
				"watchthrough")) {
			assertThat(jdbc.queryForObject("select count(*) from " + table, Integer.class)).as(table).isZero();
		}
		// the labels themselves survive
		assertThat(jdbc.queryForObject("select count(*) from tag", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from genre", Integer.class)).isEqualTo(1);
	}

	@Test
	void sameTmdbIdTwiceIsAllowed() {
		movie("Heat", 949);
		movie("Heat", 949);
		assertThat(jdbc.queryForObject("select count(*) from entry where tmdb_id = 949", Integer.class)).isEqualTo(2);
	}

	@Test
	void visibleAndHiddenTagMayShareAName() {
		jdbc.update("insert into tag (id, name, hidden) values (?, 'secret', true)", UUID.randomUUID());
		jdbc.update("insert into tag (id, name, hidden) values (?, 'secret', false)", UUID.randomUUID());
		assertThatThrownBy(() -> jdbc.update("insert into tag (id, name, hidden) values (?, 'secret', false)",
				UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
	}

	/** V2 (review R25): unique on (lower(name), hidden). */
	@Test
	void tagNamesAreUniqueIgnoringCasePerHiddenFlag() {
		jdbc.update("insert into tag (id, name, hidden) values (?, 'Secret', false)", UUID.randomUUID());
		jdbc.update("insert into tag (id, name, hidden) values (?, 'SECRET', true)", UUID.randomUUID());
		assertThatThrownBy(() -> jdbc.update("insert into tag (id, name, hidden) values (?, 'sEcReT', false)",
				UUID.randomUUID())).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void onlyOneInProgressWatchthroughPerEntry() {
		UUID id = series("Lost");
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), id);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'FINISHED')", UUID.randomUUID(), id);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(), id);
		assertThatThrownBy(() -> jdbc.update(
				"insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(), id))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void unknownMarkerNeedsAKnownField() {
		UUID id = movie("Heat");
		assertThatThrownBy(() -> jdbc.update("insert into entry_unknown_field values (?, 'noSuchField')", id))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void runtimeIsMovieOnly() {
		assertThatThrownBy(() -> jdbc.update(
				"insert into entry (id, type, title, runtime_minutes) values (?, 'SERIES', 'x', 40)", UUID.randomUUID()))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	private UUID movie(String title) {
		return movie(title, null);
	}

	private UUID movie(String title, Integer tmdbId) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, tmdb_id) values (?, 'MOVIE', ?, ?)", id, title, tmdbId);
		return id;
	}

	private UUID series(String title) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title) values (?, 'SERIES', ?)", id, title);
		return id;
	}

}
