package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * Studios and networks (step 21, plan.md → Feature 12): two more label kinds, written as name lists like genres, with
 * their own hidden flag (full mode only). The TMDB side is in {@code TmdbStudioNetworkTest}, the hidden-mode checklist in
 * {@code HiddenModeLeakTest}.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class StudioNetworkTest {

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

	private static List<String> names(JsonNode entry, String property) {
		return entry.get(property).findValuesAsString("name");
	}

	private MockHttpServletResponse patchLabel(Cookie session, String kind, UUID id, String json) throws Exception {
		return mvc
			.perform(patch("/api/" + kind + "/" + id).cookie(session).contentType(MediaType.APPLICATION_JSON).content(json))
			.andReturn()
			.getResponse();
	}

	@Test
	void studiosAndNetworksAreWrittenAsNameListsAndShownByName() throws Exception {
		JsonNode show = read(api.create(normal, series("Euphoria").known("studio", List.of("A24", " HBO Films "))
			.known("network", List.of("HBO"))));
		assertThat(names(show, "studios")).containsExactly("A24", "HBO Films");
		assertThat(names(show, "networks")).containsExactly("HBO");
		assertThat(show.get("fieldStates").get("studio").asString()).isEqualTo("KNOWN");
		assertThat(show.get("fieldStates").get("network").asString()).isEqualTo("KNOWN");
		UUID id = UUID.fromString(show.get("id").asString());

		// replace, linking an existing name ignoring case (it keeps its spelling); the same name twice counts once
		JsonNode movie = read(api.create(normal, movie("Moonlight").known("studio", List.of("a24", "Plan B", "PLAN b"))));
		assertThat(names(movie, "studios")).containsExactly("A24", "Plan B");
		assertThat(movie.get("networks")).isEmpty();
		assertThat(movie.get("fieldStates").has("network")).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isEqualTo(3);

		// replace and clear
		JsonNode updated = read(api.update(normal, id, body().known("studio", List.of("Plan B"))));
		assertThat(names(updated, "studios")).containsExactly("Plan B");
		assertThat(names(updated, "networks")).as("untouched").containsExactly("HBO");
		updated = read(api.update(normal, id, body().missing("studio").known("network", List.of())));
		assertThat(updated.get("studios")).isEmpty();
		assertThat(updated.get("networks")).isEmpty();
		assertThat(updated.get("fieldStates").get("studio").asString()).isEqualTo("MISSING");
		assertThat(updated.get("fieldStates").get("network").asString()).isEqualTo("MISSING");
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).as("never deleted").isEqualTo(3);

		// suggestions: only labels of live entries the session sees
		assertThat(read(api.get(normal, "/api/studios")).findValuesAsString("name")).containsExactly("A24", "Plan B");
		assertThat(read(api.get(normal, "/api/studios?q=plan")).findValuesAsString("name")).containsExactly("Plan B");
		assertThat(read(api.get(normal, "/api/networks"))).isEmpty();
	}

	@Test
	void malformedUnknownOrMisplacedValuesAre400() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("Heat").known("network", List.of("HBO")));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("network").asString()).isEqualTo("Network does not apply to MOVIE");

		r = api.create(normal, movie("Heat").known("studio", List.of(" ")));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("studio").asString()).isEqualTo("Studio must be a list of names");

		// not a list at all (Jackson's error path): keyed by the field key, like genres (review R105)
		r = api.create(normal, movie("Heat").known("studio", "A24"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("studio").asString()).isEqualTo("Studio must be a list");
		assertThat(read(r).get("errors").has("studios")).isFalse();
		r = api.create(normal, series("Lost").known("network", "ABC"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("network").asString()).isEqualTo("Network must be a list");

		r = api.create(normal, movie("Heat").known("studio", List.of("x".repeat(301))));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("studio").asString())
			.isEqualTo("Studio names must be at most 300 characters");
		assertThat(api.create(normal, movie("Heat").known("studio", List.of("x".repeat(300)))).getStatus())
			.isEqualTo(201);

		r = api.create(normal, series("Lost").unknown("network"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("network").asString())
			.isEqualTo("Network can't be unknown; leave them empty instead");
		assertThat(jdbc.queryForObject("select count(*) from entry where title = 'Lost'", Integer.class)).isZero();
	}

	@Test
	void onlyFullModeHidesAStudioOrNetworkAndOnlyTheLabel() throws Exception {
		UUID id = api.createId(full, series("Succession").known("studio", List.of("Gary Sanchez"))
			.known("network", List.of("HBO")));
		UUID studio = jdbc.queryForObject("select id from studio", UUID.class);
		UUID network = jdbc.queryForObject("select id from network", UUID.class);

		JsonNode hidden = read(patchLabel(full, "studios", studio, "{\"hidden\":true}"));
		assertThat(hidden.get("hidden").asBoolean()).isTrue();
		assertThat(read(patchLabel(full, "networks", network, "{\"hidden\":true}")).get("hidden").asBoolean()).isTrue();
		// a normal session: the path doesn't exist (HiddenModeLeakTest compares the whole answer)
		assertThat(patchLabel(normal, "studios", studio, "{\"hidden\":false}").getStatus()).isEqualTo(404);
		assertThat(patchLabel(full, "studios", UUID.randomUUID(), "{\"hidden\":true}").getStatus()).isEqualTo(404);

		JsonNode normalView = read(api.entry(normal, id));
		assertThat(normalView.get("studios")).isEmpty();
		assertThat(normalView.get("networks")).isEmpty();
		assertThat(read(api.get(normal, "/api/studios"))).isEmpty();
		JsonNode fullView = read(api.entry(full, id));
		assertThat(fullView.get("studios").get(0).get("hidden").asBoolean()).isTrue();
		assertThat(fullView.get("networks").get(0).get("hidden").asBoolean()).isTrue();

		// full mode links the hidden one by name; normal mode creates a separate visible one
		JsonNode other = read(api.create(full, movie("Step Brothers").known("studio", List.of("gary sanchez"))));
		assertThat(other.get("studios").get(0).get("id").asString()).isEqualTo(studio.toString());
		read(api.create(normal, movie("Anchorman").known("studio", List.of("Gary Sanchez"))));
		assertThat(jdbc.queryForObject("select count(*) from studio where name = 'Gary Sanchez'", Integer.class))
			.isEqualTo(2);

		// unhide: the label shows again
		patchLabel(full, "studios", studio, "{\"hidden\":false}");
		assertThat(names(read(api.entry(normal, id)), "studios")).containsExactly("Gary Sanchez");
	}

}
