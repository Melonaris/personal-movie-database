package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.model.EntryInput;
import com.pmdb.model.SessionContext;
import com.pmdb.model.Task;
import com.pmdb.model.TaskInbox;
import com.pmdb.service.TaskService;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * The done criteria of step 7 (plan.md, "Tasks are computed"): adding a field with a migration gives every existing
 * entry it applies to an open task. A database of its own is migrated to V2 and seeded with entries that have no
 * task, then the real app starts and applies {@code V3__add_rating.sql}: every live entry now has a rating task (in
 * normal mode only the visible ones), fields from two migrations appear in one task, and filling the rating in or
 * marking it unknown removes the task.
 */
@Testcontainers
class RatingMigrationTest {

	@Container
	static final PostgreSQLContainer DB = new PostgreSQLContainer(DockerImageName.parse("postgres:17"));

	static final UUID MOVIE = id(1); // every V1 field answered

	static final UUID MOVIE_MISSING_DESCRIPTION = id(2); // a V1 task already (description)

	static final UUID SERIES = id(3); // every V1 field answered

	static final UUID HIDDEN = id(4); // every V1 field answered, hidden

	static final UUID TRASHED = id(5); // every V1 field answered, in the trash

	JdbcTemplate jdbc;

	ConfigurableApplicationContext app;

	static UUID id(int n) {
		return UUID.fromString("00000000-0000-0000-0000-%012d".formatted(n));
	}

	@BeforeEach
	void migrateToV2AndSeed() {
		jdbc = new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
		flyway("2").clean();
		flyway("2").migrate();
		movie(MOVIE, "Heat", false, true);
		movie(MOVIE_MISSING_DESCRIPTION, "Ronin", false, false);
		movie(HIDDEN, "Secret", true, true);
		movie(TRASHED, "Gone", false, true);
		jdbc.update("update entry set deleted_at = now() where id = ?", TRASHED);
		jdbc.update("insert into entry (id, type, title, status, hidden, created_at, updated_at)"
				+ " values (?, 'SERIES', 'Lost', 'WANT_TO_WATCH', false, now(), now())", SERIES);
		unknown(SERIES, "originalTitle", "releaseDate", "description", "seriesStatus");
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

	private void movie(UUID id, String title, boolean hidden, boolean description) {
		jdbc.update("insert into entry (id, type, title, status, hidden, description, created_at, updated_at)"
				+ " values (?, 'MOVIE', ?, 'WATCHED', ?, ?, now(), now())", id, title, hidden,
				description ? "Known" : null);
		unknown(id, "originalTitle", "releaseDate", "runtimeMinutes");
	}

	private void unknown(UUID id, String... keys) {
		for (String key : keys) {
			jdbc.update("insert into entry_unknown_field (entry_id, field_key) values (?, ?)", id, key);
		}
	}

	/** Starts the app on this database; its Flyway applies V3. Command-line properties win over any .env file. */
	private TaskService startApp() {
		app = new SpringApplicationBuilder(BackendApplication.class).run("--spring.datasource.url=" + DB.getJdbcUrl(),
				"--spring.datasource.username=" + DB.getUsername(), "--spring.datasource.password=" + DB.getPassword(),
				"--server.port=0");
		return app.getBean(TaskService.class);
	}

	private static Map<UUID, List<String>> missing(TaskInbox inbox) {
		return inbox.tasks()
			.getContent()
			.stream()
			.collect(Collectors.toMap(t -> t.entry().entry().getId(), Task::missingFields));
	}

	private static EntryInput rating(Integer value, boolean unknown) {
		return new EntryInput(null, null, null, null, null, null, null, null, null, null, value, null, null, null,
				null, unknown ? Set.of("rating") : Set.of(), null, unknown ? Set.of() : Set.of("rating"));
	}

	@Test
	void afterV3EveryExistingEntryHasARatingTaskUntilItIsAnswered() {
		// before V3 only Ronin has a task, and there is no rating yet
		assertThat(jdbc.queryForObject("select count(*) from field_definition where field_key = 'rating'",
				Integer.class)).isZero();

		TaskService tasks = startApp();
		assertThat(jdbc.queryForObject("select added_in_version from field_definition where field_key = 'rating'",
				Integer.class)).isEqualTo(3);

		TaskInbox normal = tasks.inbox(SessionContext.NORMAL, null, 0, 50);
		assertThat(missing(normal)).containsOnly(Map.entry(MOVIE, List.of("rating")),
				Map.entry(SERIES, List.of("rating")),
				// one task per entry, with the fields of both migrations
				Map.entry(MOVIE_MISSING_DESCRIPTION, List.of("description", "rating")));
		assertThat(normal.fields()).containsExactly(new TaskInbox.FieldCount("description", 1),
				new TaskInbox.FieldCount("rating", 3));
		// full mode also has the hidden entry; the trashed one never has a task
		TaskInbox full = tasks.inbox(SessionContext.FULL, "rating", 0, 50);
		assertThat(missing(full)).containsOnlyKeys(MOVIE, MOVIE_MISSING_DESCRIPTION, SERIES, HIDDEN);

		// filling it in or marking it unknown removes the task
		assertThat(tasks.complete(SessionContext.NORMAL, MOVIE, rating(8, false)).missingFields()).isEmpty();
		assertThat(tasks.complete(SessionContext.NORMAL, SERIES, rating(null, true)).missingFields()).isEmpty();
		assertThat(tasks.complete(SessionContext.NORMAL, MOVIE_MISSING_DESCRIPTION, rating(6, false))
			.missingFields()).containsExactly("description");
		assertThat(missing(tasks.inbox(SessionContext.NORMAL, null, 0, 50)))
			.containsOnly(Map.entry(MOVIE_MISSING_DESCRIPTION, List.of("description")));
		assertThat(jdbc.queryForObject("select rating from entry where id = ?", Integer.class, MOVIE)).isEqualTo(8);
		assertThat(jdbc.queryForObject(
				"select count(*) from entry_unknown_field where entry_id = ? and field_key = 'rating'", Integer.class,
				SERIES)).isEqualTo(1);
	}

	@Test
	void theDatabaseRejectsARatingOutsideOneToTen() {
		flyway("3").migrate();
		for (int bad : List.of(0, 11)) {
			assertThatThrownBy(() -> jdbc.update("update entry set rating = ? where id = ?", bad, MOVIE))
				.hasMessageContaining("entry_rating_check");
		}
		jdbc.update("update entry set rating = 10 where id = ?", MOVIE);
	}

}
