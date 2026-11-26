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
 * The Genres page's endpoint end to end: {@code GET /api/genres/browse} with its sorts, the name filter, the distinct
 * live entry counts, and the full-mode rows ({@code hidden}). The normal-mode leak cases are in HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class GenreBrowseTest {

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
		api.createId(normal, movie("Alpha").known("genre", List.of("Drama", "Action", "Secret")));
		api.createId(normal, movie("Beta").known("genre", List.of("Drama")));
		api.createId(full, movie("Gamma").with("hidden", true).known("genre", List.of("Drama", "Horror")));
		UUID trashed = api.createId(normal, movie("Delta").known("genre", List.of("Western")));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		// the genre of the visible Alpha is hidden (a full-mode decision)
		jdbc.update("update genre set hidden = true where name = 'Secret'");
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private JsonNode browse(Cookie session, String query) throws Exception {
		MockHttpServletResponse r = api.get(session, "/api/genres/browse" + (query.isEmpty() ? "" : "?" + query));
		assertThat(r.getStatus()).as("GET /api/genres/browse?" + query).isEqualTo(200);
		return read(r);
	}

	private MockHttpServletResponse withQ(Cookie session, String q) throws Exception {
		MockHttpServletResponse r = mvc
			.perform(MockMvcRequestBuilders.get("/api/genres/browse").queryParam("q", q).cookie(session))
			.andReturn()
			.getResponse();
		assertThat(r.getStatus()).as("GET /api/genres/browse with q=[" + q + "]").isEqualTo(200);
		return r;
	}

	private static List<String> names(JsonNode rows) {
		List<String> names = new ArrayList<>();
		rows.forEach(r -> names.add(r.at("/genre/name").asString()));
		return names;
	}

	private static List<Long> counts(JsonNode rows) {
		List<Long> counts = new ArrayList<>();
		rows.forEach(r -> counts.add(r.get("entryCount").asLong()));
		return counts;
	}

	@Test
	void normalModeListsOnlyVisibleGenresUsedByVisibleLiveEntries() throws Exception {
		JsonNode rows = browse(normal, "");
		assertThat(names(rows)).containsExactly("Action", "Drama");
		assertThat(counts(rows)).containsExactly(1L, 2L);
		// no hidden property at all, not even false
		assertThat(rows.toString()).doesNotContain("hidden").doesNotContain("Secret").doesNotContain("Horror")
			.doesNotContain("Western");
	}

	@Test
	void fullModeListsEveryGenreOfALiveEntryWithItsFlag() throws Exception {
		JsonNode rows = browse(full, "");
		assertThat(names(rows)).containsExactly("Action", "Drama", "Horror", "Secret");
		assertThat(counts(rows)).containsExactly(1L, 3L, 1L, 1L);
		assertThat(rows.get(3).at("/genre/hidden").asBoolean()).isTrue();
		assertThat(rows.get(1).at("/genre/hidden").asBoolean()).isFalse();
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
	void unknownSortIsA400KeyedSort() throws Exception {
		MockHttpServletResponse r = api.get(normal, "/api/genres/browse?sort=random");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(r.getContentAsString()).contains("sort");
	}

}
