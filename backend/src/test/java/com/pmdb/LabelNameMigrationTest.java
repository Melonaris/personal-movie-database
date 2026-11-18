package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * V2__label_names_case_insensitive.sql on data from before it (review R25): a database of its own, migrated to V1,
 * seeded with case duplicates, then migrated to V2.
 */
@Testcontainers
class LabelNameMigrationTest {

	@Container
	static final PostgreSQLContainer DB = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	// fixed ids, so "the oldest id" (the lowest, as the app's findNamed orders them) is known
	static final UUID TAG_COMFORT = id(1); // "Comfort", visible: the keeper of the visible group

	static final UUID TAG_COMFORT_LOWER = id(2); // "comfort", visible

	static final UUID TAG_COMFORT_UPPER = id(3); // "COMFORT", visible

	static final UUID TAG_SECRET_HIDDEN = id(4); // "comfort", hidden: the keeper of the hidden group

	static final UUID TAG_SECRET_HIDDEN_2 = id(5); // "Comfort", hidden

	static final UUID TAG_OTHER = id(6); // "Other", visible, no duplicate

	static final UUID GENRE_ACTION_LOWER = id(10); // "action", no TMDB id (lowest id, but not TMDB)

	static final UUID GENRE_ACTION_UPPER = id(11); // "ACTION", no TMDB id

	static final UUID GENRE_ACTION_HIDDEN = id(12); // "action", hidden, no TMDB id: alone in its group

	static final UUID GENRE_ACTION_TMDB = id(20); // "Action", TMDB 28: the keeper of the visible group

	static final UUID GENRE_DRAMA = id(30); // "drama", no TMDB id: the keeper

	static final UUID GENRE_DRAMA_2 = id(31); // "Drama", no TMDB id

	static final UUID GENRE_CRIME_TMDB = id(40); // "Crime", TMDB 80

	static final UUID GENRE_CRIME_OTHER_TMDB = id(41); // "crime", TMDB 9999: a TMDB genre is never merged away

	static final UUID ENTRY_A = id(100);

	static final UUID ENTRY_B = id(101);

	static final UUID ENTRY_HIDDEN = id(102);

	JdbcTemplate jdbc;

	static UUID id(int n) {
		return UUID.fromString("00000000-0000-0000-0000-%012d".formatted(n));
	}

	@BeforeEach
	void migrateToV1AndSeed() {
		DriverManagerDataSource ds = new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
		jdbc = new JdbcTemplate(ds);
		flyway("1").clean();
		flyway("1").migrate();
		entry(ENTRY_A, "A", false);
		entry(ENTRY_B, "B", false);
		entry(ENTRY_HIDDEN, "Hidden", true);
		tag(TAG_COMFORT, "Comfort", false);
		tag(TAG_COMFORT_LOWER, "comfort", false);
		tag(TAG_COMFORT_UPPER, "COMFORT", false);
		tag(TAG_SECRET_HIDDEN, "comfort", true);
		tag(TAG_SECRET_HIDDEN_2, "Comfort", true);
		tag(TAG_OTHER, "Other", false);
		link("entry_tag", ENTRY_A, TAG_COMFORT, TAG_COMFORT_LOWER, TAG_OTHER); // both variants
		link("entry_tag", ENTRY_B, TAG_COMFORT_UPPER);
		link("entry_tag", ENTRY_HIDDEN, TAG_COMFORT_LOWER, TAG_SECRET_HIDDEN_2);
		genre(GENRE_ACTION_LOWER, "action", false, null);
		genre(GENRE_ACTION_UPPER, "ACTION", false, null);
		genre(GENRE_ACTION_HIDDEN, "action", true, null);
		genre(GENRE_ACTION_TMDB, "Action", false, 28);
		genre(GENRE_DRAMA, "drama", false, null);
		genre(GENRE_DRAMA_2, "Drama", false, null);
		genre(GENRE_CRIME_TMDB, "Crime", false, 80);
		genre(GENRE_CRIME_OTHER_TMDB, "crime", false, 9999);
		link("entry_genre", ENTRY_A, GENRE_ACTION_LOWER, GENRE_ACTION_TMDB, GENRE_DRAMA_2);
		link("entry_genre", ENTRY_B, GENRE_ACTION_UPPER, GENRE_CRIME_OTHER_TMDB);
		link("entry_genre", ENTRY_HIDDEN, GENRE_ACTION_HIDDEN, GENRE_DRAMA);
		flyway("2").migrate();
	}

