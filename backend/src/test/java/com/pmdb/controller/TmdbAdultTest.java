package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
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
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Step 10: TMDB's adult titles exist only in full mode. Against fixtures derived from the recordings (no real adult
 * content, see TmdbWireMockConfiguration): movie 990100 and tv 990110 are flagged {@code adult}, movie 990101
 * {@code softcore}; the search "fake adult" finds them.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TmdbAdultTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	WireMockServer tmdb;

	@Autowired
	CacheManager caches;

	EntryApi api;

	Cookie normal;

	Cookie full;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
		tmdb.resetRequests();
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	private JsonNode ok(MockHttpServletResponse r) throws Exception {
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private static List<Integer> ids(JsonNode results) {
		List<Integer> result = new ArrayList<>();
		results.forEach(n -> result.add(n.get("tmdbId").asInt()));
		return result;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// 10.1 search: include_adult by mode, one cache per mode
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void normalModeSearchNeverReturnsAdultTitlesNorAsksForThem() throws Exception {
		MockHttpServletResponse movies = api.get(normal, "/api/tmdb/search?type=MOVIE&query=fake adult");
		assertThat(ids(ok(movies))).containsExactly(990101);
		assertThat(movies.getContentAsString()).doesNotContainIgnoringCase("adult test");
		// the tv fixture answers with an adult title whatever include_adult says: normal mode drops it itself
		assertThat(ok(api.get(normal, "/api/tmdb/search?type=SERIES&query=fake adult"))).isEmpty();
		for (String path : List.of("/3/search/movie", "/3/search/tv")) {
			tmdb.verify(1, getRequestedFor(urlPathEqualTo(path)).withQueryParam("include_adult", equalTo("false")));
		}
		assertThat(tmdb.getAllServeEvents()).noneMatch(e -> e.getRequest().getUrl().contains("include_adult=true"));
	}

	@Test
	void fullModeSearchAsksForAdultTitlesAndFindsThem() throws Exception {
		assertThat(ids(ok(api.get(full, "/api/tmdb/search?type=MOVIE&query=fake adult")))).containsExactly(990100,
				990101);
		assertThat(ids(ok(api.get(full, "/api/tmdb/search?type=SERIES&query=fake adult")))).containsExactly(990110);
		assertThat(tmdb.getAllServeEvents()).hasSize(2)
			.allMatch(e -> e.getRequest().getUrl().contains("include_adult=true"));
	}

	@Test
	void aFullModeSearchNeverAnswersANormalModeOne() throws Exception {
		ok(api.get(full, "/api/tmdb/search?type=MOVIE&query=fake adult"));
		ok(api.get(full, "/api/tmdb/search?type=MOVIE&query=fake adult"));
		// cached within full mode
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/search/movie")));

		assertThat(ids(ok(api.get(normal, "/api/tmdb/search?type=MOVIE&query=fake adult")))).containsExactly(990101);
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/search/movie")));
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/search/movie")).withQueryParam("include_adult",
				equalTo("false")));
		// and the normal-mode answer doesn't end up in full mode either
		assertThat(ids(ok(api.get(full, "/api/tmdb/search?type=MOVIE&query=fake adult")))).containsExactly(990100,
				990101);
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/search/movie")));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// 10.2 preview, diff and genre linking: in normal mode an adult id is an id TMDB doesn't know
	// -----------------------------------------------------------------------------------------------------------------

	/** An id TMDB has no movie or tv show for (the fixtures' 404). */
	static final int NONEXISTENT = 1;

	/** Status, every header and the body of a response. */
	private static List<Object> whole(MockHttpServletResponse r) throws Exception {
		List<Object> result = new ArrayList<>();
		result.add(r.getStatus());
		for (String name : r.getHeaderNames().stream().sorted().toList()) {
			result.add(name + ": " + r.getHeaders(name));
		}
		result.add(r.getContentAsString());
		return result;
	}

	private void assertSameAnswer(MockHttpServletResponse adult, MockHttpServletResponse nonexistent)
			throws Exception {
		assertThat(whole(adult)).isEqualTo(whole(nonexistent));
	}

	@Test
	void aNormalModePreviewOfAnAdultIdIsExactlyTheAnswerForANonexistentId() throws Exception {
		for (String type : List.of("MOVIE", "SERIES")) {
			int adult = type.equals("MOVIE") ? 990100 : 990110;
			MockHttpServletResponse nonexistent = api.get(normal,
					"/api/tmdb/preview?type=" + type + "&tmdbId=" + NONEXISTENT);
			assertThat(nonexistent.getStatus()).isEqualTo(404);
			assertSameAnswer(api.get(normal, "/api/tmdb/preview?type=" + type + "&tmdbId=" + adult), nonexistent);
			// full mode sees the title
			assertThat(ok(api.get(full, "/api/tmdb/preview?type=" + type + "&tmdbId=" + adult)).get("title").asString())
				.startsWith("Fake Adult Test");
		}
		// a softcore title that isn't flagged adult is an ordinary title in normal mode
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990101")).get("title").asString())
			.isEqualTo("Fake Softcore Test Movie");
	}

	@Test
	void aNormalModeDiffOfAnAdultIdIsExactlyTheAnswerForANonexistentId() throws Exception {
		// visible entries made in full mode: normal mode sees them, but not their TMDB title
		UUID adultMovie = api.createId(full, EntryApi.movie("A").known("tmdbId", 990100));
		UUID unknownMovie = api.createId(full, EntryApi.movie("B").known("tmdbId", NONEXISTENT));
		UUID adultSeries = api.createId(full, EntryApi.series("C").known("tmdbId", 990110));
		UUID unknownSeries = api.createId(full, EntryApi.series("D").known("tmdbId", NONEXISTENT));
		MockHttpServletResponse nonexistent = api.get(normal, "/api/entries/" + unknownMovie + "/tmdb-diff");
		assertThat(nonexistent.getStatus()).isEqualTo(400);
		assertThat(read(nonexistent).get("errors").has("tmdbId")).isTrue();
		assertSameAnswer(api.get(normal, "/api/entries/" + adultMovie + "/tmdb-diff"), nonexistent);
		assertSameAnswer(api.get(normal, "/api/entries/" + adultSeries + "/tmdb-diff"),
				api.get(normal, "/api/entries/" + unknownSeries + "/tmdb-diff"));
		// full mode compares them
		assertThat(ok(api.get(full, "/api/entries/" + adultMovie + "/tmdb-diff")).get("differing").toString())
			.contains("title");
	}

	@Test
	void normalModeCanNotLinkTheGenresOfAnAdultTitle() throws Exception {
		List<Integer> before = List.of(jdbc.queryForObject("select count(*) from entry", Integer.class),
				jdbc.queryForObject("select count(*) from genre", Integer.class));
		MockHttpServletResponse adult = api.create(normal,
				EntryApi.movie("A").known("tmdbId", 990100).with("tmdbGenreIds", List.of(80)));
		MockHttpServletResponse nonexistent = api.create(normal,
				EntryApi.movie("A").known("tmdbId", NONEXISTENT).with("tmdbGenreIds", List.of(80)));
		assertThat(adult.getStatus()).isEqualTo(400);
		assertSameAnswer(adult, nonexistent);
		assertThat(List.of(jdbc.queryForObject("select count(*) from entry", Integer.class),
				jdbc.queryForObject("select count(*) from genre", Integer.class)))
			.isEqualTo(before);
		// taking TMDB's genres over on the comparison screen: the same
		UUID entry = api.createId(full, EntryApi.movie("A").known("tmdbId", 990100));
		UUID other = api.createId(full, EntryApi.movie("B").known("tmdbId", NONEXISTENT));
		assertSameAnswer(api.update(normal, entry, EntryApi.body().with("tmdbGenreIds", List.of(80))),
				api.update(normal, other, EntryApi.body().with("tmdbGenreIds", List.of(80))));
	}

	@Test
	void normalModeCachesNoAdultTitleAndFullModeKeepsItsOwn() throws Exception {
		ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=990100"));
		ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=990100"));
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/movie/990100")));
		// normal mode: asked every time, like an id TMDB doesn't know (errors are never cached)
		for (int i = 0; i < 2; i++) {
			assertThat(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990100").getStatus()).isEqualTo(404);
			assertThat(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=" + NONEXISTENT).getStatus())
				.isEqualTo(404);
		}
		tmdb.verify(3, getRequestedFor(urlPathEqualTo("/3/movie/990100")));
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/movie/" + NONEXISTENT)));
		// full mode still answers from its own cache
		ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=990100"));
		tmdb.verify(3, getRequestedFor(urlPathEqualTo("/3/movie/990100")));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// 10.3 full mode pre-ticks "hidden" for adult and softcore titles; normal mode never sees the pre-tick
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theFullModePreviewPreTicksHiddenForAdultAndSoftcoreTitles() throws Exception {
		for (String preview : List.of("type=MOVIE&tmdbId=990100", "type=MOVIE&tmdbId=990101",
				"type=SERIES&tmdbId=990110")) {
			assertThat(ok(api.get(full, "/api/tmdb/preview?" + preview)).get("hidden").asBoolean()).as(preview)
				.isTrue();
		}
		for (String preview : List.of("type=MOVIE&tmdbId=949", "type=SERIES&tmdbId=1396")) {
			JsonNode p = ok(api.get(full, "/api/tmdb/preview?" + preview));
			assertThat(p.has("hidden")).as(preview + ": full mode always has the toggle's default").isTrue();
			assertThat(p.get("hidden").asBoolean()).as(preview).isFalse();
		}
	}

	@Test
	void normalModeNeverSeesThePreTick() throws Exception {
		// a softcore title is no adult one: normal mode may preview it, but nothing tells it the flag
		JsonNode softcore = ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990101"));
		ObjectNode fullWithoutHidden = (ObjectNode) ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=990101"));
		fullWithoutHidden.remove("hidden");
		assertThat(softcore).isEqualTo(fullWithoutHidden);
		assertThat(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990101").getContentAsString())
			.doesNotContainIgnoringCase("hidden")
			.doesNotContain("\"adult\"")
			.doesNotContain("\"softcore\"");
	}

	/** The add flow in full mode: the preview's values, its {@code hidden} default (or the user's), a status. */
	private JsonNode addFromFullPreview(String type, int tmdbId, Boolean overrideHidden) throws Exception {
		ObjectNode request = (ObjectNode) ok(api.get(full, "/api/tmdb/preview?type=" + type + "&tmdbId=" + tmdbId));
		request.remove("seasonCount");
		request.remove("totalEpisodes");
		ArrayNode ids = JsonNodeFactory.instance.arrayNode();
		request.get("genres").forEach(g -> ids.add(g.get("tmdbGenreId").asInt()));
		request.remove("genres");
		request.set("tmdbGenreIds", ids);
		if (overrideHidden != null) {
			request.put("hidden", overrideHidden);
		}
		request.put("status", "WANT_TO_WATCH");
		request.set("unknownFields", JsonNodeFactory.instance.arrayNode().add("rating"));
		MockHttpServletResponse created = mvc
			.perform(MockMvcRequestBuilders.post("/api/entries")
				.cookie(full)
				.contentType(MediaType.APPLICATION_JSON)
				.content(request.toString()))
			.andReturn()
			.getResponse();
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		return read(created);
	}

	@Test
	void fullModeAddsAnAdultTitleHiddenUnlessUnticked() throws Exception {
		JsonNode movie = addFromFullPreview("MOVIE", 990100, null);
		assertThat(movie.get("hidden").asBoolean()).isTrue();
		assertThat(movie.get("title").asString()).isEqualTo("Fake Adult Test Movie");
		assertThat(movie.get("genres")).hasSize(3); // linked by TMDB genre id, like any TMDB title
		JsonNode series = addFromFullPreview("SERIES", 990110, null);
		assertThat(series.get("hidden").asBoolean()).isTrue();
		assertThat(series.get("seasonCount").asInt()).isEqualTo(5);

		// in normal mode they can be neither found nor opened, and the duplicate check doesn't see them
		for (JsonNode e : List.of(movie, series)) {
			assertThat(api.get(normal, "/api/entries/" + e.get("id").asString()).getStatus()).isEqualTo(404);
		}
		assertThat(ok(api.get(normal, "/api/entries/similar?type=MOVIE&tmdbId=990100"))).isEmpty();
		assertThat(ok(api.get(normal, "/api/entries/similar?title=Fake Adult Test Movie"))).isEmpty();
		assertThat(ok(api.get(normal, "/api/entries")).get("total").asInt()).isZero();
		// full mode's duplicate check does see it
		assertThat(ok(api.get(full, "/api/entries/similar?type=MOVIE&tmdbId=990100"))).singleElement()
			.satisfies(n -> assertThat(n.get("hidden").asBoolean()).isTrue());

		// the user can untick it
		JsonNode visible = addFromFullPreview("MOVIE", 990101, false);
		assertThat(visible.get("hidden").asBoolean()).isFalse();
		assertThat(api.get(normal, "/api/entries/" + visible.get("id").asString()).getStatus()).isEqualTo(200);
	}

}
