package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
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

/** {@code POST /api/entries/search} through the real endpoint: request shape, response shape per mode, errors. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SearchControllerTest {

	static final String SECRET = "zzsecret";

	static final String URL = "/api/entries/search";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void seed() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		api.createId(normal, movie("Heat").known("releaseDate", "1995-12-15").known("genre", List.of("Drama")));
		UUID bb = api.createId(normal, series("Breaking Bad").known("releaseDate", "2008-01-20")
			.known("genre", List.of("Drama")));
		jdbc.update("insert into watchthrough (id, entry_id, status, created_at) values (?, ?, 'ABANDONED', ?)",
				UUID.randomUUID(), bb, Timestamp.from(Instant.parse("2022-01-01T00:00:00Z")));
		UUID arrival = api.createId(normal, series("Arrival series").known("releaseDate", "2016-11-11"));
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'ABANDONED')", UUID.randomUUID(),
				arrival);
		UUID hidden = api.createId(full, series(SECRET + " series").with("hidden", true)
			.known("releaseDate", "2020-01-01"));
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'ABANDONED')", UUID.randomUUID(),
				hidden);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private MockHttpServletResponse search(Cookie session, String json) throws Exception {
		return api.send(session, HttpMethod.POST, URL, json);
	}

	private static List<String> titles(MockHttpServletResponse r) throws Exception {
		List<String> titles = new ArrayList<>();
		read(r).get("items").forEach(i -> titles.add(i.get("title").asString()));
		return titles;
	}

	@Test
	void thePlansExampleRequestWorks() throws Exception {
		MockHttpServletResponse r = search(normal, SearchRequestTest.PLAN_EXAMPLE);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		assertThat(titles(r)).containsExactly("Arrival series", "Breaking Bad");
		JsonNode body = read(r);
		assertThat(body.get("total").asInt()).isEqualTo(2);
		assertThat(body.get("page").asInt()).isZero();
		assertThat(body.get("size").asInt()).isEqualTo(50);
		JsonNode first = body.get("items").get(0);
		assertThat(first.get("watchthroughStatus").asString()).isEqualTo("ABANDONED");
		assertThat(first.get("fieldStates").get("releaseDate").asString()).isEqualTo("KNOWN");
		assertThat(r.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
	}

	@Test
	void fullModeGetsTheFullShape() throws Exception {
		MockHttpServletResponse r = search(full,
				"{\"filter\":{\"field\":\"watchthroughStatus\",\"cmp\":\"EQ\",\"value\":\"ABANDONED\"}}");
		assertThat(titles(r)).containsExactly("Arrival series", "Breaking Bad", SECRET + " series");
		read(r).get("items").forEach(i -> assertThat(i.has("hidden")).isTrue());
		assertThat(titles(search(full, "{\"filter\":{\"field\":\"hidden\",\"cmp\":\"EQ\",\"value\":true}}")))
			.containsExactly(SECRET + " series");
	}

	@Test
	void anEmptyOrMissingBodyFindsEverythingTheSessionMaySee() throws Exception {
		assertThat(titles(search(normal, null))).containsExactly("Arrival series", "Breaking Bad", "Heat");
		assertThat(titles(search(normal, "{}"))).containsExactly("Arrival series", "Breaking Bad", "Heat");
		assertThat(titles(search(normal, "{\"filter\":{\"op\":\"AND\",\"children\":[]}}")))
			.containsExactly("Arrival series", "Breaking Bad", "Heat");
		assertThat(read(search(normal, null)).get("total").asInt()).isEqualTo(3);
	}

	@Test
	void sortAndPage() throws Exception {
		MockHttpServletResponse r = search(normal,
				"{\"sort\":[{\"field\":\"releaseDate\",\"dir\":\"DESC\"}],\"page\":1,\"size\":2}");
		assertThat(titles(r)).containsExactly("Heat");
		assertThat(read(r).get("total").asInt()).isEqualTo(3);
		assertThat(read(r).get("page").asInt()).isEqualTo(1);
	}

	@Test
	void theSortOnlyKeysSortButAreNoFields() throws Exception {
		for (String key : new String[] { "createdAt", "updatedAt", "watchStarted", "score" }) {
			MockHttpServletResponse r = search(normal, "{\"sort\":[{\"field\":\"" + key + "\",\"dir\":\"DESC\"}]}");
			assertThat(r.getStatus()).as(key).isEqualTo(200);
			assertThat(read(r).get("total").asInt()).isEqualTo(3);
			assertThat(search(normal, "{\"filter\":{\"field\":\"" + key + "\",\"cmp\":\"EQ\",\"value\":\"x\"}}")
				.getStatus()).as("a condition on " + key).isEqualTo(400);
		}
	}

	@Test
	void needsASession() throws Exception {
		assertThat(mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(URL)
			.contentType("application/json")
			.content("{}")).andReturn().getResponse().getStatus()).isEqualTo(401);
	}

	@Test
	void invalidRequestsAre400WithThePosition() throws Exception {
		MockHttpServletResponse r = search(normal, """
				{"filter":{"op":"AND","children":[
				  {"field":"title","cmp":"CONTAINS","value":"x"},
				  {"field":"nope","cmp":"EQ","value":1},
				  {"field":"releaseDate","cmp":"GT","value":"soon"},
				  {"field":"description","cmp":"EQ","value":"x"}]},
				 "sort":[{"field":"tag"}]}
				""");
		assertThat(r.getStatus()).isEqualTo(400);
		JsonNode errors = read(r).get("errors");
		assertThat(errors.get("filter.children[1].field").asString()).isEqualTo("is not a known field");
		assertThat(errors.get("filter.children[2].value").asString())
			.isEqualTo("Release date must be a date (YYYY-MM-DD)");
		assertThat(errors.get("filter.children[3].cmp").asString()).isEqualTo("Description does not support EQ");
		assertThat(errors.get("sort[0].field").asString()).isEqualTo("Tags can't be used for sorting");
		assertThat(errors.size()).isEqualTo(4);
	}

	@Test
	void unreadableTreesAre400() throws Exception {
		for (String json : List.of("{\"filter\":{\"foo\":1}}", "{\"filter\":{\"field\":\"title\",\"cmp\":\"LIKE\"}}",
				"{\"filter\":{\"op\":\"XOR\",\"children\":[]}}", "{\"filter\":", "{\"sort\":{\"field\":\"title\"}}",
				"{\"page\":\"first\"}")) {
			MockHttpServletResponse r = search(normal, json);
			assertThat(r.getStatus()).as(json).isEqualTo(400);
			assertThat(read(r).get("errors").isObject()).as(json).isTrue();
		}
	}

	@Test
	void aMistypedComparatorIsReportedWithItsPosition() throws Exception {
		MockHttpServletResponse r = search(normal,
				"{\"filter\":{\"op\":\"AND\",\"children\":[{\"field\":\"title\",\"cmp\":\"NOPE\",\"value\":\"x\"}]}}");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("filter.children[0].cmp")).isTrue();
	}

	@Test
	void tooDeepOrTooLargeTreesAre400() throws Exception {
		String deep = "{\"field\":\"title\",\"cmp\":\"CONTAINS\",\"value\":\"x\"}";
		for (int i = 0; i < 6; i++) {
			deep = "{\"op\":\"AND\",\"children\":[" + deep + "]}";
		}
		MockHttpServletResponse r = search(normal, "{\"filter\":" + deep + "}");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("filter")).isTrue();
		String condition = "{\"field\":\"title\",\"cmp\":\"CONTAINS\",\"value\":\"x\"}";
		String wide = "{\"op\":\"OR\",\"children\":[" + String.join(",", java.util.Collections.nCopies(100, condition))
				+ "]}";
		assertThat(search(normal, "{\"filter\":" + wide + "}").getStatus()).isEqualTo(400);
	}

	/** Normal mode: the hidden field is unknown, with byte for byte the response of a field that doesn't exist. */
	@Test
	void inNormalModeTheHiddenFieldIsAnUnknownField() throws Exception {
		for (String cmp : List.of("EQ", "NEQ", "HAS_VALUE", "IS_MISSING", "CONTAINS")) {
			MockHttpServletResponse hidden = search(normal,
					"{\"filter\":{\"field\":\"hidden\",\"cmp\":\"" + cmp + "\",\"value\":true}}");
			MockHttpServletResponse nonexistent = search(normal,
					"{\"filter\":{\"field\":\"nonexistent\",\"cmp\":\"" + cmp + "\",\"value\":true}}");
			assertThat(hidden.getStatus()).isEqualTo(400);
			assertThat(hidden.getContentAsString()).isEqualTo(nonexistent.getContentAsString())
				.doesNotContainIgnoringCase("hidden");
		}
		MockHttpServletResponse sortHidden = search(normal, "{\"sort\":[{\"field\":\"hidden\"}]}");
		assertThat(sortHidden.getStatus()).isEqualTo(400);
		assertThat(sortHidden.getContentAsString())
			.isEqualTo(search(normal, "{\"sort\":[{\"field\":\"nonexistent\"}]}").getContentAsString())
			.doesNotContainIgnoringCase("hidden");
	}

}