	@Test
	void tagCaseVariantsAreMergedIntoTheOldestPerHiddenFlag() {
		assertThat(rows("select id || ' ' || name || ' ' || hidden from tag order by id")).containsExactly(
				TAG_COMFORT + " Comfort false", TAG_SECRET_HIDDEN + " comfort true", TAG_OTHER + " Other false");
		// relinked without duplicate links; a visible and a hidden tag are never merged
		assertThat(links("entry_tag", "tag_id", ENTRY_A)).containsExactly(TAG_COMFORT, TAG_OTHER);
		assertThat(links("entry_tag", "tag_id", ENTRY_B)).containsExactly(TAG_COMFORT);
		assertThat(links("entry_tag", "tag_id", ENTRY_HIDDEN)).containsExactly(TAG_COMFORT, TAG_SECRET_HIDDEN);
	}

	@Test
	void genreCaseVariantsAreMergedIntoTheTmdbGenreOrTheOldest() {
		assertThat(rows("select id || ' ' || name || ' ' || hidden || ' ' || coalesce(tmdb_genre_id, 0) from genre order by id"))
			.containsExactly(GENRE_ACTION_HIDDEN + " action true 0", GENRE_ACTION_TMDB + " Action false 28",
					GENRE_DRAMA + " drama false 0", GENRE_CRIME_TMDB + " Crime false 80",
					GENRE_CRIME_OTHER_TMDB + " crime false 9999");
		assertThat(links("entry_genre", "genre_id", ENTRY_A)).containsExactly(GENRE_ACTION_TMDB, GENRE_DRAMA);
		assertThat(links("entry_genre", "genre_id", ENTRY_B)).containsExactly(GENRE_ACTION_TMDB,
				GENRE_CRIME_OTHER_TMDB);
		assertThat(links("entry_genre", "genre_id", ENTRY_HIDDEN)).containsExactly(GENRE_ACTION_HIDDEN, GENRE_DRAMA);
	}

	@Test
	void tagNamesAreUniqueIgnoringCasePerHiddenFlag() {
		assertThatThrownBy(() -> tag(UUID.randomUUID(), "OTHER", false))
			.isInstanceOf(DataIntegrityViolationException.class);
		tag(UUID.randomUUID(), "OTHER", true); // a hidden tag may share a visible one's name
		assertThat(rows("select count(*) from tag where lower(name) = 'other'")).containsExactly("2");
		assertThat(rows("select count(*) from pg_constraint where conname = 'tag_name_hidden_key'")).containsExactly("0");
	}

	private Flyway flyway(String target) {
		return Flyway.configure()
			.dataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword())
			.locations("classpath:db/migration")
			.target(target)
			.cleanDisabled(false)
			.load();
	}

	private void entry(UUID id, String title, boolean hidden) {
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'MOVIE', ?, ?)", id, title, hidden);
	}

	private void tag(UUID id, String name, boolean hidden) {
		jdbc.update("insert into tag (id, name, hidden) values (?, ?, ?)", id, name, hidden);
	}

	private void genre(UUID id, String name, boolean hidden, Integer tmdbGenreId) {
		jdbc.update("insert into genre (id, name, hidden, tmdb_genre_id) values (?, ?, ?, ?)", id, name, hidden,
				tmdbGenreId);
	}

	private void link(String table, UUID entryId, UUID... labelIds) {
		for (UUID labelId : labelIds) {
			jdbc.update("insert into " + table + " values (?, ?)", entryId, labelId);
		}
	}

	private List<String> rows(String sql) {
		return jdbc.queryForList(sql, String.class);
	}

	private List<UUID> links(String table, String column, UUID entryId) {
		return jdbc.queryForList("select " + column + " from " + table + " where entry_id = ? order by " + column,
				UUID.class, entryId);
	}

}
