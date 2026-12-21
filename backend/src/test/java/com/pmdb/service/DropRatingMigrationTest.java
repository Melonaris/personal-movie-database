package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.BackendApplication;
import com.pmdb.model.SessionContext;
import com.pmdb.model.Task;
import com.pmdb.model.TaskInbox;
import com.pmdb.security.AuthTestSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Removing a field (plan.md Feature 1, "Removing a field"; Feature 14, "Removing the manual rating", step 23.1): a
 * database of its own is migrated to V9 and seeded with rated, unknown-rated and unrated entries, then the real app
 * starts and applies {@code V10__drop_rating.sql}. The column, its check, its {@code field_definition} row and its
 * unknown markers are gone, every rating task is gone with them (tasks are computed), and the other fields' tasks
 * and the entries stay.
 */
@Testcontainers
class DropRatingMigrationTest {

	@Container
	static final PostgreSQLContainer DB = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static final UUID RATED = id(1); // every other field answered, rated 8

	static final UUID MOVIE_MISSING_DESCRIPTION = id(2); // a task for description and the rating

	static final UUID SERIES = id(3); // every other field answered, rating marked unknown

	static final UUID HIDDEN = id(4); // every other field answered, rating missing, hidden

	static final UUID TRASHED = id(5); // in the trash, rating missing

	JdbcTemplate jdbc;

	ConfigurableApplicationContext app;

	static UUID id(int n) {
		return UUID.fromString("00000000-0000-0000-0000-%012d".formatted(n));
	}

	@BeforeEach
	void migrateToV9AndSeed() {
		jdbc = new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
		flyway("9").clean();
		flyway("9").migrate();
		movie(RATED, "Heat", false, true, 8);
		movie(MOVIE_MISSING_DESCRIPTION, "Ronin", false, false, null);
		movie(HIDDEN, "Secret", true, true, null);
		movie(TRASHED, "Gone", false, true, null);
		jdbc.update("update entry set deleted_at = now() where id = ?", TRASHED);
		jdbc.update("insert into entry (id, type, title, status, hidden, created_at, updated_at)"
				+ " values (?, 'SERIES', 'Lost', 'WANT_TO_WATCH', false, now(), now())", SERIES);
		unknown(SERIES, "originalTitle", "releaseDate", "description", "seriesStatus", "rating");
	}

	private static Flyway flyway(String target) {
		return Flyway.configure()
			.dataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword())
			.locations("classpath:db/migration")
			.target(target)
			.cleanDisabled(false)
			.load();
	}

	@AfterEach
	void stop() {
		if (app != null) {
			app.close();
		}
	}

	private void movie(UUID id, String title, boolean hidden, boolean description, Integer rating) {
		jdbc.update("insert into entry (id, type, title, status, hidden, description, rating, created_at, updated_at)"
				+ " values (?, 'MOVIE', ?, 'WATCHED', ?, ?, ?, now(), now())", id, title, hidden,
				description ? "Known" : null, rating);
		unknown(id, "originalTitle", "releaseDate", "runtimeMinutes");
	}

	private void unknown(UUID id, String... keys) {
		for (String key : keys) {
			jdbc.update("insert into entry_unknown_field (entry_id, field_key) values (?, ?)", id, key);
		}
	}

	/** Starts the app on this database; its Flyway applies V10. Command-line properties win over any .env file. */
	private TaskService startApp() {
		app = new SpringApplicationBuilder(BackendApplication.class).run("--spring.datasource.url=" + DB.getJdbcUrl(),
				"--spring.datasource.username=" + DB.getUsername(), "--spring.datasource.password=" + DB.getPassword(),
				"--app.sso.jwks-uri=" + AuthTestSupport.jwksUri(), "--server.port=0");
		return app.getBean(TaskService.class);
	}

	private static Map<UUID, List<String>> missing(TaskInbox inbox) {
		return inbox.tasks()
			.getContent()
			.stream()
			.collect(Collectors.toMap(t -> t.entry().entry().getId(), Task::missingFields));
	}

	private int count(String sql) {
		return jdbc.queryForObject(sql, Integer.class);
	}

	@Test
	void theAppStartsOnAV9DatabaseAndTheRatingIsGoneWithItsTasks() {
		TaskService tasks = startApp();

		// V10 ran (and every later migration, e.g. V11 of step 23.2)
		assertThat(count("select count(*) from flyway_schema_history where success and version = '10'")).isEqualTo(1);
		assertThat(count("select count(*) from information_schema.columns"
				+ " where table_name = 'entry' and column_name = 'rating'")).isZero();
		assertThat(count("select count(*) from information_schema.table_constraints"
				+ " where constraint_name = 'entry_rating_check'")).isZero();
		// the rating's row is gone with the table: V12 dropped field_definition after V10 ran
		assertThat(count("select count(*) from information_schema.tables where table_name = 'field_definition'"))
			.isZero();
		assertThat(count("select count(*) from entry_unknown_field where field_key = 'rating'")).isZero();
		// the entries and the other fields' markers stay
		assertThat(count("select count(*) from entry")).isEqualTo(5);
		assertThat(count("select count(*) from entry_unknown_field where entry_id = '" + SERIES + "'")).isEqualTo(4);

		// only Ronin's description task is left, in both modes
		TaskInbox normal = tasks.inbox(SessionContext.NORMAL, null, 0, 50);
		assertThat(missing(normal)).containsOnly(Map.entry(MOVIE_MISSING_DESCRIPTION, List.of("description")));
		assertThat(normal.fields()).containsExactly(new TaskInbox.FieldCount("description", 1));
		assertThat(missing(tasks.inbox(SessionContext.FULL, null, 0, 50)))
			.containsOnly(Map.entry(MOVIE_MISSING_DESCRIPTION, List.of("description")));
	}

}
