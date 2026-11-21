package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * {@code V5__cast.sql} (step 13) on a database that already has data: a V4 database with entries, labels, watch data
 * and a saved search migrates, keeps everything, and takes actors and roles afterwards. (That the app's entities match
 * the migrated schema is checked at every test start by {@code ddl-auto=validate}.)
 */
@Testcontainers
class CastMigrationTest {

	@Container
	static final PostgreSQLContainer DB = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	private static Flyway flyway(String target) {
		return Flyway.configure()
			.dataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword())
			.locations("classpath:db/migration")
			.target(target)
			.cleanDisabled(false)
			.load();
	}

	@Test
	void aV4DatabaseWithDataMigratesToV5() {
		JdbcTemplate jdbc = new JdbcTemplate(
				new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
		flyway("4").clean();
		flyway("4").migrate();
		UUID movie = UUID.randomUUID();
		UUID series = UUID.randomUUID();
		UUID tag = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, status, rating, hidden) values (?, 'MOVIE', 'Heat', 'WATCHED', 8,"
				+ " true)", movie);
		jdbc.update("insert into entry (id, type, title) values (?, 'SERIES', 'Lost')", series);
		jdbc.update("insert into tag (id, name) values (?, 'crime')", tag);
		jdbc.update("insert into entry_tag values (?, ?)", movie, tag);
		jdbc.update("insert into series_season values (?, 1, 24)", series);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, current_date)", UUID.randomUUID(),
				movie);
		jdbc.update("insert into saved_search (id, name, definition, full_access) values (?, 's', '{}', false)",
				UUID.randomUUID());

		flyway("latest").migrate();

		assertThat(jdbc.queryForObject("select max(version) from flyway_schema_history where success", String.class))
			.isEqualTo("5");
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForObject("select hidden from entry where id = ?", Boolean.class, movie)).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from entry_tag", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from watch_event", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from saved_search", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isZero();

		UUID person = UUID.randomUUID();
		jdbc.update("insert into person (id, tmdb_person_id, name) values (?, 1158, 'Al Pacino')", person);
		jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name) values (?, ?, ?, 'Hanna')",
				UUID.randomUUID(), movie, person);
		assertThat(jdbc.queryForObject("select voice from entry_cast", Boolean.class)).isFalse();
		assertThat(jdbc.queryForObject("select hidden from person", Boolean.class)).isFalse();
	}

}
