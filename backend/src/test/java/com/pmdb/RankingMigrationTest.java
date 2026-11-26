package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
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
 * {@code V11__ranking.sql} (step 23.2, plan.md → Feature 14, "Data model") on a database that already holds entries: a
 * database of its own is migrated to V10 and seeded (a watched movie, a series, a hidden and a trashed entry), then V11
 * runs. Every existing entry starts unranked at 1500 / 500 / 0 (the old manual rating is not used), and
 * {@code round_entry} and {@code round_duel} exist and are empty.
 */
@Testcontainers
class RankingMigrationTest {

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
	void existingEntriesStartUnrankedAfterV11() {
		JdbcTemplate jdbc = new JdbcTemplate(
				new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
		flyway("10").clean();
		flyway("10").migrate();
		UUID movie = UUID.randomUUID();
		UUID series = UUID.randomUUID();
		UUID hidden = UUID.randomUUID();
		UUID trashed = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title, status) values (?, 'MOVIE', 'Heat', 'WATCHED')", movie);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')", UUID.randomUUID(),
				movie);
		jdbc.update("insert into entry (id, type, title) values (?, 'SERIES', 'Lost')", series);
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'MOVIE', 'Secret', true)", hidden);
		jdbc.update("insert into entry (id, type, title, deleted_at) values (?, 'MOVIE', 'Gone', now())", trashed);

		flyway("11").migrate();

		assertThat(jdbc.queryForObject("select version from flyway_schema_history where success"
				+ " order by installed_rank desc limit 1", String.class)).isEqualTo("11");
		List<Map<String, Object>> rows = jdbc
			.queryForList("select id, rank_rating, rank_rd, rank_rounds from entry order by title");
		assertThat(rows).hasSize(4);
		for (Map<String, Object> row : rows) {
			assertThat(row.get("rank_rating")).as("rating of %s", row.get("id")).isEqualTo(1500.0);
			assertThat(row.get("rank_rd")).as("RD of %s", row.get("id")).isEqualTo(500.0);
			assertThat(row.get("rank_rounds")).as("rounds of %s", row.get("id")).isEqualTo(0);
		}
		assertThat(jdbc.queryForObject("select count(*) from round_entry", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from round_duel", Integer.class)).isZero();
		// no field: no field_definition row, so no tasks and nothing in /api/fields
		assertThat(jdbc.queryForObject("select count(*) from field_definition where field_key like 'rank%'",
				Integer.class)).isZero();
	}

}
