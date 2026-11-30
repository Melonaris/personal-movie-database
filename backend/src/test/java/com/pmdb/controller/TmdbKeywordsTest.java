package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * TMDB keywords as suggested tags (step 34, plan.md → Feature 25): the preview and the comparison screen carry them,
 * and a save links the chosen ones ({@code addTags}) as tags by name. The edge fixtures: movie 990400 ("Heat
 * (keywords)", 19 keywords after the mapper's rules, "heist" first) and series 990003 ("Breaking Bad (keywords)", 4).
 * Hidden tags are seeded to show that normal mode is told nothing about them.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TmdbKeywordsTest {

	/** Movie 990400's keywords as the preview carries them, in TMDB's order. */
	static final List<String> MOVIE_KEYWORDS = List.of("heist", "los angeles, california", "detective", "bank robbery",
			"shootout", "obsession", "cat and mouse", "career criminal", "neo-noir", "police", "betrayal", "crime epic",
			"showdown", "airport", "loneliness", "professional thief", "partner", "night", "remake");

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

	/** A tag row, linked to the given entries. */
	private UUID tag(String name, boolean hidden, UUID... entries) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into tag (id, name, hidden) values (?, ?, ?)", id, name, hidden);
		for (UUID entry : entries) {
			jdbc.update("insert into entry_tag (entry_id, tag_id) values (?, ?)", entry, id);
		}
		return id;
	}

	private JsonNode diff(Cookie session, UUID id) throws Exception {
		return ok(api.get(session, "/api/entries/" + id + "/tmdb-diff"));
	}

	private static List<String> names(JsonNode list) {
		return list.findValuesAsString("name");
	}

	@Test
	void thePreviewCarriesTmdbsKeywordsInTmdbsOrderInBothModes() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			JsonNode heat = ok(api.get(session, "/api/tmdb/preview?type=MOVIE&tmdbId=990400"));
			assertThat(names(heat.get("keywords"))).containsExactlyElementsOf(MOVIE_KEYWORDS);
			assertThat(heat.get("keywords").get(0).toString()).isEqualTo("{\"tmdbId\":990401,\"name\":\"heist\"}");
			JsonNode bb = ok(api.get(session, "/api/tmdb/preview?type=SERIES&tmdbId=990003"));
			assertThat(names(bb.get("keywords"))).containsExactly("drug dealer", "chemistry teacher", "new mexico",
					"cancer");
		}
		// TMDB sent none (the recorded fixtures predate step 34): an empty list
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("keywords")).isEmpty();
	}

	/**
	 * Hidden mode: the preview is not filtered by tags, so a keyword named like a hidden tag (also one a visible entry
	 * carries) is still offered in normal mode, exactly as without the hidden tag.
	 */
	@Test
	void inNormalModeAHiddenTagOfTheSameNameChangesNothingInThePreview() throws Exception {
		String before = ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990400")).get("keywords").toString();
		UUID visible = api.createId(normal, movie("Some movie"));
		tag("detective", true, visible);
		tag("HEIST", true);
		JsonNode after = ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990400"));
		assertThat(after.get("keywords").toString()).isEqualTo(before);
		assertThat(after.toString()).doesNotContain("\"hidden\"");
	}

	/** The comparison screen offers only what a save adds: keywords the entry carries as a tag (any case) are left out. */
	@Test
	void theComparisonScreenLeavesOutKeywordsTheEntryAlreadyCarries() throws Exception {
		UUID id = api.createId(normal,
				movie("Heat (keywords)").known("tmdbId", 990400).known("tag", List.of("HEIST", "Police", "own tag")));
		for (Cookie session : List.of(normal, full)) {
			JsonNode diff = diff(session, id);
			assertThat(names(diff.get("keywords"))).containsExactlyElementsOf(
					MOVIE_KEYWORDS.stream().filter(k -> !k.equals("heist") && !k.equals("police")).toList());
			assertThat(diff.get("differing").toString()).doesNotContain("keyword");
			assertThat(diff.get("current").has("keywords")).as("no keywords on the sides").isFalse();
			assertThat(diff.get("tmdb").has("keywords")).isFalse();
		}
	}

	/**
	 * Hidden mode: the comparison screen leaves out only keywords the entry carries as a tag the session sees. In normal
	 * mode a keyword that only the entry's hidden tag matches is offered like any other (choosing it makes a visible
	 * twin, as a typed tag would); full mode sees the hidden tag and leaves the keyword out.
	 */
	@Test
	void inNormalModeTheComparisonScreenOffersAKeywordOnlyAHiddenTagOfTheEntryMatches() throws Exception {
		UUID id = api.createId(normal, movie("Heat (keywords)").known("tmdbId", 990400));
		tag("Heist", true, id);
		JsonNode normalDiff = diff(normal, id);
		assertThat(names(normalDiff.get("keywords"))).containsExactlyElementsOf(MOVIE_KEYWORDS);
		assertThat(normalDiff.toString()).doesNotContain("\"hidden\"").doesNotContain("Heist");
		assertThat(names(diff(full, id).get("keywords"))).as("full mode sees the hidden tag")
			.doesNotContain("heist")
			.hasSize(MOVIE_KEYWORDS.size() - 1);
	}

	@Test
	void aSeriesComparisonScreenCarriesItsKeywords() throws Exception {
		UUID id = api.createId(normal,
				series("Breaking Bad (keywords)").known("tmdbId", 990003).known("tag", List.of("cancer")));
		assertThat(names(diff(normal, id).get("keywords"))).containsExactly("drug dealer", "chemistry teacher",
				"new mexico");
	}

}
