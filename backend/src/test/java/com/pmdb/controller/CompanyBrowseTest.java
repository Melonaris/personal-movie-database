package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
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
 * The Studios and Networks page's endpoints end to end (plan.md → Feature 17): {@code GET /api/studios/browse} and
 * {@code GET /api/networks/browse} with their sorts, the name filter, the distinct live entry counts, and the full-mode
 * rows ({@code hidden}). The normal-mode leak cases are in HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class CompanyBrowseTest {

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

		// visible: Alpha (A24, Neon, Secret Studio; HBO) and Beta (A24); hidden entry Gamma (A24, Hidden Films; HBO,
		// Hulu); trashed Delta (Trash Pictures; Trash Network)
		api.createId(normal, series("Alpha").known("studio", List.of("A24", "Neon", "Secret Studio"))
			.known("network", List.of("HBO", "Secret Network")));
		api.createId(normal, movie("Beta").known("studio", List.of("A24")));
		api.createId(full, series("Gamma").with("hidden", true)
			.known("studio", List.of("A24", "Hidden Films"))
			.known("network", List.of("HBO", "Hulu")));
		UUID trashed = api.createId(normal, series("Delta").known("studio", List.of("Trash Pictures"))
			.known("network", List.of("Trash Network")));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		// the studio and the network of the visible Alpha are hidden (a full-mode decision)
		jdbc.update("update studio set hidden = true where name = 'Secret Studio'");
		jdbc.update("update network set hidden = true where name = 'Secret Network'");
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private JsonNode browse(Cookie session, String kind, String query) throws Exception {
		String url = "/api/" + kind + "/browse" + (query.isEmpty() ? "" : "?" + query);
		MockHttpServletResponse r = api.get(session, url);
		assertThat(r.getStatus()).as("GET " + url).isEqualTo(200);
		return read(r);
	}

	private MockHttpServletResponse withQ(Cookie session, String kind, String q) throws Exception {
		MockHttpServletResponse r = mvc
			.perform(MockMvcRequestBuilders.get("/api/" + kind + "/browse").queryParam("q", q).cookie(session))
			.andReturn()
			.getResponse();
		assertThat(r.getStatus()).as("GET /api/" + kind + "/browse with q=[" + q + "]").isEqualTo(200);
		return r;
	}

	private static List<String> names(JsonNode rows) {
		List<String> names = new ArrayList<>();
		rows.forEach(r -> names.add(r.at("/label/name").asString()));
		return names;
	}

	private static List<Long> counts(JsonNode rows) {
		List<Long> counts = new ArrayList<>();
		rows.forEach(r -> counts.add(r.get("entryCount").asLong()));
		return counts;
	}

	@Test
	void normalModeListsOnlyVisibleStudiosUsedByVisibleLiveEntries() throws Exception {
		JsonNode rows = browse(normal, "studios", "");
		assertThat(names(rows)).containsExactly("A24", "Neon");
		assertThat(counts(rows)).containsExactly(2L, 1L);
		// no hidden property at all, not even false
		assertThat(rows.toString()).doesNotContain("hidden").doesNotContain("Secret").doesNotContain("Hidden Films")
			.doesNotContain("Trash");
	}

	@Test
	void normalModeListsOnlyVisibleNetworksUsedByVisibleLiveEntries() throws Exception {
		JsonNode rows = browse(normal, "networks", "");
		assertThat(names(rows)).containsExactly("HBO");
		assertThat(counts(rows)).containsExactly(1L);
		assertThat(rows.toString()).doesNotContain("hidden").doesNotContain("Secret").doesNotContain("Hulu")
			.doesNotContain("Trash");
	}

	@Test
	void fullModeListsEveryStudioAndNetworkOfALiveEntryWithItsFlag() throws Exception {
		JsonNode studios = browse(full, "studios", "");
		assertThat(names(studios)).containsExactly("A24", "Hidden Films", "Neon", "Secret Studio");
		assertThat(counts(studios)).containsExactly(3L, 1L, 1L, 1L);
		assertThat(studios.get(3).at("/label/hidden").asBoolean()).isTrue();
		assertThat(studios.get(0).at("/label/hidden").asBoolean()).isFalse();
		assertThat(studios.toString()).doesNotContain("Trash");

		JsonNode networks = browse(full, "networks", "");
		assertThat(names(networks)).containsExactly("HBO", "Hulu", "Secret Network");
		assertThat(counts(networks)).containsExactly(2L, 1L, 1L);
		assertThat(networks.get(2).at("/label/hidden").asBoolean()).isTrue();
		assertThat(networks.toString()).doesNotContain("Trash");
	}

	@Test
	void sortByEntriesPutsTheMostUsedFirstThenName() throws Exception {
		assertThat(names(browse(normal, "studios", "sort=entries"))).containsExactly("A24", "Neon");
		assertThat(names(browse(full, "studios", "sort=entries"))).containsExactly("A24", "Hidden Films", "Neon",
				"Secret Studio");
		assertThat(names(browse(full, "networks", "sort=ENTRIES"))).containsExactly("HBO", "Hulu", "Secret Network");
	}

	@Test
	void nameFilterIsTrimmedAndIgnoresCase() throws Exception {
		assertThat(names(browse(normal, "studios", "q=NEO"))).containsExactly("Neon");
		assertThat(names(read(withQ(normal, "studios", "  ")))).containsExactly("A24", "Neon");
		assertThat(names(read(withQ(full, "networks", " HUL ")))).containsExactly("Hulu");
		assertThat(browse(normal, "studios", "q=nothing-like-this")).isEmpty();
		assertThat(browse(normal, "networks", "q=nothing-like-this")).isEmpty();
	}

	@Test
	void unknownSortIsA400KeyedSort() throws Exception {
		for (String kind : List.of("studios", "networks")) {
			MockHttpServletResponse r = api.get(normal, "/api/" + kind + "/browse?sort=random");
			assertThat(r.getStatus()).isEqualTo(400);
			assertThat(r.getContentAsString()).contains("sort");
		}
	}

}
