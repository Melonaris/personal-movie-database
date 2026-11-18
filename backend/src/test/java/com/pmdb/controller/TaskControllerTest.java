package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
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
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;

/**
 * {@code GET /api/tasks} and {@code PATCH /api/entries/{id}/fields} through the API: shapes, the field filter, paging,
 * completing a task step by step, errors, and the hidden filter (hidden entries have no tasks in normal mode, and
 * completing one is a 404 like a nonexistent entry).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TaskControllerTest {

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

	private JsonNode tasks(Cookie session, String query) throws Exception {
		MockHttpServletResponse r = api.get(session, "/api/tasks" + query);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private MockHttpServletResponse complete(Cookie session, UUID id, EntryApi.Body body) throws Exception {
		return api.send(session, HttpMethod.PATCH, "/api/entries/" + id + "/fields", body.json());
	}

	/** A movie whose description and release date are MISSING. */
	private UUID movieWithTask(Cookie session, EntryApi.Body body) throws Exception {
		UUID id = api.createId(session, body);
		assertThat(api.update(full, id, body().missing("description").missing("releaseDate")).getStatus())
			.isEqualTo(200);
		return id;
	}

	@Test
	void theInboxListsTasksWithTheirMissingFieldsAndCountsPerField() throws Exception {
		UUID heat = movieWithTask(normal, movie("Heat"));
		api.createId(normal, movie("Complete"));

		JsonNode inbox = tasks(normal, "");
		assertThat(inbox.get("total").asLong()).isEqualTo(1);
		assertThat(inbox.get("page").asInt()).isZero();
		assertThat(inbox.get("size").asInt()).isEqualTo(50);
		assertThat(inbox.get("fields").toString())
			.isEqualTo("[{\"key\":\"releaseDate\",\"count\":1},{\"key\":\"description\",\"count\":1}]");
		JsonNode task = inbox.get("items").get(0);
		assertThat(task.at("/entry/id").asString()).isEqualTo(heat.toString());
		assertThat(task.at("/entry/fieldStates/description").asString()).isEqualTo("MISSING");
		assertThat(task.get("missingFields").toString()).isEqualTo("[\"releaseDate\",\"description\"]");
	}

	@Test
	void theFieldFilterAndPaging() throws Exception {
		movieWithTask(normal, movie("A"));
		UUID b = movieWithTask(normal, movie("B"));
		api.update(normal, b, body().unknown("releaseDate"));

		assertThat(tasks(normal, "?field=releaseDate").get("total").asLong()).isEqualTo(1);
		assertThat(tasks(normal, "?field=description").get("total").asLong()).isEqualTo(2);
		assertThat(tasks(normal, "?field=").get("total").asLong()).isEqualTo(2);
		JsonNode second = tasks(normal, "?page=1&size=1");
		assertThat(second.at("/items/0/entry/title").asString()).isEqualTo("B");
		assertThat(second.get("total").asLong()).isEqualTo(2);
	}

	@Test
	void completingATaskAnswersFieldsOneByOne() throws Exception {
		UUID heat = movieWithTask(normal, movie("Heat"));

		MockHttpServletResponse partial = complete(normal, heat, body().known("description", "A heist"));
		assertThat(partial.getStatus()).isEqualTo(200);
		assertThat(read(partial).get("missingFields").toString()).isEqualTo("[\"releaseDate\"]");
		assertThat(read(partial).at("/entry/description").asString()).isEqualTo("A heist");
		assertThat(tasks(normal, "").get("total").asLong()).isEqualTo(1);

		MockHttpServletResponse done = complete(normal, heat, body().unknown("releaseDate"));
		assertThat(read(done).get("missingFields")).isEmpty();
		assertThat(read(done).at("/entry/fieldStates/releaseDate").asString()).isEqualTo("UNKNOWN");
		JsonNode inbox = tasks(normal, "");
		assertThat(inbox.get("total").asLong()).isZero();
		assertThat(inbox.get("fields")).isEmpty();
		assertThat(inbox.get("items")).isEmpty();
	}

	@Test
	void completingUsesTheEntryValidation() throws Exception {
		UUID heat = movieWithTask(normal, movie("Heat"));
		MockHttpServletResponse r = complete(normal, heat, body().known("runtimeMinutes", 0));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/runtimeMinutes").isMissingNode()).isFalse();
		assertThat(complete(normal, heat, body().known("releaseDate", "not a date")).getStatus()).isEqualTo(400);
		assertThat(read(api.entry(normal, heat)).at("/fieldStates/description").asString()).isEqualTo("MISSING");
		assertThat(complete(normal, UUID.randomUUID(), body().known("description", "x")).getStatus())
			.isEqualTo(404);
	}

	@Test
	void aFieldWithoutTasksIsA400AndHiddenLooksLikeANonexistentField() throws Exception {
		MockHttpServletResponse hidden = api.get(normal, "/api/tasks?field=hidden");
		MockHttpServletResponse none = api.get(normal, "/api/tasks?field=nope");
		assertThat(hidden.getStatus()).isEqualTo(400).isEqualTo(none.getStatus());
		assertThat(hidden.getContentAsString()).isEqualTo(none.getContentAsString()).doesNotContain("hidden");
		assertThat(api.get(normal, "/api/tasks?field=posterPath").getContentAsString())
			.isEqualTo(none.getContentAsString());
	}

	@Test
	void hiddenEntriesHaveNoTasksInNormalModeAndCompletingOneIsA404() throws Exception {
		UUID secret = movieWithTask(full, movie(SECRET + " movie").with("hidden", true));
		movieWithTask(normal, movie("Plain"));

		MockHttpServletResponse inbox = api.get(normal, "/api/tasks");
		assertThat(inbox.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
		assertThat(read(inbox).get("total").asLong()).isEqualTo(1);
		assertThat(read(inbox).get("fields").toString()).contains("\"count\":1").doesNotContain("\"count\":2");
		assertThat(tasks(normal, "?page=1&size=1").get("items")).isEmpty();

		MockHttpServletResponse hidden = complete(normal, secret, body().known("description", "x"));
		MockHttpServletResponse missing = complete(normal, UUID.randomUUID(), body().known("description", "x"));
		assertThat(hidden.getStatus()).isEqualTo(404).isEqualTo(missing.getStatus());
		assertThat(hidden.getContentAsString()).isEqualTo(missing.getContentAsString());
		assertThat(hidden.getHeaderNames()).containsExactlyInAnyOrderElementsOf(missing.getHeaderNames());
		assertThat(jdbc.queryForObject("select description from entry where id = ?", String.class, secret)).isNull();
		// a normal-mode answer with "hidden" is ignored, and the response has no hidden property
		UUID plain = UUID.fromString(read(inbox).at("/items/0/entry/id").asString());
		MockHttpServletResponse r = complete(normal, plain, body().known("description", "x").with("hidden", true));
		assertThat(r.getContentAsString()).doesNotContainIgnoringCase("hidden");
		assertThat(jdbc.queryForObject("select hidden from entry where id = ?", Boolean.class, plain)).isFalse();

		JsonNode fullInbox = tasks(full, "");
		assertThat(fullInbox.get("total").asLong()).isEqualTo(2);
		assertThat(fullInbox.at("/items/1/entry/hidden").asBoolean()).isTrue();
	}

	@Test
	void tasksNeedASession() throws Exception {
		assertThat(mvc.perform(MockMvcRequestBuilders.get("/api/tasks"))
			.andReturn()
			.getResponse()
			.getStatus()).isEqualTo(401);
	}

}
