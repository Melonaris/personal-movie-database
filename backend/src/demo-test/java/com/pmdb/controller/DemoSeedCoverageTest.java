package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.SessionContext;
import com.pmdb.model.SimilarEntry;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.service.DemoService;
import com.pmdb.service.EntryService;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The coverage test of the demo seed: every minimum of plan.md → Feature 10 → "Test data" is asserted against the
 * imported database, so a thin seed (a file that lost entries, a state or a hidden case) fails here by name. The
 * numbers are the plan's minimums, not the seed's counts (those are in {@link DemoSeedTest}); the seed has more.
 * <p>
 * "Live" is not trashed, "visible" is not hidden; a field is MISSING when its column is empty without an unknown
 * marker, UNKNOWN when it has the marker, KNOWN otherwise (the same rule as {@code FieldStateService}).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoSeedCoverageTest {

	/** The default page size of the library (frontend utils/library-query.ts DEFAULT_SIZE). */
	static final int PAGE = 50;

	/** The fields that need input, per type, as field keys. */
	static final List<String> MOVIE_FIELDS = List.of("status", "originalTitle", "releaseDate", "description",
			"runtimeMinutes");

	static final List<String> SERIES_FIELDS = List.of("status", "originalTitle", "releaseDate", "description",
			"seriesStatus");

	static final String VISIBLE_LIVE = "not e.hidden and e.deleted_at is null";

	static final String HIDDEN_LIVE = "e.hidden and e.deleted_at is null";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DemoService demo;

	@Autowired
	DemoSeeder seeder;

	@Autowired
	EntryService entryService;

	EntryApi api;

	Cookie normal;

	Cookie full;

	/** Every entry with its field states. */
	record Row(UUID id, String type, boolean hidden, boolean trashed, Map<String, Object> values, Set<String> unknown,
			Integer tmdbId) {

		boolean live() {
			return !trashed;
		}

		boolean visibleLive() {
			return !trashed && !hidden;
		}

		List<String> needsInput() {
			return type.equals("MOVIE") ? MOVIE_FIELDS : SERIES_FIELDS;
		}

		String state(String key) {
			if (values.get(key) != null) {
				return "KNOWN";
			}
			return unknown.contains(key) ? "UNKNOWN" : "MISSING";
		}

		Set<String> missing() {
			return needsInput().stream().filter(k -> state(k).equals("MISSING")).collect(Collectors.toSet());
		}

		boolean hasTask() {
			return !missing().isEmpty();
		}

	}

	List<Row> rows;

	@BeforeAll
	void seed() throws Exception {
		TestData.wipe(jdbc);
		assertThat(demo.seedIfEmpty(seeder.load())).isTrue();
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		Map<UUID, Set<String>> unknown = new LinkedHashMap<>();
		jdbc.query("select entry_id, field_key from entry_unknown_field",
				rs -> {
					unknown.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getString(2));
				});
		rows = jdbc.query("""
				select id, type, hidden, deleted_at is not null as trashed, tmdb_id, status as "status",
				       original_title as "originalTitle", release_date as "releaseDate", description as "description",
				       runtime_minutes as "runtimeMinutes", series_status as "seriesStatus"
				from entry""", (rs, i) -> {
			Map<String, Object> values = new LinkedHashMap<>();
			for (String key : List.of("status", "originalTitle", "releaseDate", "description", "runtimeMinutes",
					"seriesStatus")) {
				values.put(key, rs.getObject(key));
			}
			UUID id = rs.getObject("id", UUID.class);
			return new Row(id, rs.getString("type"), rs.getBoolean("hidden"), rs.getBoolean("trashed"), values,
					unknown.getOrDefault(id, Set.of()), (Integer) rs.getObject("tmdb_id"));
		});
	}

	@AfterAll
	void clean() {
		TestData.wipe(jdbc);
	}

	private int count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Integer.class, args);
	}

	private List<Row> visibleLive() {
		return rows.stream().filter(Row::visibleLive).toList();
	}

	private List<Row> hiddenLive() {
		return rows.stream().filter(r -> r.hidden() && r.live()).toList();
	}

	private long total(Cookie session, String url) throws Exception {
		return EntryApi.ok(api.get(session, url)).get("total").asLong();
	}

	private List<String> names(Cookie session, String url) throws Exception {
		return StreamSupport.stream(EntryApi.ok(api.get(session, url)).spliterator(), false)
			.map(n -> n.get("name").asString())
			.toList();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Size
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void size() throws Exception {
		List<Row> visible = visibleLive();
		assertThat(visible.size()).as("live entries in normal mode").isGreaterThanOrEqualTo(60).isGreaterThan(2 * PAGE);
		long movies = visible.stream().filter(r -> r.type().equals("MOVIE")).count();
		assertThat((double) movies / visible.size()).as("about two thirds movies").isBetween(0.6, 0.75);
		assertThat(hiddenLive().size()).as("hidden live entries on top").isGreaterThanOrEqualTo(12);
		assertThat(rows.stream().filter(Row::trashed).count()).as("trashed entries").isGreaterThanOrEqualTo(8);
		// every quick filter that matters fills more than one page (as normal mode counts them)
		for (String filter : List.of("ALL", "WATCHLIST", "WATCHED")) {
			assertThat(total(normal, "/api/entries?size=1&filter=" + filter)).as(filter).isGreaterThan(PAGE);
		}
		assertThat(total(normal, "/api/entries?size=1&filter=WATCHING")).as("WATCHING").isGreaterThanOrEqualTo(5);
		assertThat(total(normal, "/api/entries?size=1&type=SERIES")).isGreaterThan(0);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Every field state
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void everyFieldThatNeedsInputIsKnownOnMostEntriesMissingOnThreeAndUnknownOnTwo() {
		for (String key : List.of("status", "originalTitle", "releaseDate", "description", "runtimeMinutes",
				"seriesStatus")) {
			List<Row> applicable = visibleLive().stream().filter(r -> r.needsInput().contains(key)).toList();
			Map<String, Long> states = applicable.stream().collect(Collectors.groupingBy(r -> r.state(key), Collectors.counting()));
			assertThat(states.getOrDefault("MISSING", 0L)).as(key + " MISSING").isGreaterThanOrEqualTo(3);
			assertThat(states.getOrDefault("UNKNOWN", 0L)).as(key + " UNKNOWN").isGreaterThanOrEqualTo(2);
			assertThat(states.getOrDefault("KNOWN", 0L)).as(key + " KNOWN").isGreaterThan(applicable.size() / 2);
		}
	}

	@Test
	void everyFieldWithoutNeedsInputIsEmptyOnSomeEntriesAndFilledOnOthers() {
		String live = "from entry e where " + VISIBLE_LIVE;
		Map<String, String> empty = new LinkedHashMap<>();
		empty.put("poster", "select count(*) " + live + " and e.poster_path is null");
		empty.put("tmdbId", "select count(*) " + live + " and e.tmdb_id is null");
		empty.put("trailer", "select count(*) " + live + " and e.trailer_key is null");
		empty.put("composer", "select count(*) " + live + " and e.composer_id is null");
		empty.put("tags", "select count(*) " + live + " and not exists (select 1 from entry_tag t where t.entry_id = e.id)");
		empty.put("genres", "select count(*) " + live + " and not exists (select 1 from entry_genre g where g.entry_id = e.id)");
		empty.put("cast", "select count(*) " + live + " and not exists (select 1 from entry_cast c where c.entry_id = e.id)");
		// step 20: directors of movies, creators of series
		empty.put("director", "select count(*) " + live + " and e.type = 'MOVIE'"
				+ " and not exists (select 1 from entry_director d where d.entry_id = e.id)");
		empty.put("creator", "select count(*) " + live + " and e.type = 'SERIES'"
				+ " and not exists (select 1 from entry_creator c where c.entry_id = e.id)");
		// step 21: studios, networks of series
		empty.put("studio", "select count(*) " + live + " and not exists (select 1 from entry_studio s where s.entry_id = e.id)");
		empty.put("network", "select count(*) " + live + " and e.type = 'SERIES'"
				+ " and not exists (select 1 from entry_network n where n.entry_id = e.id)");
		int all = visibleLive().size();
		empty.forEach((key, sql) -> assertThat(count(sql)).as(key + " empty").isBetween(1, all - 1));
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Tasks
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void tasks() throws Exception {
		List<Row> tasks = visibleLive().stream().filter(Row::hasTask).toList();
		assertThat(tasks.size()).as("visible entries with open tasks").isGreaterThanOrEqualTo(15);
		assertThat(tasks.stream().anyMatch(r -> r.missing().size() == 1)).as("missing one field").isTrue();
		assertThat(tasks.stream().anyMatch(r -> r.missing().size() >= 3)).as("missing three or more").isTrue();
		assertThat(tasks.stream().anyMatch(r -> r.missing().size() == r.needsInput().size()))
			.as("an imported bare entry: every needs-input field missing")
			.isTrue();
		assertThat(tasks.stream().anyMatch(r -> r.type().equals("MOVIE") && r.missing().equals(Set.of("runtimeMinutes"))))
			.as("a movie whose only missing field is the runtime")
			.isTrue();
		assertThat(tasks.stream().anyMatch(r -> r.type().equals("SERIES") && r.missing().equals(Set.of("seriesStatus"))))
			.as("a series whose only missing field is the airing status")
			.isTrue();
		assertThat(tasks.stream().filter(r -> r.tmdbId() != null).count()).as("tasks with a TMDB id").isGreaterThanOrEqualTo(3);
		assertThat(tasks.stream().anyMatch(r -> r.needsInput().stream().anyMatch(k -> r.state(k).equals("UNKNOWN"))))
			.as("both MISSING and UNKNOWN fields")
			.isTrue();
		assertThat(hiddenLive().stream().filter(Row::hasTask).count()).as("hidden entries with tasks")
			.isGreaterThanOrEqualTo(4);
		assertThat(rows.stream().filter(r -> r.trashed() && r.hasTask()).count()).as("trashed entries with MISSING fields")
			.isGreaterThanOrEqualTo(2);

		// the app counts the same tasks: the live ones of each mode, never a trashed entry
		assertThat(total(normal, "/api/tasks?size=1")).isEqualTo(tasks.size());
		assertThat(total(full, "/api/tasks?size=1"))
			.isEqualTo(rows.stream().filter(r -> r.live() && r.hasTask()).count());
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Watch data
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void movieWatchData() {
		String movies = "from entry e where " + VISIBLE_LIVE + " and e.type = 'MOVIE' and e.status = 'WATCHED'";
		assertThat(count("select count(*) " + movies
				+ " and not exists (select 1 from watch_event w where w.entry_id = e.id)")).as("watched by hand, no event")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) " + movies
				+ " and (select count(*) from watch_event w where w.entry_id = e.id) = 1")).as("one event")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) " + movies
				+ " and (select count(*) from watch_event w where w.entry_id = e.id) >= 2")).as("rewatches")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from watch_event w join entry e on e.id = w.entry_id where " + VISIBLE_LIVE
				+ " and w.note is not null")).as("events with a note").isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) " + movies
				+ " and (select max(w.watched_on) - min(w.watched_on) from watch_event w where w.entry_id = e.id) >= 1095"))
			.as("a rewatch years apart")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) " + movies + " and exists (select 1 from watch_event w where w.entry_id = e.id"
				+ " and w.watched_on > e.release_date + 3650)")).as("last watched far from the release date")
			.isGreaterThanOrEqualTo(1);
	}

	@Test
	void seriesSeasonsAndWatchthroughs() {
		String series = "from entry e where " + VISIBLE_LIVE + " and e.type = 'SERIES'";
		assertThat(count("select min(c) from (select count(*) c from series_season s join entry e on e.id = s.entry_id"
				+ " where " + VISIBLE_LIVE + " group by s.entry_id) x")).as("fewest seasons").isEqualTo(1);
		assertThat(count("select max(c) from (select count(*) c from series_season s join entry e on e.id = s.entry_id"
				+ " where " + VISIBLE_LIVE + " group by s.entry_id) x")).as("most seasons").isGreaterThanOrEqualTo(10);
		assertThat(count("select count(*) " + series + " and (select count(distinct s.episode_count) from series_season s"
				+ " where s.entry_id = e.id) > 1")).as("uneven episode counts").isGreaterThanOrEqualTo(3);
		assertThat(count("select count(*) " + series + " and not exists (select 1 from series_season s where s.entry_id = e.id)"))
			.as("series without season data")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from watchthrough w join entry e on e.id = w.entry_id where " + VISIBLE_LIVE
				+ " and w.current_season is not null and not exists (select 1 from series_season s where s.entry_id = e.id)"))
			.as("free progress without season data")
			.isGreaterThanOrEqualTo(1);

		String open = "from watchthrough w join entry e on e.id = w.entry_id where " + VISIBLE_LIVE
				+ " and w.status = 'IN_PROGRESS'";
		assertThat(count("select count(*) " + open)).as("IN_PROGRESS").isGreaterThanOrEqualTo(5);
		assertThat(count("select count(*) " + open + " and w.current_season = 1 and w.current_episode = 1")).as("at the start")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) " + open + " and exists (select 1 from series_season s where s.entry_id = e.id"
				+ " and s.season_number = w.current_season and w.current_episode > 1 and w.current_episode < s.episode_count)"))
			.as("mid-season")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) " + open + " and exists (select 1 from series_season s where s.entry_id = e.id"
				+ " and s.season_number = w.current_season and w.current_episode = s.episode_count)"))
			.as("at the last episode of a season")
			.isGreaterThanOrEqualTo(1);
		for (String status : List.of("FINISHED", "ABANDONED")) {
			assertThat(count("select count(*) from watchthrough w join entry e on e.id = w.entry_id where " + VISIBLE_LIVE
					+ " and w.status = ?", status)).as(status).isGreaterThanOrEqualTo(1);
		}
		assertThat(count("select count(*) " + series + " and exists (select 1 from watchthrough w where w.entry_id = e.id"
				+ " and w.status = 'FINISHED') and exists (select 1 from watchthrough w where w.entry_id = e.id"
				+ " and w.status = 'IN_PROGRESS')")).as("a finished and a later open watchthrough")
			.isGreaterThanOrEqualTo(1);
		assertThat(jdbc.queryForList("select distinct series_status from entry e where " + VISIBLE_LIVE
				+ " and series_status is not null", String.class))
			.as("every series status")
			.containsExactlyInAnyOrder("RETURNING", "ENDED", "CANCELED", "IN_PRODUCTION");
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Values for search and sorting
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void valuesForSearchAndSorting() {
		String live = "from entry e where " + VISIBLE_LIVE;
		assertThat(count("select count(distinct floor(extract(year from e.release_date) / 10)) " + live))
			.as("decades")
			.isGreaterThanOrEqualTo(8);
		assertThat(count("select count(*) from (select 1 " + live
				+ " and e.release_date is not null group by extract(year from e.release_date) having count(*) >= 3) y"))
			.as("a year several entries share")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from (select 1 " + live
				+ " and e.release_date is not null group by e.release_date having count(*) >= 2) d")).as("same-day releases")
			.isGreaterThanOrEqualTo(2);
		assertThat(count("select min(runtime_minutes) " + live)).as("shortest runtime").isLessThan(90);
		assertThat(count("select max(runtime_minutes) " + live)).as("longest runtime").isGreaterThan(180);
		assertThat(count("select count(*) " + live + " and e.original_title <> e.title")).as("different original title")
			.isGreaterThanOrEqualTo(10);
		assertThat(count("select count(*) " + live + " and e.original_title = e.title")).as("equal original title")
			.isGreaterThanOrEqualTo(10);
		assertThat(count("select count(*) " + live + " and length(e.description) >= 400")).as("long descriptions")
			.isGreaterThanOrEqualTo(5);
		assertThat(count("select count(*) " + live + " and length(e.description) < 60")).as("short descriptions")
			.isGreaterThanOrEqualTo(3);
		assertThat(count("select count(*) " + live + " and e.title ~ '^(The|A|An) '")).as("leading article")
			.isGreaterThanOrEqualTo(2);
		assertThat(count("select count(*) " + live + " and e.title ~ '^[0-9]'")).as("leading digit").isGreaterThanOrEqualTo(2);
		assertThat(count("select count(*) " + live + " and e.title ~ '[^ -~]'")).as("umlaut or accent")
			.isGreaterThanOrEqualTo(3);
		assertThat(count("select count(*) from entry a join entry b on lower(a.title) = lower(b.title) and a.type = 'MOVIE'"
				+ " and b.type = 'SERIES' where not a.hidden and a.deleted_at is null and not b.hidden and b.deleted_at is null"))
			.as("a movie and a series with the same title")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from (select 1 " + live + " and e.tmdb_id is not null group by e.tmdb_id, e.type"
				+ " having count(*) >= 2) t")).as("the same TMDB id, visible and visible").isGreaterThanOrEqualTo(1);
	}

	@Test
	void similarTitlesForTheDuplicateCheck() {
		// pairs of visible entries whose titles the duplicate check calls (nearly) the same: found from either side
		Set<Set<UUID>> pairs = new HashSet<>();
		for (var row : jdbc.queryForList("select id, title, type from entry e where " + VISIBLE_LIVE)) {
			for (SimilarEntry s : entryService.similar(SessionContext.NORMAL, (String) row.get("title"), null, null)) {
				UUID self = (UUID) row.get("id");
				if (!s.id().equals(self) && s.score() >= 0.6 && !s.sameTmdbId()) {
					pairs.add(Set.of(self, s.id()));
				}
			}
		}
		assertThat(pairs.size()).as("pairs of similar titles").isGreaterThanOrEqualTo(2);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Labels, composers, actors, pictures
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void labels() throws Exception {
		for (String kind : List.of("tag", "genre")) {
			assertThat(count("select count(distinct l.id) from " + kind + " l join entry_" + kind + " j on j." + kind
					+ "_id = l.id join entry e on e.id = j.entry_id where not l.hidden and " + VISIBLE_LIVE))
				.as("visible " + kind + "s in use")
				.isGreaterThanOrEqualTo(12);
		}
		String perTag = "select count(*) c from entry_tag j join tag t on t.id = j.tag_id join entry e on e.id = j.entry_id"
				+ " where not t.hidden and " + VISIBLE_LIVE + " group by t.id";
		assertThat(count("select max(c) from (" + perTag + ") x")).as("a tag many entries use").isGreaterThanOrEqualTo(10);
		assertThat(count("select count(*) from (" + perTag + ") x where c = 1")).as("a tag one entry uses")
			.isGreaterThanOrEqualTo(1);
		String used = "select 1 from entry_tag j join entry e on e.id = j.entry_id where j.tag_id = t.id and ";
		assertThat(count("select count(*) from tag t where not t.hidden and exists (" + used + "e.deleted_at is not null)"
				+ " and not exists (" + used + "e.deleted_at is null)")).as("a tag only a trashed entry uses")
			.isGreaterThanOrEqualTo(1);
		String onlyTrashedTag = jdbc.queryForObject("select t.name from tag t where not t.hidden and exists (" + used
				+ "e.deleted_at is not null) and not exists (" + used + "e.deleted_at is null) limit 1", String.class);
		assertThat(names(normal, "/api/tags?limit=500")).as("not offered in normal mode").doesNotContain(onlyTrashedTag);
		String perEntry = "select (select count(*) from entry_tag j where j.entry_id = e.id) c from entry e where "
				+ VISIBLE_LIVE;
		assertThat(count("select count(*) from (" + perEntry + ") x where c = 0")).as("entries without a tag")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from (" + perEntry + ") x where c = 1")).as("entries with one tag")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from (" + perEntry + ") x where c >= 3")).as("entries with many tags")
			.isGreaterThanOrEqualTo(1);
	}

	/**
	 * Step 21 (plan.md → Feature 12 "Export and import"): studios and networks on entries with none, one and several,
	 * with and without a TMDB id; a hidden studio and network on visible and on hidden entries, a studio only hidden
	 * entries carry, one only a trashed entry carries; networks on series only.
	 */
	@Test
	void studiosAndNetworks() throws Exception {
		for (String kind : List.of("studio", "network")) {
			String per = "select (select count(*) from entry_" + kind + " j join " + kind + " l on l.id = j." + kind
					+ "_id where j.entry_id = e.id and not l.hidden) c from entry e where " + VISIBLE_LIVE
					+ (kind.equals("network") ? " and e.type = 'SERIES'" : "");
			assertThat(count("select count(*) from (" + per + ") x where c = 0")).as(kind + ": none").isPositive();
			assertThat(count("select count(*) from (" + per + ") x where c = 1")).as(kind + ": one").isPositive();
			assertThat(count("select count(*) from (" + per + ") x where c >= 2")).as(kind + ": several").isPositive();
			String idColumn = kind.equals("studio") ? "tmdb_company_id" : "tmdb_network_id";
			assertThat(count("select count(*) from " + kind + " where " + idColumn + " is null")).as(kind + ": typed")
				.isPositive();
			assertThat(count("select count(*) from " + kind + " where " + idColumn + " is not null")).as(kind + ": TMDB")
				.isPositive();
			String on = "exists (select 1 from entry_" + kind + " j join entry e on e.id = j.entry_id where j." + kind
					+ "_id = l.id and ";
			assertThat(count("select count(*) from " + kind + " l where l.hidden and " + on + VISIBLE_LIVE + ") and " + on
					+ HIDDEN_LIVE + ")")).as("a hidden " + kind + " on visible and on hidden entries").isEqualTo(1);
		}
		assertThat(count("select count(*) from entry_network n join entry e on e.id = n.entry_id where e.type <> 'SERIES'"))
			.as("networks on series only").isZero();
		String uses = "select 1 from entry_studio j join entry e on e.id = j.entry_id where j.studio_id = s.id and ";
		String onlyHidden = "from studio s where not s.hidden and exists (" + uses + "e.hidden) and not exists (" + uses
				+ "not e.hidden)";
		String onlyTrashed = "from studio s where not s.hidden and exists (" + uses + "e.deleted_at is not null)"
				+ " and not exists (" + uses + "e.deleted_at is null)";
		assertThat(count("select count(*) " + onlyHidden)).as("a studio only hidden entries carry").isPositive();
		assertThat(count("select count(*) " + onlyTrashed)).as("a studio only a trashed entry carries").isPositive();
		assertThat(names(normal, "/api/studios?limit=500")).doesNotContain(
				jdbc.queryForObject("select s.name " + onlyHidden + " limit 1", String.class),
				jdbc.queryForObject("select s.name " + onlyTrashed + " limit 1", String.class),
				jdbc.queryForObject("select name from studio where hidden limit 1", String.class));
		assertThat(names(normal, "/api/networks?limit=500"))
			.doesNotContain(jdbc.queryForObject("select name from network where hidden limit 1", String.class));
	}

	@Test
	void composers() throws Exception {
		assertThat(count("select count(distinct e.composer_id) from entry e where " + VISIBLE_LIVE)).as("composers in use")
			.isGreaterThanOrEqualTo(8);
		assertThat(count("select count(*) from (select 1 from entry e where " + VISIBLE_LIVE
				+ " and e.composer_id is not null group by e.composer_id having count(*) >= 2) c")).as("on several entries")
			.isGreaterThanOrEqualTo(1);
		String only = "from composer c where exists (select 1 from entry e where e.composer_id = c.id and e.deleted_at is not null)"
				+ " and not exists (select 1 from entry e where e.composer_id = c.id and e.deleted_at is null)";
		assertThat(count("select count(*) " + only)).as("a composer only trashed entries use").isGreaterThanOrEqualTo(1);
		assertThat(names(normal, "/api/composers?limit=500")).doesNotContain(
				jdbc.queryForObject("select c.name " + only + " limit 1", String.class));
	}

	/**
	 * Step 20 (plan.md → Feature 11): directors on movies and creators on series, some lists of two, some empty, some
	 * filmmakers on several entries and in both lists, one only hidden entries name, one only trashed ones.
	 */
	@Test
	void directorsAndCreators() throws Exception {
		for (String list : List.of("entry_director", "entry_creator")) {
			assertThat(count("select count(distinct l.filmmaker_id) from " + list + " l join entry e on e.id = l.entry_id"
					+ " where " + VISIBLE_LIVE)).as(list + ": people in use").isGreaterThanOrEqualTo(6);
			assertThat(count("select count(*) from (select l.entry_id from " + list + " l join entry e on e.id = l.entry_id"
					+ " where " + VISIBLE_LIVE + " group by l.entry_id having count(*) >= 2) x")).as(list + ": lists of two")
				.isGreaterThanOrEqualTo(1);
		}
		assertThat(count("select count(*) from entry_director d join entry e on e.id = d.entry_id where e.type <> 'MOVIE'"))
			.as("directors on movies only").isZero();
		assertThat(count("select count(*) from entry_creator c join entry e on e.id = c.entry_id where e.type <> 'SERIES'"))
			.as("creators on series only").isZero();
		String uses = "(select l.filmmaker_id, l.entry_id from entry_director l union all"
				+ " select l.filmmaker_id, l.entry_id from entry_creator l) u join entry e on e.id = u.entry_id";
		assertThat(count("select count(*) from (select u.filmmaker_id from " + uses + " where " + VISIBLE_LIVE
				+ " group by u.filmmaker_id having count(*) >= 3) x")).as("on several entries").isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from filmmaker f where exists (select 1 from entry_director d where"
				+ " d.filmmaker_id = f.id) and exists (select 1 from entry_creator c where c.filmmaker_id = f.id)"))
			.as("a director who is also a creator").isGreaterThanOrEqualTo(1);
		String onlyHidden = "from filmmaker f where exists (select 1 from " + uses + " where u.filmmaker_id = f.id)"
				+ " and not exists (select 1 from " + uses + " where u.filmmaker_id = f.id and not e.hidden)";
		assertThat(count("select count(*) " + onlyHidden)).as("a filmmaker only hidden entries name")
			.isGreaterThanOrEqualTo(1);
		String onlyTrashed = "from filmmaker f where exists (select 1 from " + uses + " where u.filmmaker_id = f.id)"
				+ " and not exists (select 1 from " + uses + " where u.filmmaker_id = f.id and e.deleted_at is null)";
		assertThat(count("select count(*) " + onlyTrashed)).as("a filmmaker only trashed entries name")
			.isGreaterThanOrEqualTo(1);
		List<String> offered = names(normal, "/api/filmmakers?limit=500");
		assertThat(offered).doesNotContain(jdbc.queryForObject("select f.name " + onlyHidden + " limit 1", String.class),
				jdbc.queryForObject("select f.name " + onlyTrashed + " limit 1", String.class));
	}

	@Test
	void actorsAndRoles() {
		String onVisible = "exists (select 1 from entry_cast r join entry e on e.id = r.entry_id where r.person_id = p.id and "
				+ VISIBLE_LIVE + ")";
		assertThat(count("select count(*) from person p where not p.hidden and " + onVisible)).as("actors in normal mode")
			.isGreaterThanOrEqualTo(30);
		assertThat(count("select count(*) from (select r.person_id from entry_cast r join entry e on e.id = r.entry_id where "
				+ VISIBLE_LIVE + " group by r.person_id having count(distinct r.entry_id) >= 3) x")).as("actors in several entries")
			.isGreaterThanOrEqualTo(10);
		String shown = "select count(*) from person p where not p.hidden and " + onVisible;
		assertThat(count(shown + " and p.picture_url is not null")).as("with a picture URL").isGreaterThanOrEqualTo(1);
		assertThat(count(shown + " and p.picture_url is null and p.tmdb_profile_path is null")).as("no picture at all")
			.isGreaterThanOrEqualTo(1);
		assertThat(count(shown + " and p.picture_url is null and p.tmdb_profile_path is not null"))
			.as("TMDB profile path only")
			.isGreaterThanOrEqualTo(1);
		// step 25: the Tasks page's actor section shows (several actor picture tasks), and one picture is left empty
		assertThat(count(shown + " and p.picture_url is null and not p.picture_unknown")).as("actor picture tasks")
			.isGreaterThanOrEqualTo(3);
		assertThat(count(shown + " and p.picture_unknown")).as("a picture left empty").isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from person p where p.hidden and p.picture_url is null and not p.picture_unknown and "
				+ onVisible.replace(VISIBLE_LIVE, "e.deleted_at is null"))).as("a hidden actor's picture task (full mode)")
			.isGreaterThanOrEqualTo(1);
		String roles = "select count(*) from entry_cast r join entry e on e.id = r.entry_id where " + VISIBLE_LIVE;
		assertThat(count(roles + " and r.character_name is null")).as("role without a character").isGreaterThanOrEqualTo(1);
		assertThat(count(roles + " and r.character_name is not null")).as("role with a character").isGreaterThanOrEqualTo(1);
		assertThat(count(roles + " and r.voice")).as("voice roles").isGreaterThanOrEqualTo(1);
		assertThat(count(roles + " and r.episode_count is not null and e.type = 'SERIES'")).as("series roles with episodes")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from (select r.entry_id, r.person_id from entry_cast r join entry e on e.id = r.entry_id"
				+ " where " + VISIBLE_LIVE + " group by r.entry_id, r.person_id having count(*) >= 2) x"))
			.as("one actor, two characters on one entry")
			.isGreaterThanOrEqualTo(1);
		// step 31: the entry page's Cast tab shows such an actor once, on a movie and on a series (both visible actors)
		for (String type : List.of("MOVIE", "SERIES")) {
			assertThat(count("select count(*) from (select r.entry_id, r.person_id from entry_cast r join entry e on e.id = r.entry_id"
					+ " join person p on p.id = r.person_id where " + VISIBLE_LIVE + " and not p.hidden and e.type = '" + type
					+ "' group by r.entry_id, r.person_id having count(*) >= 2) x"))
				.as("a visible actor with two roles on a visible " + type)
				.isGreaterThanOrEqualTo(1);
		}
		assertThat(count("select count(*) from (select r.entry_id from entry_cast r join entry e on e.id = r.entry_id where "
				+ VISIBLE_LIVE + " group by r.entry_id having count(*) > 20) x")).as("an entry with more than 20 roles")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from entry e where " + VISIBLE_LIVE
				+ " and not exists (select 1 from entry_cast r where r.entry_id = e.id)")).as("entries without roles")
			.isGreaterThanOrEqualTo(1);
	}

	@Test
	void postersAndTrailers() {
		int all = visibleLive().size();
		int posters = count("select count(*) from entry e where " + VISIBLE_LIVE + " and e.poster_path is not null");
		assertThat(posters).as("most entries have a poster").isGreaterThan(all / 2).isLessThan(all);
		int trailers = count("select count(*) from entry e where " + VISIBLE_LIVE + " and e.trailer_key is not null");
		assertThat(trailers).as("trailers on about half").isBetween(all * 3 / 10, all * 7 / 10);
	}

	/** Step 29 (plan.md → Feature 21 "Export, import, hidden mode, demo"): both players show up in the demo. */
	@Test
	void dailymotionTrailersInTheDemo() {
		assertThat(count("select count(*) from entry e where " + VISIBLE_LIVE + " and e.trailer_key like 'dailymotion:%'"))
			.as("a visible live entry with a Dailymotion trailer")
			.isPositive();
		assertThat(count("select count(*) from entry e where " + HIDDEN_LIVE + " and e.trailer_key like 'dailymotion:%'"))
			.as("a hidden live entry with a Dailymotion trailer")
			.isPositive();
		assertThat(count("select count(*) from entry e where " + VISIBLE_LIVE + " and e.trailer_key ~ '^[A-Za-z0-9_-]{11}$'"))
			.as("visible YouTube trailers remain")
			.isPositive();
	}

	/**
	 * Step 30 (plan.md → Feature 22, build-steps.md → 30.8; YouTube only since 30.10): a visible entry with the user's
	 * two test Shorts (so one advances to the next), a hidden one and trashed ones with some; normal mode gets the
	 * visible entry's in order and the hidden entry's as the plain 404. No Instagram Reel anywhere.
	 */
	@Test
	void shortsInTheDemo() throws Exception {
		UUID visible = jdbc.queryForObject("select e.id from entry e where " + VISIBLE_LIVE
				+ " and (select count(*) from entry_short s where s.entry_id = e.id) >= 2 limit 1", UUID.class);
		assertThat(visible).as("a visible live entry with several shorts").isNotNull();
		List<String> keys = jdbc.queryForList(
				"select video_key from entry_short where entry_id = ? order by position, id", String.class, visible);
		assertThat(keys).as("the user's test Shorts").contains("xizCjjwdhIw", "auQMz7wBCM0");
		assertThat(count("select count(*) from entry_short where video_key !~ '^[A-Za-z0-9_-]{11}$'"))
			.as("YouTube keys only")
			.isZero();
		assertThat(count("select count(*) from entry_short s join entry e on e.id = s.entry_id where " + HIDDEN_LIVE))
			.as("shorts on a hidden live entry")
			.isPositive();
		assertThat(count("select count(*) from entry_short s join entry e on e.id = s.entry_id"
				+ " where e.deleted_at is not null and not e.hidden")).as("shorts on a visible trashed entry").isPositive();
		assertThat(count("select count(*) from entry_short s join entry e on e.id = s.entry_id"
				+ " where e.deleted_at is not null and e.hidden")).as("shorts on a hidden trashed entry").isPositive();
		assertThat(count("select count(*) from entry_short where title is not null")).as("YouTube titles").isPositive();

		JsonNode list = EntryApi.ok(api.get(normal, "/api/entries/" + visible + "/shorts"));
		assertThat(StreamSupport.stream(list.spliterator(), false).map(s -> s.get("video").asString()).toList())
			.isEqualTo(keys);
		UUID hidden = jdbc.queryForObject("select e.id from entry e where " + HIDDEN_LIVE
				+ " and exists (select 1 from entry_short s where s.entry_id = e.id) limit 1", UUID.class);
		assertThat(api.get(normal, "/api/entries/" + hidden + "/shorts").getStatus()).isEqualTo(404);
		assertThat(EntryApi.ok(api.get(full, "/api/entries/" + hidden + "/shorts")).size()).isPositive();
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Collections (step 28, plan.md → Feature 20 "Demo seed")
	// ---------------------------------------------------------------------------------------------------------------

	/** The collections a session sees, by id, as {@code GET /api/collections} lists them. */
	private Map<UUID, JsonNode> collectionsOf(Cookie session) throws Exception {
		Map<UUID, JsonNode> byId = new LinkedHashMap<>();
		EntryApi.ok(api.get(session, "/api/collections"))
			.forEach(c -> byId.put(UUID.fromString(c.get("id").asString()), c));
		return byId;
	}

	private static List<UUID> parentIds(JsonNode collection) {
		return StreamSupport.stream(collection.get("parentIds").spliterator(), false)
			.map(p -> UUID.fromString(p.asString()))
			.toList();
	}

	/** The ids of the collections an entry's Collections tab shows the session. */
	private Set<UUID> tabOf(Cookie session, UUID entry) throws Exception {
		JsonNode tab = EntryApi.ok(api.get(session, "/api/entries/" + entry + "/collections"));
		return StreamSupport.stream(tab.spliterator(), false)
			.map(c -> UUID.fromString(c.get("id").asString()))
			.collect(Collectors.toSet());
	}

	/** The first column of the query's rows; fails by {@code what} when the seed has no such row. */
	private List<UUID> some(String what, String sql) {
		List<UUID> ids = jdbc.queryForList(sql, UUID.class);
		assertThat(ids).as(what).isNotEmpty();
		return ids;
	}

	@Test
	void collections() throws Exception {
		assertThat(count("select count(*) from collection")).as("collections in the seed").isGreaterThanOrEqualTo(10);
		Map<UUID, JsonNode> inNormal = collectionsOf(normal);
		Map<UUID, JsonNode> inFull = collectionsOf(full);

		// kept apart, on every row (trashed members included)
		assertThat(count("select count(*) from collection_entry m join collection c on c.id = m.collection_id"
				+ " join entry e on e.id = m.entry_id where e.hidden and not c.hidden"))
			.as("hidden entries in a normal collection").isZero();
		assertThat(count("select count(*) from collection_child l join collection p on p.id = l.parent_id"
				+ " join collection c on c.id = l.child_id where p.hidden <> c.hidden"))
			.as("links between a hidden and a normal collection").isZero();

		// normal mode: exactly full mode's normal collections, each looking the same in both
		Set<UUID> normalInFull = inFull.keySet().stream().filter(id -> !inFull.get(id).get("hidden").asBoolean())
			.collect(Collectors.toSet());
		assertThat(inNormal.keySet()).isNotEmpty().containsExactlyInAnyOrderElementsOf(normalInFull);
		inNormal.forEach((id, seen) -> {
			assertThat(seen.has("hidden")).isFalse();
			for (String property : List.of("name", "parentIds", "topLevel", "memberCount", "childCount", "entryCount",
					"cover")) {
				assertThat(seen.get(property)).as(seen.get("name").asString() + " " + property)
					.isNotNull()
					.isEqualTo(inFull.get(id).get(property));
			}
		});

		// the counts shown are the entry list's totals, in both modes
		for (Cookie session : List.of(normal, full)) {
			for (var c : collectionsOf(session).entrySet()) {
				String name = c.getValue().get("name").asString();
				assertThat(total(session, "/api/collections/" + c.getKey() + "/entries?size=1")).as("entries of " + name)
					.isEqualTo(c.getValue().get("entryCount").asInt());
				assertThat(c.getValue().get("memberCount").asInt()).as("members of " + name)
					.isEqualTo(c.getValue().get("childCount").asInt() + c.getValue().get("entryCount").asInt());
			}
		}

		// three levels, with entries directly on the top one and two sub-collections under it
		assertThat(inNormal.entrySet().stream().anyMatch(top -> top.getValue().get("topLevel").asBoolean()
				&& top.getValue().get("entryCount").asInt() > 0 && top.getValue().get("childCount").asInt() >= 2
				&& inNormal.entrySet().stream().anyMatch(middle -> parentIds(middle.getValue()).contains(top.getKey())
						&& inNormal.values().stream().anyMatch(c -> parentIds(c).contains(middle.getKey())))))
			.as("a saga of three levels").isTrue();
		assertThat(inNormal.values().stream().anyMatch(c -> parentIds(c).size() >= 2)).as("two visible parents").isTrue();
		assertThat(inNormal.values().stream()
			.anyMatch(c -> c.get("childCount").asInt() >= 2 && c.get("entryCount").asInt() == 0))
			.as("a collection holding only sub-collections").isTrue();
		// step 28.15 (review note 18): a normal collection of more than one page (25), so its page shows the paginator
		var big = inNormal.entrySet().stream().filter(c -> c.getValue().get("entryCount").asInt() > 25).findFirst();
		assertThat(big).as("a collection with more than 25 visible entries").isPresent();
		JsonNode firstPage = EntryApi.ok(api.get(normal, "/api/collections/" + big.get().getKey() + "/entries"));
		assertThat(firstPage.get("items").size()).isEqualTo(25);
		assertThat(firstPage.get("total").asInt()).isGreaterThan(25);

		// hidden: a top-level collection with a normal and a hidden entry, a sub-collection under a hidden parent
		String member = "exists (select 1 from collection_entry m join entry e on e.id = m.entry_id"
				+ " where m.collection_id = c.id and e.deleted_at is null and ";
		some("a hidden top-level collection with a normal and a hidden entry",
				"select c.id from collection c where c.hidden and not exists (select 1 from collection_child l"
						+ " where l.child_id = c.id) and " + member + "e.hidden) and " + member + "not e.hidden)");
		some("a hidden sub-collection under a hidden parent",
				"select c.id from collection c where c.hidden and exists (select 1 from collection_child l"
						+ " join collection p on p.id = l.parent_id where l.child_id = c.id and p.hidden)");
		for (UUID id : some("hidden collections", "select id from collection where hidden")) {
			assertThat(inFull).containsKey(id);
			assertThat(inNormal).doesNotContainKey(id);
			assertThat(api.get(normal, "/api/collections/" + id).getStatus()).isEqualTo(404);
		}

		// the entry page's tab: a visible entry in several normal collections
		String inCollection = "exists (select 1 from collection_entry m join collection c on c.id = m.collection_id"
				+ " where m.entry_id = e.id and ";
		String entries = "select e.id from entry e where " + VISIBLE_LIVE + " and ";
		UUID several = some("an entry in several collections", "select e.id from entry e join collection_entry m"
				+ " on m.entry_id = e.id join collection c on c.id = m.collection_id where " + VISIBLE_LIVE
				+ " and not c.hidden group by e.id having count(*) >= 2").getFirst();
		assertThat(tabOf(normal, several)).hasSizeGreaterThanOrEqualTo(2);
		// a normal entry in a normal and in a hidden collection: normal mode's tab shows only the normal one
		UUID both = some("a normal entry in a normal and a hidden collection",
				entries + inCollection + "c.hidden) and " + inCollection + "not c.hidden)")
			.getFirst();
		assertThat(tabOf(normal, both)).isNotEmpty().isSubsetOf(inNormal.keySet());
		assertThat(tabOf(full, both)).containsAll(tabOf(normal, both)).hasSizeGreaterThan(tabOf(normal, both).size());
		// an entry only in hidden collections: no tab in normal mode
		UUID onlyHidden = some("an entry only in hidden collections",
				entries + inCollection + "c.hidden) and not " + inCollection + "not c.hidden)")
			.getFirst();
		assertThat(tabOf(normal, onlyHidden)).isEmpty();
		assertThat(tabOf(full, onlyHidden)).isNotEmpty();
		// a visible entry in none
		UUID none = some("a visible entry in no collection",
				entries + "not exists (select 1 from collection_entry m where m.entry_id = e.id)")
			.getFirst();
		assertThat(tabOf(normal, none)).isEmpty();
		assertThat(tabOf(full, none)).isEmpty();

		// a normal collection with a trashed member beside live ones: the trashed one is not counted
		String trashedMember = "exists (select 1 from collection_entry m join entry e on e.id = m.entry_id"
				+ " where m.collection_id = c.id and e.deleted_at is not null)";
		UUID withTrashed = some("a normal collection with a trashed member", "select c.id from collection c"
				+ " where not c.hidden and " + trashedMember + " and " + member + "true)").getFirst();
		int liveMembers = count("select count(*) from collection_entry m join entry e on e.id = m.entry_id"
				+ " where m.collection_id = ? and e.deleted_at is null", withTrashed);
		assertThat(count("select count(*) from collection_entry where collection_id = ?", withTrashed))
			.isGreaterThan(liveMembers);
		assertThat(inNormal.get(withTrashed).get("entryCount").asInt()).isEqualTo(liveMembers);
		assertThat(inFull.get(withTrashed).get("entryCount").asInt()).isEqualTo(liveMembers);

		// a collection whose only entry is in the trash: absent in both modes, back after the restore
		List<UUID> onlyTrashed = some("a collection whose only entry is in the trash",
				"select c.id from collection c where not c.hidden and not exists (select 1 from collection_child l"
						+ " where l.parent_id = c.id) and (select count(*) from collection_entry m"
						+ " where m.collection_id = c.id) = 1 and " + trashedMember);
		assertThat(onlyTrashed).hasSize(DemoSeedTest.COLLECTIONS_TRASHED_ONLY);
		UUID gone = onlyTrashed.getFirst();
		UUID trashed = jdbc.queryForObject("select entry_id from collection_entry where collection_id = ?", UUID.class,
				gone);
		assertThat(inNormal).doesNotContainKey(gone);
		assertThat(inFull).doesNotContainKey(gone);
		for (Cookie session : List.of(normal, full)) {
			assertThat(api.get(session, "/api/collections/" + gone).getStatus()).isEqualTo(404);
		}
		// it is the only one full mode doesn't list
		assertThat(inFull).hasSize(count("select count(*) from collection") - 1);
		assertThat(api.post(full, "/api/trash/" + trashed + "/restore").getStatus()).isEqualTo(200);
		try {
			assertThat(collectionsOf(normal)).containsKey(gone);
			assertThat(collectionsOf(full)).containsKey(gone);
		}
		finally {
			// back into the trash for the other tests of this class (not a removal: the collection stays)
			assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		}
		assertThat(collectionsOf(full)).doesNotContainKey(gone);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Hidden data: Normal and Full differ in every place
	// ---------------------------------------------------------------------------------------------------------------

	@Test
	void hiddenEntriesHaveTheSameVarietyAsTheVisibleOnes() {
		String hidden = "from entry e where " + HIDDEN_LIVE;
		for (String type : List.of("MOVIE", "SERIES")) {
			assertThat(count("select count(*) " + hidden + " and e.type = ?", type)).as("hidden " + type)
				.isGreaterThanOrEqualTo(1);
		}
		assertThat(count("select count(*) " + hidden + " and e.status = 'WATCHED'")).as("hidden watched").isPositive();
		assertThat(count("select count(*) " + hidden + " and e.status = 'WANT_TO_WATCH'")).as("hidden watchlist").isPositive();
		assertThat(count("select count(*) " + hidden + " and exists (select 1 from watchthrough w where w.entry_id = e.id"
				+ " and w.status = 'IN_PROGRESS')")).as("hidden watching").isPositive();
		assertThat(hiddenLive().stream().filter(Row::hasTask).count()).as("hidden tasks").isGreaterThanOrEqualTo(4);
		assertThat(count("select count(*) " + hidden + " and exists (select 1 from entry_tag t where t.entry_id = e.id)"))
			.as("hidden with tags")
			.isPositive();
		assertThat(count("select count(*) " + hidden + " and exists (select 1 from entry_cast c where c.entry_id = e.id)"))
			.as("hidden with cast")
			.isPositive();
		assertThat(count("select count(*) " + hidden + " and e.composer_id is not null")).as("hidden with a composer")
			.isPositive();
		assertThat(count("select count(*) " + hidden
				+ " and exists (select 1 from entry_director d where d.entry_id = e.id)")).as("hidden with a director")
			.isPositive();
		assertThat(count("select count(*) " + hidden + " and e.trailer_key is not null")).as("hidden with a trailer")
			.isPositive();
		assertThat(count("select count(*) from entry e where e.hidden and e.deleted_at is not null")).as("hidden in the trash")
			.isGreaterThanOrEqualTo(2);
	}

	@Test
	void hiddenTagsGenresActorsAndComposers() {
		for (String kind : List.of("tag", "genre")) {
			String on = "exists (select 1 from entry_" + kind + " j join entry e on e.id = j.entry_id where j." + kind
					+ "_id = l.id and ";
			assertThat(count("select count(*) from " + kind + " l where l.hidden and " + on + VISIBLE_LIVE + ") and " + on
					+ HIDDEN_LIVE + ")")).as("hidden " + kind + "s on visible and on hidden entries")
				.isGreaterThanOrEqualTo(2);
		}
		assertThat(count("select count(*) from entry e where " + VISIBLE_LIVE
				+ " and exists (select 1 from entry_tag j join tag t on t.id = j.tag_id where j.entry_id = e.id)"
				+ " and not exists (select 1 from entry_tag j join tag t on t.id = j.tag_id where j.entry_id = e.id and not t.hidden)"))
			.as("a visible entry whose only tags are hidden")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from tag h join tag v on lower(v.name) = lower(h.name) and not v.hidden where h.hidden"))
			.as("a hidden tag named like a visible one")
			.isGreaterThanOrEqualTo(1);
		String roles = "exists (select 1 from entry_cast r join entry e on e.id = r.entry_id where r.person_id = p.id and ";
		assertThat(count("select count(*) from person p where p.hidden and " + roles + VISIBLE_LIVE + ") and " + roles
				+ HIDDEN_LIVE + ")")).as("hidden actors with roles on visible and on hidden entries")
			.isGreaterThanOrEqualTo(2);
		assertThat(count("select count(*) from person p where not p.hidden and exists (select 1 from entry_cast r where r.person_id = p.id)"
				+ " and not exists (select 1 from entry_cast r join entry e on e.id = r.entry_id where r.person_id = p.id and not e.hidden)"))
			.as("a visible actor whose roles are only on hidden entries")
			.isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from composer c where exists (select 1 from entry e where e.composer_id = c.id)"
				+ " and not exists (select 1 from entry e where e.composer_id = c.id and not e.hidden)"))
			.as("a composer only hidden entries use")
			.isGreaterThanOrEqualTo(1);
	}

	@Test
	void duplicatesOfHiddenEntriesAreOnlyReportedForTheVisibleOnes() {
		assertThat(count("select count(*) from entry h join entry v on v.tmdb_id = h.tmdb_id and v.type = h.type"
				+ " and not v.hidden and v.deleted_at is null where h.hidden and h.deleted_at is null"))
			.as("a hidden entry with the TMDB id of a visible one")
			.isGreaterThanOrEqualTo(1);
		List<Row> hidden = hiddenLive();
		boolean tmdbChecked = false;
		boolean similarChecked = false;
		Set<UUID> hiddenIds = rows.stream().filter(Row::hidden).map(Row::id).collect(Collectors.toSet());
		for (Row h : hidden) {
			var e = jdbc.queryForMap("select title, tmdb_id from entry where id = ?", h.id());
			List<SimilarEntry> found = entryService.similar(SessionContext.NORMAL, (String) e.get("title"), null, null);
			assertThat(found).as("normal mode finds no hidden entry").noneMatch(s -> hiddenIds.contains(s.id()));
			if (h.tmdbId() != null) {
				List<SimilarEntry> byId = entryService.similar(SessionContext.NORMAL, (String) e.get("title"),
						com.pmdb.model.enums.EntryType.valueOf(h.type()), h.tmdbId());
				assertThat(byId).noneMatch(s -> hiddenIds.contains(s.id()));
				tmdbChecked |= byId.stream().anyMatch(SimilarEntry::sameTmdbId);
			}
			similarChecked |= found.stream().anyMatch(s -> s.score() >= 0.6 && !s.sameTmdbId());
			// and full mode sees the hidden twin
		}
		assertThat(tmdbChecked).as("normal mode reports the visible entry with the hidden one's TMDB id").isTrue();
		assertThat(similarChecked).as("a hidden entry with a title similar to a visible one").isTrue();
	}

	@Test
	void hiddenEntriesAreSpreadAcrossTheSortOrdersAndPages() throws Exception {
		for (String sort : List.of("TITLE", "CREATED", "RELEASE_DATE")) {
			List<Integer> pages = new ArrayList<>();
			for (int page = 0; page < 3; page++) {
				JsonNode list = EntryApi.ok(api.get(full, "/api/entries?size=" + PAGE + "&sort=" + sort + "&page=" + page));
				int hiddenOnPage = (int) StreamSupport.stream(list.get("items").spliterator(), false)
					.filter(item -> item.get("hidden").asBoolean())
					.count();
				pages.add(hiddenOnPage);
			}
			assertThat(pages).as("hidden entries per page of 50, sorted by " + sort).allMatch(n -> n >= 1);
		}
	}

	@Test
	void trashInBothModes() throws Exception {
		assertThat(total(full, "/api/trash?size=1")).isGreaterThanOrEqualTo(8);
		long hiddenTrash = rows.stream().filter(r -> r.trashed() && r.hidden()).count();
		assertThat(hiddenTrash).isGreaterThanOrEqualTo(2);
		assertThat(total(normal, "/api/trash?size=1")).isEqualTo(total(full, "/api/trash?size=1") - hiddenTrash);
		assertThat(total(normal, "/api/trash?size=1")).as("visible trashed entries").isGreaterThanOrEqualTo(1);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Ranking (step 23.6, plan.md → Feature 14 "Export, import and demo"): ranked entries, unranked ones, some below 6
	// rounds, hidden ones, and entries without watch history
	// ---------------------------------------------------------------------------------------------------------------

	private static final String ELIGIBLE = "(exists (select 1 from watch_event w where w.entry_id = e.id)"
			+ " or exists (select 1 from watchthrough t where t.entry_id = e.id))";

	private int eligible(String where) {
		return count("select count(*) from entry e where " + ELIGIBLE + " and " + where);
	}

	@Test
	void ranking() throws Exception {
		assertThat(eligible(VISIBLE_LIVE + " and e.rank_rounds >= 6")).as("settled visible").isGreaterThanOrEqualTo(15);
		assertThat(eligible(VISIBLE_LIVE + " and e.rank_rounds between 1 and 5")).as("visible below 6 rounds")
			.isGreaterThanOrEqualTo(5);
		assertThat(eligible(VISIBLE_LIVE + " and e.rank_rounds = 0")).as("visible unranked").isGreaterThanOrEqualTo(5);
		assertThat(eligible(HIDDEN_LIVE + " and e.rank_rounds > 0")).as("hidden ranked").isGreaterThanOrEqualTo(3);
		assertThat(eligible(HIDDEN_LIVE + " and e.rank_rounds = 0")).as("hidden unranked").isGreaterThanOrEqualTo(1);
		assertThat(count("select count(*) from entry e where " + VISIBLE_LIVE + " and not " + ELIGIBLE))
			.as("visible entries without watch history").isGreaterThanOrEqualTo(10);
		// rounds of visible entries only, and full-mode rounds mixing hidden and visible entries
		assertThat(count("select count(*) from (select round_id from round_entry r join entry e on e.id = r.entry_id"
				+ " group by round_id having bool_and(not e.hidden)) x")).isGreaterThanOrEqualTo(20);
		assertThat(count("select count(*) from (select round_id from round_entry r join entry e on e.id = r.entry_id"
				+ " group by round_id having bool_or(e.hidden) and bool_or(not e.hidden)) x")).isGreaterThanOrEqualTo(3);
		// the library shows every kind in normal mode: scores, "Unranked", and nothing for entries without watch history
		JsonNode list = EntryApi.ok(api.get(normal, "/api/entries?size=200"));
		List<JsonNode> items = StreamSupport.stream(list.get("items").spliterator(), false).toList();
		assertThat(items.stream().filter(i -> i.has("score"))).hasSizeGreaterThanOrEqualTo(20);
		assertThat(items.stream().filter(i -> i.has("unranked"))).hasSizeGreaterThanOrEqualTo(5);
		assertThat(items.stream().filter(i -> !i.has("score") && !i.has("unranked"))).hasSizeGreaterThanOrEqualTo(10);
		// login rounds are due in both modes (build-up: some eligible entries are below 6 rounds)
		assertThat(EntryApi.ok(api.get(normal, "/api/ranking/status")).get("needsRounds").asBoolean()).isTrue();
	}

}
