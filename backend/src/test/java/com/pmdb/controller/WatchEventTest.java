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
 * Watch events of movies: logging viewings, "last watched", the automatic status change, validation, and the hidden
 * filter (a hidden movie's watch log answers 404 in normal mode, exactly like a nonexistent one).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class WatchEventTest {

	static final String SECRET = "zzsecret";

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

	private MockHttpServletResponse log(Cookie session, UUID entry, String json) throws Exception {
		return api.send(session, HttpMethod.POST, "/api/entries/" + entry + "/watch-events", json);
	}

	private JsonNode events(Cookie session, UUID entry) throws Exception {
		return read(api.get(session, "/api/entries/" + entry + "/watch-events"));
	}

	private JsonNode entry(Cookie session, UUID id) throws Exception {
		return read(api.entry(session, id));
	}

	@Test
	void loggingAViewingSetsLastWatchedAndTheStatus() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("status", "WANT_TO_WATCH"));
		assertThat(entry(normal, heat).has("lastWatched")).isFalse();
		assertThat(entry(normal, heat).at("/fieldStates/lastWatched").asString()).isEqualTo("MISSING");

		MockHttpServletResponse r = log(normal, heat, "{\"watchedOn\":\"2024-03-01\",\"note\":\"  with Anna \"}");
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode created = read(r);
		assertThat(created.get("watchedOn").asString()).isEqualTo("2024-03-01");
		assertThat(created.get("note").asString()).isEqualTo("with Anna");
		assertThat(created.get("id").asString()).isNotBlank();

		JsonNode e = entry(normal, heat);
		assertThat(e.get("lastWatched").asString()).isEqualTo("2024-03-01");
		assertThat(e.at("/fieldStates/lastWatched").asString()).isEqualTo("KNOWN");
		assertThat(e.get("status").asString()).isEqualTo("WATCHED");
	}

	@Test
	void theDateDefaultsToTodayAndABodyIsOptional() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		assertThat(log(normal, heat, null).getStatus()).isEqualTo(201);
		assertThat(events(normal, heat).get(0).get("watchedOn").asString()).isEqualTo(LocalDate.now().toString());
		assertThat(events(normal, heat).get(0).has("note")).isFalse();
		// a blank note counts as no note
		assertThat(log(normal, heat, "{\"note\":\"   \"}").getStatus()).isEqualTo(201);
		assertThat(events(normal, heat).get(0).has("note")).isFalse();
	}

	@Test
	void rewatchesAreMoreRowsAndLastWatchedIsTheLatestDate() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		log(normal, heat, "{\"watchedOn\":\"2023-05-01\"}");
		log(normal, heat, "{\"watchedOn\":\"2024-01-10\"}");
		log(normal, heat, "{\"watchedOn\":\"2022-02-02\"}"); // logged last, but watched first
		JsonNode list = events(normal, heat);
		assertThat(list.size()).isEqualTo(3);
		assertThat(list.get(0).get("watchedOn").asString()).isEqualTo("2024-01-10"); // newest first
		assertThat(list.get(2).get("watchedOn").asString()).isEqualTo("2022-02-02");
		assertThat(entry(normal, heat).get("lastWatched").asString()).isEqualTo("2024-01-10");
		// the list view carries it too
		assertThat(read(api.get(normal, "/api/entries")).at("/items/0/lastWatched").asString()).isEqualTo("2024-01-10");
	}

	@Test
	void aViewingSetsWatchedFromNullAndRemovesTheUnknownMarker() throws Exception {
		// UNKNOWN status (null + marker)
		UUID unknown = api.createId(normal, movie("Unknown status").unknown("status"));
		assertThat(entry(normal, unknown).at("/fieldStates/status").asString()).isEqualTo("UNKNOWN");
		log(normal, unknown, "{\"watchedOn\":\"2024-01-01\"}");
		assertThat(entry(normal, unknown).get("status").asString()).isEqualTo("WATCHED");
		assertThat(entry(normal, unknown).at("/fieldStates/status").asString()).isEqualTo("KNOWN");
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where entry_id = ? and field_key = 'status'",
				Integer.class, unknown)).isZero();

		// MISSING status (null, no marker): it had a "status needs input" task
		UUID missing = api.createId(normal, movie("Missing status"));
		assertThat(api.update(normal, missing, body().missing("status")).getStatus()).isEqualTo(200);
		assertThat(read(api.get(normal, "/api/entries?filter=STATUS_NEEDS_INPUT")).get("total").asLong()).isEqualTo(1);
		log(normal, missing, "{\"watchedOn\":\"2024-01-01\"}");
		assertThat(entry(normal, missing).get("status").asString()).isEqualTo("WATCHED");
		assertThat(read(api.get(normal, "/api/entries?filter=STATUS_NEEDS_INPUT")).get("total").asLong()).isZero();
	}

	@Test
	void anAlreadyWatchedMovieKeepsItsStatusAndDeletingAViewingDoesNotRevertIt() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("status", "WANT_TO_WATCH"));
		UUID id = UUID.fromString(read(log(normal, heat, "{\"watchedOn\":\"2024-03-01\"}")).get("id").asString());
		assertThat(entry(normal, heat).get("status").asString()).isEqualTo("WATCHED");
		assertThat(api.delete(normal, "/api/entries/" + heat + "/watch-events/" + id).getStatus()).isEqualTo(204);
		JsonNode e = entry(normal, heat);
		assertThat(e.get("status").asString()).isEqualTo("WATCHED");
		assertThat(e.has("lastWatched")).isFalse();
		assertThat(events(normal, heat).size()).isZero();
		assertThat(api.delete(normal, "/api/entries/" + heat + "/watch-events/" + id).getStatus()).isEqualTo(404);
	}

	@Test
	void aViewingCanBeChanged() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		UUID id = UUID.fromString(read(log(normal, heat, "{\"watchedOn\":\"2024-03-01\",\"note\":\"a\"}")).get("id").asString());
		MockHttpServletResponse r = api.send(normal, HttpMethod.PUT, "/api/entries/" + heat + "/watch-events/" + id,
				"{\"watchedOn\":\"2024-04-02\"}");
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(read(r).get("watchedOn").asString()).isEqualTo("2024-04-02");
		assertThat(read(r).has("note")).isFalse(); // PUT replaces both
		assertThat(entry(normal, heat).get("lastWatched").asString()).isEqualTo("2024-04-02");
		// the date is required on PUT
		r = api.send(normal, HttpMethod.PUT, "/api/entries/" + heat + "/watch-events/" + id, "{\"note\":\"x\"}");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/watchedOn").asString()).isNotBlank();
	}

	@Test
	void aMovieCreatedAsWatchedWithALastWatchedDateGetsOneViewingThatDay() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").with("lastWatchedOn", "2000-01-01"));
		JsonNode list = events(normal, heat);
		assertThat(list.size()).isEqualTo(1);
		assertThat(list.get(0).get("watchedOn").asString()).isEqualTo("2000-01-01");
		assertThat(list.get(0).has("note")).isFalse();
		JsonNode e = entry(normal, heat);
		assertThat(e.get("status").asString()).isEqualTo("WATCHED");
		assertThat(e.get("lastWatched").asString()).isEqualTo("2000-01-01");
		// without the date, a movie created as Watched has no viewing (as before)
		UUID ronin = api.createId(normal, movie("Ronin"));
		assertThat(events(normal, ronin).size()).isZero();
	}

	@Test
	void aLastWatchedDateOnlyGoesWithTheStatusWatchedAndIsIgnoredOnUpdate() throws Exception {
		MockHttpServletResponse r = api.create(normal,
				movie("Heat").known("status", "WANT_TO_WATCH").with("lastWatchedOn", "2000-01-01"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/lastWatchedOn").asString()).isNotBlank();
		r = api.create(normal, movie("Heat").unknown("status").with("lastWatchedOn", "2000-01-01"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/lastWatchedOn").asString()).isNotBlank();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from watch_event", Integer.class)).isZero();

		UUID heat = api.createId(normal, movie("Heat"));
		assertThat(api.update(normal, heat, body().with("lastWatchedOn", "2000-01-01")).getStatus()).isEqualTo(200);
		assertThat(events(normal, heat).size()).isZero();
	}

	@Test
	void aHiddenMovieCreatedWithALastWatchedDateKeepsItsViewingFromNormalMode() throws Exception {
		UUID hidden = api.createId(full, movie(SECRET + " movie").with("hidden", true).with("lastWatchedOn", "2000-01-01"));
		assertThat(events(full, hidden).size()).isEqualTo(1);
		assertThat(api.get(normal, "/api/entries/" + hidden + "/watch-events").getStatus()).isEqualTo(404);
		assertThat(api.get(normal, "/api/entries").getContentAsString()).doesNotContain(SECRET).doesNotContain("2000-01-01");
	}

	@Test
	void watchEventsAreForMoviesOnly() throws Exception {
		UUID lost = api.createId(normal, series("Lost"));
		MockHttpServletResponse r = log(normal, lost, "{\"watchedOn\":\"2024-03-01\"}");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/type").asString()).isNotBlank();
		assertThat(jdbc.queryForObject("select count(*) from watch_event", Integer.class)).isZero();
		assertThat(entry(normal, lost).get("status").asString()).isEqualTo("WANT_TO_WATCH");
		assertThat(events(normal, lost).size()).isZero();
	}

	@Test
	void invalidInputIsRejectedAndNothingChanges() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("status", "WANT_TO_WATCH"));
		MockHttpServletResponse bad = log(normal, heat, "{\"watchedOn\":\"yesterday\"}");
		assertThat(bad.getStatus()).isEqualTo(400);
		MockHttpServletResponse tooLong = log(normal, heat, "{\"note\":\"" + "x".repeat(2001) + "\"}");
		assertThat(tooLong.getStatus()).isEqualTo(400);
		assertThat(read(tooLong).at("/errors/note").asString()).isNotBlank();
		assertThat(jdbc.queryForObject("select count(*) from watch_event", Integer.class)).isZero();
		assertThat(entry(normal, heat).get("status").asString()).isEqualTo("WANT_TO_WATCH");
	}

	@Test
	void anEventIsOnlyReachableThroughItsOwnEntry() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		UUID ronin = api.createId(normal, movie("Ronin"));
		UUID id = UUID.fromString(read(log(normal, heat, "{\"watchedOn\":\"2024-03-01\"}")).get("id").asString());
		assertThat(api.send(normal, HttpMethod.PUT, "/api/entries/" + ronin + "/watch-events/" + id,
				"{\"watchedOn\":\"2024-04-02\"}").getStatus()).isEqualTo(404);
		assertThat(api.delete(normal, "/api/entries/" + ronin + "/watch-events/" + id).getStatus()).isEqualTo(404);
		assertThat(events(normal, heat).size()).isEqualTo(1);
	}

	@Test
	void aTrashedMovieHasNoWatchLogUntilRestored() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		api.delete(normal, "/api/entries/" + heat);
		assertThat(log(normal, heat, null).getStatus()).isEqualTo(404);
		assertThat(api.get(normal, "/api/entries/" + heat + "/watch-events").getStatus()).isEqualTo(404);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Hidden mode
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aHiddenMoviesWatchLogIsA404InNormalModeLikeANonexistentOne() throws Exception {
		UUID hidden = api.createId(full, movie(SECRET + " movie").with("hidden", true).known("status", "WANT_TO_WATCH"));
		UUID eventId = UUID.fromString(read(log(full, hidden, "{\"watchedOn\":\"2024-03-01\",\"note\":\"" + SECRET + "\"}")).get("id").asString());
		UUID none = UUID.randomUUID();
		String base = "/api/entries/" + hidden + "/watch-events";
		String missing = "/api/entries/" + none + "/watch-events";

		for (var call : new Object[][] { { HttpMethod.GET, "", null }, { HttpMethod.POST, "", "{\"watchedOn\":\"2024-05-05\"}" },
				{ HttpMethod.PUT, "/" + eventId, "{\"watchedOn\":\"2024-05-05\"}" }, { HttpMethod.DELETE, "/" + eventId, null } }) {
			HttpMethod method = (HttpMethod) call[0];
			String suffix = (String) call[1];
			MockHttpServletResponse h = api.send(normal, method, base + suffix, (String) call[2]);
			MockHttpServletResponse m = api.send(normal, method, missing + suffix.replace(eventId.toString(), UUID.randomUUID().toString()),
					(String) call[2]);
			assertThat(h.getStatus()).as(method.toString()).isEqualTo(404).isEqualTo(m.getStatus());
			assertThat(h.getContentAsString()).as(method.toString()).isEqualTo(m.getContentAsString()).doesNotContain(SECRET);
		}
		// nothing happened to the hidden movie
		assertThat(jdbc.queryForObject("select count(*) from watch_event", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select watched_on from watch_event", LocalDate.class)).isEqualTo(LocalDate.parse("2024-03-01"));
		// full mode sees it all, and normal mode's lists don't carry its last-watched date
		assertThat(events(full, hidden).size()).isEqualTo(1);
		assertThat(api.get(normal, "/api/entries").getContentAsString()).doesNotContain(SECRET).doesNotContain("2024-03-01");
	}

}
