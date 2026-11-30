package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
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

	// -----------------------------------------------------------------------------------------------------------------
	// Saving: addTags
	// -----------------------------------------------------------------------------------------------------------------

	private JsonNode created(Cookie session, EntryApi.Body body) throws Exception {
		MockHttpServletResponse r = api.create(session, body);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		return read(r);
	}

	private JsonNode updated(Cookie session, UUID id, EntryApi.Body body) throws Exception {
		MockHttpServletResponse r = api.update(session, id, body);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private Instant updatedAt(UUID entry) {
		return jdbc.queryForObject("select updated_at from entry where id = ?", java.sql.Timestamp.class, entry)
			.toInstant();
	}

	private int tagRows(String name) {
		return jdbc.queryForObject("select count(*) from tag where lower(name) = lower(?)", Integer.class, name);
	}

	/**
	 * A create links the chosen keywords as tags by name, together with the tags typed in: an existing visible tag keeps
	 * its spelling, names repeated ignoring case and spaces around a name count once.
	 */
	@Test
	void aCreateLinksTheChosenKeywordsAsTags() throws Exception {
		api.createId(normal, movie("Other").known("tag", List.of("Detective")));
		JsonNode heat = created(normal, movie("Heat (keywords)").known("tmdbId", 990400)
			.known("tag", List.of("own"))
			.with("addTags", List.of("heist", "detective", "HEIST", "  police ")));
		assertThat(names(heat.get("tags"))).containsExactly("Detective", "heist", "own", "police");
		assertThat(heat.get("fieldStates").get("tag").asString()).isEqualTo("KNOWN");
		assertThat(tagRows("detective")).as("the existing tag is linked, not a second one").isEqualTo(1);
		assertThat(tagRows("heist")).isEqualTo(1);
		// without tags: addTags alone
		JsonNode bb = created(normal,
				series("Breaking Bad (keywords)").known("tmdbId", 990003).with("addTags", List.of("cancer")));
		assertThat(names(bb.get("tags"))).containsExactly("cancer");
	}

	/** An update only adds: the entry's tags stay, one it has (any case) is kept as it is, and updatedAt moves. */
	@Test
	void anUpdateOnlyAddsAndTouchesTheEntry() throws Exception {
		UUID id = api.createId(normal, movie("Heat (keywords)").known("tmdbId", 990400).known("tag", List.of("Own")));
		Instant before = updatedAt(id);
		JsonNode after = updated(normal, id, EntryApi.body().with("addTags", List.of("heist", "OWN")));
		assertThat(names(after.get("tags"))).containsExactly("heist", "Own");
		assertThat(tagRows("own")).isEqualTo(1);
		assertThat(updatedAt(id)).isAfter(before);
		// with tags in the same request: tags replace, then addTags adds
		JsonNode both = updated(normal, id,
				EntryApi.body().known("tag", List.of("mine")).with("addTags", List.of("police")));
		assertThat(names(both.get("tags"))).containsExactly("mine", "police");
		// an empty list changes nothing and doesn't touch the entry
		Instant unchanged = updatedAt(id);
		JsonNode none = updated(normal, id, EntryApi.body().with("addTags", List.of()));
		assertThat(names(none.get("tags"))).containsExactly("mine", "police");
		assertThat(updatedAt(id)).isEqualTo(unchanged);
	}

	/**
	 * Hidden mode: in normal mode a keyword is never linked to a hidden tag. Adding names a hidden tag has (one on the
	 * entry, one elsewhere) creates visible twins with the plain 200, leaves the hidden tags and their links as they
	 * were, and the response shows no hidden tag and no hidden property.
	 */
	@Test
	void inNormalModeAddTagsNeverLinksTouchesOrRevealsAHiddenTag() throws Exception {
		UUID id = api.createId(normal, movie("Heat (keywords)").known("tmdbId", 990400));
		UUID onEntry = tag("Detective", true, id);
		UUID elsewhere = tag("Heist", true);
		JsonNode after = updated(normal, id, EntryApi.body().with("addTags", List.of("detective", "heist")));
		assertThat(names(after.get("tags"))).containsExactly("detective", "heist");
		assertThat(after.toString()).doesNotContain("\"hidden\"").doesNotContain("Detective").doesNotContain("Heist");
		assertThat(jdbc.queryForObject("select count(*) from entry_tag where entry_id = ? and tag_id = ?", Integer.class,
				id, onEntry)).as("the hidden link stays").isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_tag where tag_id = ?", Integer.class, elsewhere))
			.as("the other hidden tag isn't linked").isZero();
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden and id in (?, ?)", Integer.class, onEntry,
				elsewhere)).as("both stay hidden").isEqualTo(2);
		// the same on create
		JsonNode created = created(normal,
				movie("Heat again").known("tmdbId", 990400).with("addTags", List.of("HEIST")));
		assertThat(created.toString()).doesNotContain("\"hidden\"").doesNotContain("Heist");
		assertThat(jdbc.queryForObject("select count(*) from entry_tag where tag_id = ?", Integer.class, elsewhere))
			.isZero();
	}

	/** Full mode sees every tag: a hidden tag the entry has is kept, and a hidden one elsewhere is linked by name. */
	@Test
	void inFullModeAddTagsKeepsAndLinksHiddenTagsByName() throws Exception {
		UUID id = api.createId(full, movie("Heat (keywords)").known("tmdbId", 990400));
		UUID onEntry = tag("Detective", true, id);
		UUID elsewhere = tag("Heist", true);
		JsonNode after = updated(full, id, EntryApi.body().with("addTags", List.of("detective", "heist")));
		assertThat(after.get("tags").findValuesAsString("id")).containsExactlyInAnyOrder(onEntry.toString(),
				elsewhere.toString());
		assertThat(tagRows("detective") + tagRows("heist")).as("no visible twin").isEqualTo(2);
	}

	@Test
	void addTagsMustBeNames() throws Exception {
		UUID id = api.createId(normal, movie("Heat (keywords)").known("tmdbId", 990400).known("tag", List.of("own")));
		for (List<String> bad : List.of(List.of(" "), java.util.Arrays.asList("ok", null))) {
			MockHttpServletResponse r = api.update(normal, id, EntryApi.body().with("addTags", bad));
			assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(400);
			assertThat(r.getContentAsString()).contains("addTags");
		}
		List<String> tooMany = java.util.stream.IntStream.range(0, 501).mapToObj(i -> "k" + i).toList();
		MockHttpServletResponse r = api.update(normal, id, EntryApi.body().with("addTags", tooMany));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(names(ok(api.entry(normal, id)).get("tags"))).as("nothing written").containsExactly("own");
	}

	@Test
	void aSeriesComparisonScreenCarriesItsKeywords() throws Exception {
		UUID id = api.createId(normal,
				series("Breaking Bad (keywords)").known("tmdbId", 990003).known("tag", List.of("cancer")));
		assertThat(names(diff(normal, id).get("keywords"))).containsExactly("drug dealer", "chemistry teacher",
				"new mexico");
	}

}
