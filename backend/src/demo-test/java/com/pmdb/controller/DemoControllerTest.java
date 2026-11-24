package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.security.SessionCookie;
import com.pmdb.service.DemoService;
import com.pmdb.service.SessionTokens;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
 * The demo endpoints (plan.md → Feature 10 "What the demo adds"): {@code POST /api/demo/session/expire} and
 * {@code POST /api/demo/reset}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DemoControllerTest {

	static final String EXPIRE = "/api/demo/session/expire";

	static final String RESET = "/api/demo/reset";

	/** Marks the hidden rows, so a trace of them shows up in any response. */
	static final String SECRET = "zzsecret";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DemoService demo;

	@Autowired
	DemoSeeder seeder;

	EntryApi api;

	@BeforeEach
	void setUp() {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private Instant expiresAt(Cookie session) {
		return jdbc.queryForObject("select expires_at from auth_session where token_hash = ?", Timestamp.class,
				SessionTokens.hash(session.getValue()))
			.toInstant();
	}

	@Test
	void expireEndsTheCurrentSessionInBothModesAndTheNextRequestIsTheBare401() throws Exception {
		MockHttpServletResponse unknownSession = api.get(new Cookie(SessionCookie.NAME, "no-such-token"), "/api/entries");
		for (Cookie session : List.of(AuthTestSupport.normal(mvc), AuthTestSupport.full(mvc))) {
			Cookie other = AuthTestSupport.normal(mvc);
			assertThat(api.get(session, "/api/auth/session").getStatus()).isEqualTo(204);

			Instant before = Instant.now();
			MockHttpServletResponse r = api.post(session, EXPIRE);
			assertThat(r.getStatus()).isEqualTo(204);
			assertThat(r.getContentAsString()).isEmpty();

			// the row is still there, expired now
			assertThat(expiresAt(session)).isBeforeOrEqualTo(Instant.now()).isAfterOrEqualTo(before.minusSeconds(1));
			// the next request is the expired session's 401: like an unknown session, bare
			for (String url : List.of("/api/auth/session", "/api/entries")) {
				MockHttpServletResponse next = api.get(session, url);
				assertThat(next.getStatus()).as(url).isEqualTo(401);
				assertThat(next.getContentAsString()).as(url).isEmpty();
				assertThat(next.getHeaderNames()).as(url).containsExactlyInAnyOrderElementsOf(unknownSession.getHeaderNames());
			}
			// a second expire is the same 401 as any request of an ended session
			assertThat(api.post(session, EXPIRE).getStatus()).isEqualTo(401);
			// only the current session ends
			assertThat(api.get(other, "/api/auth/session").getStatus()).isEqualTo(204);
		}
	}

	@Test
	void expireWithoutASessionIsTheBare401() throws Exception {
		MockHttpServletResponse r = api.send(null, HttpMethod.POST, EXPIRE, null);
		assertThat(r.getStatus()).isEqualTo(401);
		assertThat(r.getContentAsString()).isEmpty();
	}

	/**
	 * The leak-test entry of the endpoint (src/demo-test/resources/test-supplement/write-endpoint-tests.txt): with
	 * hidden data seeded, a normal session gets the same bare 204 as a full one, and nothing else changes.
	 */
	@Test
	void expireInNormalModeWithHiddenDataSeededSaysNothingAndTouchesNothingElse() throws Exception {
		Cookie seeder = AuthTestSupport.full(mvc);
		UUID hidden = api.createId(seeder, movie(SECRET + " movie").with("hidden", true));
		api.createId(seeder, movie("Heat"));

		Cookie normal = AuthTestSupport.normal(mvc);
		Cookie full = AuthTestSupport.full(mvc);
		MockHttpServletResponse normalAnswer = api.post(normal, EXPIRE);
		MockHttpServletResponse fullAnswer = api.post(full, EXPIRE);
		for (MockHttpServletResponse r : List.of(normalAnswer, fullAnswer)) {
			assertThat(r.getStatus()).isEqualTo(204);
			assertThat(r.getContentAsString()).isEmpty();
			assertThat(r.getHeaderNames()).noneMatch(h -> h.toLowerCase().contains("hidden"));
		}
		assertThat(normalAnswer.getHeader("Set-Cookie")).isNull();

		// the library is untouched: the full seeder still sees both entries, the hidden one included
		assertThat(api.entry(seeder, hidden).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(2);
	}

	private int count(String table) {
		return jdbc.queryForObject("select count(*) from " + table, Integer.class);
	}

	@Test
	void resetWipesTheLibrarySeedsAgainAndKeepsTheSessionInBothModes() throws Exception {
		assertThat(demo.seedIfEmpty(seeder.load())).isTrue();
		int fieldDefinitions = count("field_definition");
		int migrations = count("flyway_schema_history");
		for (Cookie session : List.of(AuthTestSupport.full(mvc), AuthTestSupport.normal(mvc))) {
			Cookie full = AuthTestSupport.full(mvc);
			// the user's own changes: a new entry, a saved search, the seeded library cut down
			api.createId(full, movie("Mine, made in the demo"));
			jdbc.update("delete from entry where deleted_at is not null");
			jdbc.update("insert into saved_search (id, name, definition, full_access) values (gen_random_uuid(), 'mine', '{}', false)");
			assertThat(count("entry")).isNotEqualTo(DemoSeedTest.ENTRIES);

			MockHttpServletResponse r = api.post(session, RESET);
			assertThat(r.getStatus()).isEqualTo(204);
			assertThat(r.getContentAsString()).isEmpty();
			assertThat(r.getHeader("Set-Cookie")).isNull();

			// the seed again, exactly: nothing of the user's changes is left
			assertThat(count("entry")).isEqualTo(DemoSeedTest.ENTRIES);
			assertThat(count("entry where deleted_at is not null")).isEqualTo(DemoSeedTest.TRASHED);
			assertThat(count("entry where title like 'Mine, made%'")).isZero();
			assertThat(count("person")).isEqualTo(DemoSeedTest.ACTORS);
			assertThat(count("composer")).isEqualTo(DemoSeedTest.COMPOSERS);
			assertThat(count("filmmaker")).isEqualTo(DemoSeedTest.FILMMAKERS);
			assertThat(count("saved_search")).isZero();
			// the schema's own tables stay, and the session that asked still works (its row was not touched)
			assertThat(count("field_definition")).isEqualTo(fieldDefinitions);
			assertThat(count("flyway_schema_history")).isEqualTo(migrations);
			assertThat(api.get(session, "/api/auth/session").getStatus()).isEqualTo(204);
			assertThat(api.get(full, "/api/auth/session").getStatus()).isEqualTo(204);
		}
	}

	@Test
	void resetOfAnEmptyDatabaseSeedsIt() throws Exception {
		assertThat(count("entry")).isZero();
		assertThat(api.post(AuthTestSupport.full(mvc), RESET).getStatus()).isEqualTo(204);
		assertThat(count("entry")).isEqualTo(DemoSeedTest.ENTRIES);
	}

	@Test
	void resetWithoutASessionIsTheBare401AndChangesNothing() throws Exception {
		assertThat(demo.seedIfEmpty(seeder.load())).isTrue();
		MockHttpServletResponse r = api.send(null, HttpMethod.POST, RESET, null);
		assertThat(r.getStatus()).isEqualTo(401);
		assertThat(r.getContentAsString()).isEmpty();
		assertThat(count("entry")).isEqualTo(DemoSeedTest.ENTRIES);
	}

	/**
	 * The leak-test entry of the endpoint (src/demo-test/resources/test-supplement/write-endpoint-tests.txt): with hidden
	 * data seeded, a normal session gets the same bare 204 as a full one (no hint that anything hidden existed or was
	 * wiped), and afterwards normal mode sees the seed's visible rows only, none of its hidden ones.
	 */
	@Test
	void resetInNormalModeWithHiddenDataSeededAnswersTheSame204AndLeavesNoHiddenRows() throws Exception {
		Cookie creator = AuthTestSupport.full(mvc);
		api.createId(creator, movie(SECRET + " movie").with("hidden", true));
		api.createId(creator, movie("Heat"));
		Cookie normal = AuthTestSupport.normal(mvc);
		Cookie full = AuthTestSupport.full(mvc);

		MockHttpServletResponse normalAnswer = api.post(normal, RESET);
		MockHttpServletResponse fullAnswer = api.post(full, RESET);
		for (MockHttpServletResponse r : List.of(normalAnswer, fullAnswer)) {
			assertThat(r.getStatus()).isEqualTo(204);
			assertThat(r.getContentAsString()).isEmpty();
			assertThat(r.getHeaderNames()).noneMatch(h -> h.toLowerCase().contains("hidden"));
		}
		assertThat(normalAnswer.getHeaderNames()).containsExactlyInAnyOrderElementsOf(fullAnswer.getHeaderNames());
		assertThat(count("entry where title like '%" + SECRET + "%' or title = 'Heat'")).isZero();

		// the seed's hidden rows are there for full mode, and not a trace of them for normal mode
		assertThat(count("entry where hidden and deleted_at is null")).isEqualTo(DemoSeedTest.LIVE_HIDDEN);
		JsonNode list = EntryApi.ok(api.get(normal, "/api/entries?size=200"));
		assertThat(list.get("total").asInt()).isEqualTo(DemoSeedTest.LIVE - DemoSeedTest.LIVE_HIDDEN);
		for (String title : jdbc.queryForList("""
				select h.title from entry h where h.hidden and not exists
				(select 1 from entry v where not v.hidden and lower(v.title) = lower(h.title))""", String.class)) {
			assertThat(list.toString()).as("hidden entry %s", title).doesNotContain("\"" + title + "\"");
		}
		assertThat(list.toString()).doesNotContain("\"hidden\"");
		assertThat(EntryApi.ok(api.get(normal, "/api/trash?size=200")).get("total").asInt())
			.isEqualTo(DemoSeedTest.TRASHED - DemoSeedTest.TRASHED_HIDDEN);
		assertThat(EntryApi.ok(api.get(normal, "/api/tasks?size=1")).get("total").asInt())
			.isEqualTo(DemoSeedTest.TASKS - DemoSeedTest.TASKS_HIDDEN);
		assertThat(api.get(normal, "/api/auth/session").getStatus()).isEqualTo(204);
	}

}
