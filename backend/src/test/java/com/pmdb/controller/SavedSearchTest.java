package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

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
import tools.jackson.databind.JsonNode;

/**
 * {@code /api/saved-searches}: the stored JSON comes back as it was sent and runs through the search endpoint, bad
 * searches are the search's 400, and a search belongs to the mode that created it: normal mode never sees, deletes or
 * counts one made in full mode ({@code HiddenModeLeakTest} covers the leak checklist around it).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SavedSearchTest {

	static final String URL = "/api/saved-searches";

	static final String SERIES_FROM_2000 = """
			{"name": "  New series  ",
			 "filter": {"op": "AND", "children": [
			   {"field": "type", "cmp": "EQ", "value": "SERIES"},
			   {"field": "releaseDate", "cmp": "GTE", "value": "2000-01-01"},
			   {"field": "description", "cmp": "IS_UNKNOWN"}]},
			 "sort": [{"field": "releaseDate", "dir": "DESC"}]}""";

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

	private MockHttpServletResponse create(Cookie session, String json) throws Exception {
		return api.send(session, HttpMethod.POST, URL, json);
	}

	private JsonNode list(Cookie session) throws Exception {
		MockHttpServletResponse r = api.get(session, URL);
		assertThat(r.getStatus()).isEqualTo(200);
		return read(r);
	}

	@Test
	void aSavedSearchComesBackAsSentAndRunsThroughTheSearchEndpoint() throws Exception {
		api.createId(normal, EntryApi.series("Lost").known("releaseDate", "2004-09-22"));
		api.createId(normal, EntryApi.movie("Heat").known("releaseDate", "1995-12-15"));

		JsonNode created = read(create(normal, SERIES_FROM_2000));
		assertThat(created.get("name").asString()).isEqualTo("New series");
		assertThat(created.get("id").asString()).isNotBlank();

		JsonNode saved = list(normal).get(0);
		assertThat(saved.get("filter").get("children").size()).isEqualTo(3);
		assertThat(saved.get("filter").get("children").get(2).has("value")).as("no value for IS_UNKNOWN").isFalse();
		assertThat(saved.get("sort").get(0).get("field").asString()).isEqualTo("releaseDate");
		assertThat(saved.has("hidden")).isFalse();

		// the client runs it by sending the stored filter and sort to the search endpoint
		String run = "{\"filter\": " + saved.get("filter") + ", \"sort\": " + saved.get("sort") + "}";
		MockHttpServletResponse found = api.send(normal, HttpMethod.POST, "/api/entries/search", run);
		assertThat(found.getStatus()).isEqualTo(200);
		assertThat(read(found).get("items").size()).isEqualTo(1);
		assertThat(read(found).get("items").get(0).get("title").asString()).isEqualTo("Lost");
	}

	@Test
	void anEmptySearchIsAllowedAndTheListIsSortedByName() throws Exception {
		assertThat(create(normal, "{\"name\": \"b\"}").getStatus()).isEqualTo(201);
		assertThat(create(normal, "{\"name\": \"A\"}").getStatus()).isEqualTo(201);
		JsonNode all = list(normal);
		assertThat(all.get(0).get("name").asString()).isEqualTo("A");
		assertThat(all.get(1).get("name").asString()).isEqualTo("b");
		assertThat(all.get(0).has("filter")).isFalse();
	}

	@Test
	void namesAreNotUnique() throws Exception {
		assertThat(create(normal, "{\"name\": \"Same\"}").getStatus()).isEqualTo(201);
		assertThat(create(normal, "{\"name\": \"Same\"}").getStatus()).isEqualTo(201);
		assertThat(list(normal).size()).isEqualTo(2);
	}

	@Test
	void aBadNameOrSearchIsA400LikeTheSearchEndpoint() throws Exception {
		MockHttpServletResponse blank = create(normal, "{\"name\": \"  \"}");
		assertThat(blank.getStatus()).isEqualTo(400);
		assertThat(read(blank).get("errors").get("name").asString()).isEqualTo("is required");
		assertThat(create(normal, "{}").getStatus()).isEqualTo(400);
		assertThat(read(create(normal, "{\"name\": \"" + "x".repeat(101) + "\"}")).get("errors").has("name")).isTrue();

		String badField = "{\"name\": \"x\", \"filter\": {\"op\": \"AND\", \"children\": ["
				+ "{\"field\": \"nope\", \"cmp\": \"EQ\", \"value\": 1}]}}";
		MockHttpServletResponse r = create(normal, badField);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("filter.children[0].field").asString()).isEqualTo("is not a known field");
		assertThat(create(normal, "not json").getStatus()).isEqualTo(400);
		assertThat(list(normal).size()).as("nothing was saved").isZero();
	}

	@Test
	void aNormalSessionCannotSaveTheHiddenField() throws Exception {
		String onHidden = "{\"name\": \"x\", \"filter\": {\"field\": \"hidden\", \"cmp\": \"EQ\", \"value\": true}}";
		String onNonexistent = onHidden.replace("\"hidden\"", "\"zzz\"");
		MockHttpServletResponse hidden = create(normal, onHidden);
		assertThat(hidden.getStatus()).isEqualTo(400);
		assertThat(hidden.getContentAsString()).isEqualTo(create(normal, onNonexistent).getContentAsString());
		assertThat(create(full, onHidden).getStatus()).isEqualTo(201);
	}

	@Test
	void aSavedSearchBelongsToTheModeThatCreatedIt() throws Exception {
		String onHidden = "{\"name\": \"zzsecret mine\", \"filter\": {\"field\": \"hidden\", \"cmp\": \"EQ\", \"value\": true}}";
		UUID fromFull = UUID.fromString(read(create(full, onHidden)).get("id").asString());
		UUID fromNormal = UUID.fromString(read(create(normal, "{\"name\": \"plain\"}")).get("id").asString());

		assertThat(list(normal).size()).isEqualTo(1);
		assertThat(list(normal).get(0).get("id").asString()).isEqualTo(fromNormal.toString());
		assertThat(list(normal).toString()).doesNotContain("zzsecret").doesNotContainIgnoringCase("hidden");
		assertThat(list(full).size()).as("full mode sees both").isEqualTo(2);

		// deleting one of the other mode is a bare 404, like a nonexistent id, and deletes nothing
		MockHttpServletResponse other = api.delete(normal, URL + "/" + fromFull);
		MockHttpServletResponse nonexistent = api.delete(normal, URL + "/" + UUID.randomUUID());
		assertThat(other.getStatus()).isEqualTo(404);
		assertThat(other.getContentAsString()).isEqualTo(nonexistent.getContentAsString()).isEmpty();
		assertThat(list(full).size()).isEqualTo(2);

		assertThat(api.delete(normal, URL + "/" + fromNormal).getStatus()).isEqualTo(204);
		assertThat(api.delete(full, URL + "/" + fromFull).getStatus()).isEqualTo(204);
		assertThat(list(full).size()).isZero();
	}

	@Test
	void savedSearchesNeedALogin() throws Exception {
		assertThat(mvc.perform(get(URL))
			.andReturn()
			.getResponse()
			.getStatus()).isEqualTo(401);
	}

}
