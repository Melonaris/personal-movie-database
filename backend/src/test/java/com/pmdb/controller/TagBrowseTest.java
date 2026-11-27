package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;

/**
 * The Tags page's endpoint end to end: {@code GET /api/tags/browse} with its sorts, the name filter, the distinct
 * live entry counts, and the full-mode rows ({@code hidden}). The normal-mode leak cases are in HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TagBrowseTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void login() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);

		// visible: Alpha (Drama, Action) and Beta (Drama); hidden entry Gamma (Drama, Horror); trashed Delta (Western)
		api.createId(normal, movie("Alpha").known("tag", List.of("Drama", "Action", "Secret")));
		api.createId(normal, movie("Beta").known("tag", List.of("Drama")));
		api.createId(full, movie("Gamma").with("hidden", true).known("tag", List.of("Drama", "Horror")));
		UUID trashed = api.createId(normal, movie("Delta").known("tag", List.of("Western")));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		// the tag of the visible Alpha is hidden (a full-mode decision)
		jdbc.update("update tag set hidden = true where name = 'Secret'");
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private JsonNode browse(Cookie session, String query) throws Exception {
		MockHttpServletResponse r = api.get(session, "/api/tags/browse" + (query.isEmpty() ? "" : "?" + query));
		assertThat(r.getStatus()).as("GET /api/tags/browse?" + query).isEqualTo(200);
		return read(r);
	}

	private MockHttpServletResponse withQ(Cookie session, String q) throws Exception {
		MockHttpServletResponse r = mvc
			.perform(MockMvcRequestBuilders.get("/api/tags/browse").queryParam("q", q).cookie(session))
			.andReturn()
			.getResponse();
		assertThat(r.getStatus()).as("GET /api/tags/browse with q=[" + q + "]").isEqualTo(200);
		return r;
	}

	private static List<String> names(JsonNode rows) {
		List<String> names = new ArrayList<>();
		rows.forEach(r -> names.add(r.at("/tag/name").asString()));
		return names;
	}

	private static List<Long> counts(JsonNode rows) {
		List<Long> counts = new ArrayList<>();
		rows.forEach(r -> counts.add(r.get("entryCount").asLong()));
		return counts;
	}

	@Test
	void normalModeListsOnlyVisibleTagsUsedByVisibleLiveEntries() throws Exception {
		JsonNode rows = browse(normal, "");
		assertThat(names(rows)).containsExactly("Action", "Drama");
		assertThat(counts(rows)).containsExactly(1L, 2L);
		// no hidden property at all, not even false
		assertThat(rows.toString()).doesNotContain("hidden").doesNotContain("Secret").doesNotContain("Horror")
			.doesNotContain("Western");
	}

	@Test
	void fullModeListsEveryTagOfALiveEntryWithItsFlag() throws Exception {
		JsonNode rows = browse(full, "");
		assertThat(names(rows)).containsExactly("Action", "Drama", "Horror", "Secret");
		assertThat(counts(rows)).containsExactly(1L, 3L, 1L, 1L);
		assertThat(rows.get(3).at("/tag/hidden").asBoolean()).isTrue();
		assertThat(rows.get(1).at("/tag/hidden").asBoolean()).isFalse();
		assertThat(rows.toString()).doesNotContain("Western");
	}

	@Test
	void sortByEntriesPutsTheMostUsedFirstThenName() throws Exception {
		assertThat(names(browse(normal, "sort=entries"))).containsExactly("Drama", "Action");
		assertThat(names(browse(full, "sort=entries"))).containsExactly("Drama", "Action", "Horror", "Secret");
		assertThat(names(browse(full, "sort=ENTRIES"))).startsWith("Drama");
	}

	@Test
	void nameFilterIsTrimmedAndIgnoresCase() throws Exception {
		assertThat(names(browse(normal, "q=DRA"))).containsExactly("Drama");
		// spaces are passed as decoded parameter values (a raw %20 in the template would not be decoded by MockMvc)
		assertThat(names(read(withQ(normal, "  ")))).containsExactly("Action", "Drama");
		assertThat(names(read(withQ(full, " ROR ")))).containsExactly("Horror");
		assertThat(browse(normal, "q=nothing-like-this")).isEmpty();
	}

	@Test
	void deletingATagIsFullOnlyAndRemovesItFromEveryEntryHiddenOnesIncluded() throws Exception {
		UUID drama = jdbc.queryForObject("select id from tag where name = 'Drama'", UUID.class);
		// normal mode: the path doesn't exist, nothing changes (same answer as an unknown path)
		for (Cookie session : new Cookie[] { normal, null }) {
			MockHttpServletResponse r = api.send(session, org.springframework.http.HttpMethod.DELETE,
					"/api/tags/" + drama, null);
			MockHttpServletResponse unknown = api.send(session, org.springframework.http.HttpMethod.DELETE,
					"/api/zz-unknown/" + drama, null);
			assertThat(EntryApi.whole(r)).isEqualTo(EntryApi.whole(unknown));
		}
		assertThat(jdbc.queryForObject("select count(*) from entry_tag where tag_id = ?", Integer.class, drama))
			.isEqualTo(3);
		// the count the page shows (visible live entries) is 2; the delete takes the hidden entry's link too
		assertThat(browse(full, "q=Drama").get(0).get("entryCount").asInt()).isEqualTo(3);
		assertThat(browse(normal, "q=Drama").get(0).get("entryCount").asInt()).isEqualTo(2);
		assertThat(api.send(full, org.springframework.http.HttpMethod.DELETE, "/api/tags/" + UUID.randomUUID(), null)
			.getStatus()).isEqualTo(404);
		MockHttpServletResponse done = api.send(full, org.springframework.http.HttpMethod.DELETE,
				"/api/tags/" + drama, null);
		assertThat(done.getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from tag where id = ?", Integer.class, drama)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry_tag where tag_id = ?", Integer.class, drama))
			.isZero();
		assertThat(names(browse(full, "q=Drama"))).isEmpty();
		// the entries themselves stay, with their other tags
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(4);
		assertThat(names(browse(normal, ""))).containsExactly("Action");
	}

	@Test
	void unknownSortIsA400KeyedSort()throws Exception {
		MockHttpServletResponse r = api.get(normal, "/api/tags/browse?sort=random");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(r.getContentAsString()).contains("sort");
	}

}
