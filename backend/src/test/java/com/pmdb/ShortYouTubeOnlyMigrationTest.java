package com.pmdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * {@code V17__entry_short_youtube_only.sql} (step 30.10, plan.md → Feature 22): a database of its own is migrated to
 * V16 and given shorts of both kinds (YouTube keys and Instagram Reels, on a visible, a hidden and a trashed entry),
 * then V17 runs. The Reels are gone, every YouTube short stays as it was (title, position, order), and the CHECK
 * takes only the bare 11-character YouTube key.
 */
@Testcontainers
class ShortYouTubeOnlyMigrationTest {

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
	void v17DeletesTheReelsKeepsTheYouTubeShortsAndNarrowsTheCheck() {
		JdbcTemplate jdbc = new JdbcTemplate(
				new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
		flyway("16").clean();
		flyway("16").migrate();
		UUID heat = UUID.randomUUID();
		UUID hidden = UUID.randomUUID();
		UUID trashed = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title) values (?, 'MOVIE', 'Heat')", heat);
		jdbc.update("insert into entry (id, type, title, hidden) values (?, 'MOVIE', 'Secret', true)", hidden);
		jdbc.update("insert into entry (id, type, title, deleted_at) values (?, 'MOVIE', 'Gone', now())", trashed);
		insert(jdbc, heat, "xizCjjwdhIw", "Beaux + Oatmeal", 0);
		insert(jdbc, heat, "instagram:DHYnmSYppVC", null, 1);
		insert(jdbc, heat, "auQMz7wBCM0", null, 2);
		insert(jdbc, heat, "instagram:DAZrdwpMEiv", null, 3);
		insert(jdbc, heat, "dQw4w9WgXcQ", "Never", 4);
		insert(jdbc, hidden, "instagram:DHYnmSYppVC", null, 0);
		insert(jdbc, hidden, "xizCjjwdhIw", null, 1);
		insert(jdbc, trashed, "instagram:DI6kbw0J9nl", null, 0);

		flyway("17").migrate();

		assertThat(jdbc.queryForObject("select version from flyway_schema_history where success"
				+ " order by installed_rank desc limit 1", String.class)).isEqualTo("17");
		assertThat(jdbc.queryForObject("select count(*) from entry_short where video_key like 'instagram:%'",
				Integer.class)).isZero();
		List<Map<String, Object>> kept = jdbc.queryForList(
				"select e.title as entry, s.video_key, s.title, s.position from entry_short s"
						+ " join entry e on e.id = s.entry_id order by e.title, s.position, s.id");
		assertThat(kept).extracting(r -> r.get("entry") + " " + r.get("video_key") + " " + r.get("title") + " "
				+ r.get("position"))
			.containsExactly("Heat xizCjjwdhIw Beaux + Oatmeal 0", "Heat auQMz7wBCM0 null 2", "Heat dQw4w9WgXcQ Never 4",
					"Secret xizCjjwdhIw null 1");
		// the entries themselves are untouched (an entry whose only short was a Reel stays, without shorts)
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(3);

		for (String bad : List.of("instagram:DHYnmSYppVC", "instagram:abcdefghijk", "xizCjjwdhI", "xizCjjwdhIw1",
				"dailymotion:x8abc12", "xizCjjwdh.w")) {
			assertThatThrownBy(() -> insert(jdbc, heat, bad, null, 9)).as(bad)
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("entry_short_video_key_check");
		}
		insert(jdbc, heat, "a-_Z09abcde", null, 9);
	}

	private static void insert(JdbcTemplate jdbc, UUID entry, String key, String title, int position) {
		jdbc.update("insert into entry_short (id, entry_id, video_key, title, position) values (?, ?, ?, ?, ?)",
				UUID.randomUUID(), entry, key, title, position);
	}

}
