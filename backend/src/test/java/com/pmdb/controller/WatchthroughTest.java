package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * Watchthroughs of series: start, progress checked against the seasons, finish, abandon, one IN_PROGRESS per series,
 * the automatic status change, "Continue watching" and the "Currently watching" filter, and the hidden filter on all
 * of it (a hidden series is a 404 in normal mode and never listed).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class WatchthroughTest {

	static final String SECRET = "zzsecret";

	/** Three seasons of 8 episodes: S2E5 is episode 13 of 24. */
	static final List<Map<String, Object>> SEASONS = List.of(Map.of("seasonNumber", 1, "episodeCount", 8),
			Map.of("seasonNumber", 2, "episodeCount", 8), Map.of("seasonNumber", 3, "episodeCount", 8));

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	private String url(UUID entry, String suffix) {
		return "/api/entries/" + entry + "/watchthroughs" + suffix;
	}

	private MockHttpServletResponse start(Cookie session, UUID entry, String json) throws Exception {
		return api.send(session, HttpMethod.POST, url(entry, ""), json);
	}

	private UUID startId(Cookie session, UUID entry, String json) throws Exception {
		MockHttpServletResponse r = start(session, entry, json);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		return UUID.fromString(read(r).get("id").asString());
	}

	private MockHttpServletResponse progress(Cookie session, UUID entry, UUID id, String json) throws Exception {
		return api.send(session, HttpMethod.PUT, url(entry, "/" + id + "/progress"), json);
	}

	private JsonNode entry(Cookie session, UUID id) throws Exception {
		return read(api.entry(session, id));
	}

	private UUID seriesWithSeasons(Cookie session, String title) throws Exception {
		return api.createId(session, series(title).with("seasons", SEASONS));
	}

	@Test
	void startingAWatchthroughSetsTheStatusAndTheWatchthroughStatus() throws Exception {
		UUID lost = seriesWithSeasons(normal, "Lost");
		assertThat(entry(normal, lost).get("status").asString()).isEqualTo("WANT_TO_WATCH");
		assertThat(entry(normal, lost).has("watchthroughStatus")).isFalse();

		MockHttpServletResponse r = start(normal, lost, "{\"currentSeason\":2,\"currentEpisode\":5}");
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode w = read(r);
		assertThat(w.get("status").asString()).isEqualTo("IN_PROGRESS");
		assertThat(w.get("startedOn").asString()).isEqualTo(LocalDate.now().toString());
		assertThat(w.has("finishedOn")).isFalse();
		// "S2E5 of 8 · 13/24 episodes"
		assertThat(w.get("currentSeason").asInt()).isEqualTo(2);
		assertThat(w.get("currentEpisode").asInt()).isEqualTo(5);
		assertThat(w.get("seasonEpisodes").asInt()).isEqualTo(8);
		assertThat(w.get("episodesWatched").asInt()).isEqualTo(13);
		assertThat(w.get("totalEpisodes").asInt()).isEqualTo(24);

		JsonNode e = entry(normal, lost);
		assertThat(e.get("status").asString()).isEqualTo("WATCHED");
		assertThat(e.get("watchthroughStatus").asString()).isEqualTo("IN_PROGRESS");
		assertThat(e.at("/fieldStates/watchthroughStatus").asString()).isEqualTo("KNOWN");
	}

	@Test
	void startingSetsWatchedFromNullAndRemovesTheUnknownMarker() throws Exception {
		UUID unknown = api.createId(normal, series("Unknown status").unknown("status"));
		assertThat(entry(normal, unknown).at("/fieldStates/status").asString()).isEqualTo("UNKNOWN");
		start(normal, unknown, null);
		assertThat(entry(normal, unknown).get("status").asString()).isEqualTo("WATCHED");
		assertThat(entry(normal, unknown).at("/fieldStates/status").asString()).isEqualTo("KNOWN");
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where entry_id = ? and field_key = 'status'",
				Integer.class, unknown)).isZero();

		UUID missing = api.createId(normal, series("Missing status"));
		api.update(normal, missing, body().missing("status"));
		assertThat(read(api.get(normal, "/api/entries?filter=STATUS_NEEDS_INPUT")).get("total").asLong()).isEqualTo(1);
		start(normal, missing, null);
		assertThat(entry(normal, missing).get("status").asString()).isEqualTo("WATCHED");
		assertThat(read(api.get(normal, "/api/entries?filter=STATUS_NEEDS_INPUT")).get("total").asLong()).isZero();
	}

	@Test
	void progressBeyondASeasonsEpisodeCountIsRejected() throws Exception {
		UUID lost = seriesWithSeasons(normal, "Lost");
		UUID w = startId(normal, lost, null);

		MockHttpServletResponse tooFar = progress(normal, lost, w, "{\"currentSeason\":2,\"currentEpisode\":9}");
		assertThat(tooFar.getStatus()).isEqualTo(400);
		assertThat(read(tooFar).at("/errors/currentEpisode").asString()).contains("8");
		MockHttpServletResponse noSeason = progress(normal, lost, w, "{\"currentSeason\":4,\"currentEpisode\":1}");
		assertThat(noSeason.getStatus()).isEqualTo(400);
		assertThat(read(noSeason).at("/errors/currentSeason").asString()).isNotBlank();
		// season and episode go together
		assertThat(read(progress(normal, lost, w, "{\"currentSeason\":2}")).at("/errors/currentEpisode").asString()).isNotBlank();
		assertThat(read(progress(normal, lost, w, "{\"currentEpisode\":2}")).at("/errors/currentSeason").asString()).isNotBlank();
		assertThat(progress(normal, lost, w, "{\"currentSeason\":1,\"currentEpisode\":0}").getStatus()).isEqualTo(400);
		// nothing was stored by the rejected calls
		assertThat(jdbc.queryForObject("select current_season from watchthrough where id = ?", Integer.class, w)).isNull();

		// the last episode of a season is valid; moving on and back is fine
		assertThat(progress(normal, lost, w, "{\"currentSeason\":2,\"currentEpisode\":8}").getStatus()).isEqualTo(200);
		MockHttpServletResponse ok = progress(normal, lost, w, "{\"currentSeason\":3,\"currentEpisode\":1}");
		assertThat(read(ok).get("episodesWatched").asInt()).isEqualTo(17);
		// both null clears the progress
		JsonNode cleared = read(progress(normal, lost, w, "{}"));
		assertThat(cleared.has("currentSeason")).isFalse();
		assertThat(cleared.has("episodesWatched")).isFalse();
		assertThat(cleared.get("totalEpisodes").asInt()).isEqualTo(24);
		// the same check applies when starting with progress
		UUID other = seriesWithSeasons(normal, "Other");
		assertThat(start(normal, other, "{\"currentSeason\":1,\"currentEpisode\":9}").getStatus()).isEqualTo(400);
		assertThat(jdbc.queryForObject("select count(*) from watchthrough where entry_id = ?", Integer.class, other)).isZero();
		assertThat(entry(normal, other).get("status").asString()).isEqualTo("WANT_TO_WATCH");
	}

	@Test
	void withoutSeasonDataProgressIsFreeButMustStillBePositive() throws Exception {
		UUID lost = api.createId(normal, series("Lost"));
		UUID w = startId(normal, lost, null);
		JsonNode ok = read(progress(normal, lost, w, "{\"currentSeason\":9,\"currentEpisode\":99}"));
		assertThat(ok.get("currentEpisode").asInt()).isEqualTo(99);
		assertThat(ok.has("totalEpisodes")).isFalse();
		assertThat(progress(normal, lost, w, "{\"currentSeason\":-1,\"currentEpisode\":1}").getStatus()).isEqualTo(400);
		assertThat(progress(normal, lost, w, "{\"currentSeason\":1,\"currentEpisode\":0}").getStatus()).isEqualTo(400);
	}

	@Test
	void onlyOneWatchthroughCanBeInProgressPerSeries() throws Exception {
		UUID lost = seriesWithSeasons(normal, "Lost");
		UUID first = startId(normal, lost, null);
		MockHttpServletResponse second = start(normal, lost, null);
		assertThat(second.getStatus()).isEqualTo(400);
		assertThat(read(second).at("/errors/status").asString()).isNotBlank();
		assertThat(jdbc.queryForObject("select count(*) from watchthrough", Integer.class)).isEqualTo(1);

		// another series is independent; after finishing, a rewatch can start
		UUID other = seriesWithSeasons(normal, "Other");
		startId(normal, other, null);
		assertThat(api.send(normal, HttpMethod.POST, url(lost, "/" + first + "/finish"), null).getStatus()).isEqualTo(200);
		UUID rewatch = startId(normal, lost, "{\"startedOn\":\"2030-01-01\"}");
		assertThat(rewatch).isNotEqualTo(first);
		JsonNode list = read(api.get(normal, url(lost, "")));
		assertThat(list.get("items").size()).isEqualTo(2);
		assertThat(list.at("/items/0/id").asString()).isEqualTo(rewatch.toString()); // newest first
		assertThat(list.get("seasons").size()).isEqualTo(3);
		assertThat(list.at("/seasons/1/episodeCount").asInt()).isEqualTo(8);
	}

	@Test
	void finishAndAbandonEndTheWatchthrough() throws Exception {
		UUID lost = seriesWithSeasons(normal, "Lost");
		UUID w = startId(normal, lost, "{\"startedOn\":\"2024-01-01\",\"currentSeason\":3,\"currentEpisode\":8}");

		// not before the start
		MockHttpServletResponse early = api.send(normal, HttpMethod.POST, url(lost, "/" + w + "/finish"),
				"{\"finishedOn\":\"2023-12-31\"}");
		assertThat(early.getStatus()).isEqualTo(400);
		assertThat(read(early).at("/errors/finishedOn").asString()).isNotBlank();

		JsonNode finished = read(api.send(normal, HttpMethod.POST, url(lost, "/" + w + "/finish"),
				"{\"finishedOn\":\"2024-02-01\"}"));
		assertThat(finished.get("status").asString()).isEqualTo("FINISHED");
		assertThat(finished.get("finishedOn").asString()).isEqualTo("2024-02-01");
		assertThat(entry(normal, lost).get("watchthroughStatus").asString()).isEqualTo("FINISHED");
		// an ended watchthrough can't change or end again
		assertThat(progress(normal, lost, w, "{\"currentSeason\":1,\"currentEpisode\":1}").getStatus()).isEqualTo(400);
		assertThat(api.send(normal, HttpMethod.POST, url(lost, "/" + w + "/abandon"), null).getStatus()).isEqualTo(400);

		UUID second = startId(normal, lost, null);
		JsonNode abandoned = read(api.send(normal, HttpMethod.POST, url(lost, "/" + second + "/abandon"), null));
		assertThat(abandoned.get("status").asString()).isEqualTo("ABANDONED");
		assertThat(abandoned.get("finishedOn").asString()).isEqualTo(LocalDate.now().toString());
		// the most recently created watchthrough decides when none is in progress
		assertThat(entry(normal, lost).get("watchthroughStatus").asString()).isEqualTo("ABANDONED");
		// the status stays WATCHED
		assertThat(entry(normal, lost).get("status").asString()).isEqualTo("WATCHED");
	}

	@Test
	void aSeriesCreatedAsWatchedWithALastWatchedDateGetsOneFinishedWatchthrough() throws Exception {
		UUID lost = api.createId(normal,
				series("Lost").known("status", "WATCHED").with("seasons", SEASONS).with("lastWatchedOn", "2000-01-01"));
		JsonNode list = read(api.get(normal, url(lost, "")));
		assertThat(list.get("items").size()).isEqualTo(1);
		JsonNode w = list.at("/items/0");
		assertThat(w.get("status").asString()).isEqualTo("FINISHED");
		assertThat(w.get("finishedOn").asString()).isEqualTo("2000-01-01");
		assertThat(w.has("startedOn")).isFalse();
		assertThat(w.has("currentSeason")).isFalse();
		assertThat(w.has("currentEpisode")).isFalse();
		JsonNode e = entry(normal, lost);
		assertThat(e.get("status").asString()).isEqualTo("WATCHED");
		assertThat(e.get("watchthroughStatus").asString()).isEqualTo("FINISHED");
		assertThat(read(api.get(normal, "/api/continue-watching")).size()).isZero();
		// a new watchthrough can still be started (none is in progress)
		assertThat(start(normal, lost, null).getStatus()).isEqualTo(201);

		// a hidden series' watchthrough stays out of normal mode
		UUID hidden = api.createId(full, series(SECRET + " series").known("status", "WATCHED")
			.with("hidden", true)
			.with("lastWatchedOn", "2000-01-01"));
		assertThat(read(api.get(full, url(hidden, ""))).get("items").size()).isEqualTo(1);
		assertThat(api.get(normal, url(hidden, "")).getStatus()).isEqualTo(404);
	}

	@Test
	void watchthroughsAreForSeriesOnlyAndOnlyReachableThroughTheirOwnEntry() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("status", "WANT_TO_WATCH"));
		MockHttpServletResponse r = start(normal, heat, null);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/type").asString()).isNotBlank();
		assertThat(entry(normal, heat).get("status").asString()).isEqualTo("WANT_TO_WATCH");
		assertThat(read(api.get(normal, url(heat, ""))).get("items").size()).isZero();

		UUID lost = seriesWithSeasons(normal, "Lost");
		UUID other = seriesWithSeasons(normal, "Other");
		UUID w = startId(normal, lost, null);
		assertThat(progress(normal, other, w, "{\"currentSeason\":1,\"currentEpisode\":1}").getStatus()).isEqualTo(404);
		assertThat(api.send(normal, HttpMethod.POST, url(other, "/" + w + "/finish"), null).getStatus()).isEqualTo(404);
		assertThat(api.delete(normal, url(other, "/" + w)).getStatus()).isEqualTo(404);
		assertThat(api.delete(normal, url(lost, "/" + w)).getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from watchthrough", Integer.class)).isZero();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Continue watching
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void continueWatchingListsSeriesWithAWatchthroughInProgress() throws Exception {
		UUID lost = seriesWithSeasons(normal, "Lost");
		UUID dark = seriesWithSeasons(normal, "Dark");
		UUID done = seriesWithSeasons(normal, "Done");
		UUID trashed = seriesWithSeasons(normal, "Trashed");
		seriesWithSeasons(normal, "Never started");
		startId(normal, lost, "{\"currentSeason\":2,\"currentEpisode\":5}");
		startId(normal, dark, null);
		UUID doneW = startId(normal, done, null);
		api.send(normal, HttpMethod.POST, url(done, "/" + doneW + "/finish"), null);
		startId(normal, trashed, null);
		api.delete(normal, "/api/entries/" + trashed);

		JsonNode list = read(api.get(normal, "/api/continue-watching"));
		assertThat(list.size()).isEqualTo(2);
		assertThat(list.get(0).at("/entry/title").asString()).isEqualTo("Dark"); // most recently started first
		assertThat(list.get(1).at("/entry/title").asString()).isEqualTo("Lost");
		assertThat(list.at("/1/entry/watchthroughStatus").asString()).isEqualTo("IN_PROGRESS");
		assertThat(list.at("/1/watchthrough/episodesWatched").asInt()).isEqualTo(13);
		assertThat(list.at("/1/watchthrough/totalEpisodes").asInt()).isEqualTo(24);

		// the quick filter "Currently watching"
		JsonNode watching = read(api.get(normal, "/api/entries?filter=WATCHING"));
		assertThat(EntryControllerTest.titles(watching)).containsExactlyInAnyOrder("Lost", "Dark");
		assertThat(watching.get("total").asLong()).isEqualTo(2);
	}

	@Test
	void continueWatchingIsOrderedByTheStartDateNotByWhenTheWatchthroughWasCreated() throws Exception {
		UUID b = seriesWithSeasons(normal, "B started in June");
		UUID a = seriesWithSeasons(normal, "A started in January");
		startId(normal, b, "{\"startedOn\":\"2026-06-01\"}");
		startId(normal, a, "{\"startedOn\":\"2026-01-01\"}"); // created later, started earlier

		JsonNode list = read(api.get(normal, "/api/continue-watching"));
		assertThat(list.size()).isEqualTo(2);
		assertThat(list.at("/0/entry/title").asString()).isEqualTo("B started in June");
		assertThat(list.at("/1/entry/title").asString()).isEqualTo("A started in January");
	}

	@Test
	void hiddenSeriesAreA404InNormalModeAndNeverInContinueWatching() throws Exception {
		UUID visible = seriesWithSeasons(normal, "Visible series");
		startId(normal, visible, "{\"currentSeason\":1,\"currentEpisode\":3}");
		// other seasons than the visible series, so mixing them up in "Continue watching" would show
		UUID hidden = api.createId(full, series(SECRET + " series").with("hidden", true)
			.with("seasons", List.of(Map.of("seasonNumber", 1, "episodeCount", 10), Map.of("seasonNumber", 2, "episodeCount", 10)))
			.known("status", "WANT_TO_WATCH"));
		UUID hiddenW = startId(full, hidden, "{\"currentSeason\":2,\"currentEpisode\":5}");
		UUID hiddenMovie = api.createId(full, movie(SECRET + " movie").with("hidden", true));

		// "Continue watching" and the filter in normal mode
		MockHttpServletResponse cont = api.get(normal, "/api/continue-watching");
		assertThat(cont.getStatus()).isEqualTo(200);
		assertThat(cont.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
		assertThat(read(cont).size()).isEqualTo(1);
		assertThat(read(cont).at("/0/watchthrough/episodesWatched").asInt()).isEqualTo(3);
		assertThat(read(cont).at("/0/watchthrough/totalEpisodes").asInt()).isEqualTo(24);
		MockHttpServletResponse watching = api.get(normal, "/api/entries?filter=WATCHING");
		assertThat(watching.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
		assertThat(read(watching).get("total").asLong()).isEqualTo(1);

		// full mode sees both, with the hidden property on the hidden one
		JsonNode all = read(api.get(full, "/api/continue-watching"));
		assertThat(all.size()).isEqualTo(2);
		assertThat(all.toString()).contains("\"hidden\":true");
		// each series with its own seasons: the hidden one (started last) S2E5 of 2x10, the visible one S1E3 of 3x8
		assertThat(all.at("/0/watchthrough/episodesWatched").asInt()).isEqualTo(15);
		assertThat(all.at("/0/watchthrough/totalEpisodes").asInt()).isEqualTo(20);
		assertThat(all.at("/1/watchthrough/episodesWatched").asInt()).isEqualTo(3);
		assertThat(all.at("/1/watchthrough/totalEpisodes").asInt()).isEqualTo(24);
		assertThat(read(api.get(full, "/api/entries?filter=WATCHING")).get("total").asLong()).isEqualTo(2);

		// every call on the hidden series is a bare 404 that looks exactly like one for a nonexistent id
		UUID none = UUID.randomUUID();
		UUID noneW = UUID.randomUUID();
		record Call(HttpMethod method, String suffix, String json) {
		}
		for (Call c : List.of(new Call(HttpMethod.GET, "", null), new Call(HttpMethod.POST, "", "{\"currentSeason\":1,\"currentEpisode\":1}"),
				new Call(HttpMethod.PUT, "/W/progress", "{\"currentSeason\":1,\"currentEpisode\":1}"),
				new Call(HttpMethod.POST, "/W/finish", null), new Call(HttpMethod.POST, "/W/abandon", null),
				new Call(HttpMethod.DELETE, "/W", null))) {
			MockHttpServletResponse h = api.send(normal, c.method(), url(hidden, c.suffix().replace("W", hiddenW.toString())), c.json());
			MockHttpServletResponse m = api.send(normal, c.method(), url(none, c.suffix().replace("W", noneW.toString())), c.json());
			assertThat(h.getStatus()).as(c.method() + c.suffix()).isEqualTo(404).isEqualTo(m.getStatus());
			assertThat(h.getContentAsString()).as(c.method() + c.suffix()).isEqualTo(m.getContentAsString()).doesNotContain(SECRET);
		}
		// the same for a hidden movie's watch log
		assertThat(api.send(normal, HttpMethod.POST, "/api/entries/" + hiddenMovie + "/watch-events", null).getStatus()).isEqualTo(404);

		// nothing changed on the hidden series
		assertThat(jdbc.queryForObject("select status from watchthrough where id = ?", String.class, hiddenW)).isEqualTo("IN_PROGRESS");
		assertThat(jdbc.queryForObject("select current_season from watchthrough where id = ?", Integer.class, hiddenW)).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from watchthrough", Integer.class)).isEqualTo(2);
	}

	@Test
	void aTrashedSeriesComesBackToContinueWatchingWhenRestored() throws Exception {
		UUID lost = seriesWithSeasons(normal, "Lost");
		startId(normal, lost, null);
		api.delete(normal, "/api/entries/" + lost);
		assertThat(read(api.get(normal, "/api/continue-watching")).size()).isZero();
		assertThat(api.get(normal, url(lost, "")).getStatus()).isEqualTo(404);
		api.post(normal, "/api/trash/" + lost + "/restore");
		assertThat(read(api.get(normal, "/api/continue-watching")).size()).isEqualTo(1);
	}

}
