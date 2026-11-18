package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.pmdb.controller.EntryApi.movie;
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
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * TMDB search and preview through the API, against the WireMock fixtures (recorded TMDB responses). The
 * preview saves nothing; in normal mode it never shows a hidden genre.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TmdbApiTest {

	static final String SECRET = "zzsecret";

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
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	private JsonNode ok(MockHttpServletResponse r) throws Exception {
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private static List<String> texts(JsonNode list) {
		List<String> result = new ArrayList<>();
		list.forEach(n -> result.add(n.isObject() ? n.get("name").asString() : n.asString())); // genres: {tmdbGenreId, name}
		return result;
	}

	/** Row counts of every table an entry write touches. */
	private List<Integer> counts() {
		List<Integer> result = new ArrayList<>();
		for (String table : List.of("entry", "genre", "tag", "entry_genre", "entry_tag", "series_season",
				"entry_unknown_field")) {
			result.add(jdbc.queryForObject("select count(*) from " + table, Integer.class));
		}
		return result;
	}

	@Test
	void searchFindsMoviesAndSeries() throws Exception {
		JsonNode movies = ok(api.get(normal, "/api/tmdb/search?type=MOVIE&query=Heat"));
		assertThat(movies).hasSize(20);
		JsonNode heat = movies.get(0);
		assertThat(heat.get("tmdbId").asInt()).isEqualTo(949);
		assertThat(heat.get("type").asString()).isEqualTo("MOVIE");
		assertThat(heat.get("title").asString()).isEqualTo("Heat");
		assertThat(heat.get("year").asInt()).isEqualTo(1995);
		assertThat(heat.get("posterPath").asString()).startsWith("/");
		JsonNode lotr = ok(api.get(normal, "/api/tmdb/search?type=MOVIE&query=The Lord of the Rings"));
		assertThat(lotr).anySatisfy(m -> assertThat(m.has("year")).as("no release date yet").isFalse());

		JsonNode shows = ok(api.get(normal, "/api/tmdb/search?type=SERIES&query=breaking bad"));
		assertThat(shows).hasSize(5);
		assertThat(shows.get(0).get("tmdbId").asInt()).isEqualTo(1396);
		assertThat(ok(api.get(normal, "/api/tmdb/search?type=MOVIE&query=nothing at all"))).isEmpty();
	}

	@Test
	void searchNeedsATypeAndAQuery() throws Exception {
		MockHttpServletResponse noQuery = api.get(normal, "/api/tmdb/search?type=MOVIE&query= ");
		assertThat(noQuery.getStatus()).isEqualTo(400);
		assertThat(read(noQuery).get("errors").has("query")).isTrue();
		MockHttpServletResponse noType = api.get(normal, "/api/tmdb/search?query=Heat");
		assertThat(noType.getStatus()).isEqualTo(400);
		assertThat(read(noType).get("errors").has("type")).isTrue();
	}

	@Test
	void theMoviePreviewMapsEveryFieldTmdbKnows() throws Exception {
		JsonNode p = ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949"));
		assertThat(p.get("type").asString()).isEqualTo("MOVIE");
		assertThat(p.get("tmdbId").asInt()).isEqualTo(949);
		assertThat(p.get("title").asString()).isEqualTo("Heat");
		assertThat(p.get("originalTitle").asString()).isEqualTo("Heat");
		assertThat(p.get("releaseDate").asString()).isEqualTo("1995-12-15");
		assertThat(p.get("description").asString()).startsWith("Obsessive master thief");
		assertThat(p.get("posterPath").asString()).isEqualTo("/umSVjVdbVwtx5ryCA2QXL44Durm.jpg");
		assertThat(p.get("runtimeMinutes").asInt()).isEqualTo(170);
		assertThat(texts(p.get("genres"))).containsExactly("Crime", "Drama", "Action");
		assertThat(p.get("genres").get(0).get("tmdbGenreId").asInt()).isEqualTo(80);
		assertThat(p.has("seasons")).isFalse();
		assertThat(p.has("seriesStatus")).isFalse();
		assertThat(p.has("status")).as("TMDB never provides the watch status").isFalse();
	}

	@Test
	void theSeriesPreviewHasSeasonsAndTheAiringStatus() throws Exception {
		JsonNode p = ok(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=1396"));
		assertThat(p.get("title").asString()).isEqualTo("Breaking Bad");
		assertThat(p.get("seriesStatus").asString()).isEqualTo("ENDED");
		assertThat(p.get("seasonCount").asInt()).isEqualTo(5);
		assertThat(p.get("totalEpisodes").asInt()).isEqualTo(62);
		assertThat(p.get("seasons").get(0).get("seasonNumber").asInt()).isEqualTo(1);
		assertThat(p.get("seasons").get(0).get("episodeCount").asInt()).isEqualTo(7);
		assertThat(p.has("runtimeMinutes")).isFalse();
		JsonNode tlou = ok(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=100088"));
		assertThat(tlou.get("seriesStatus").asString()).isEqualTo("RETURNING");
		assertThat(tlou.get("seasonCount").asInt()).isEqualTo(2);
	}

	@Test
	void whatTmdbDoesNotProvideIsLeftOut() throws Exception {
		JsonNode p = ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=550000"));
		assertThat(p.get("title").asString()).isEqualTo("Untitled Short");
		for (String absent : List.of("releaseDate", "description", "posterPath", "runtimeMinutes")) {
			assertThat(p.has(absent)).as(absent).isFalse();
		}
		assertThat(p.get("genres")).isEmpty();
	}

	@Test
	void anIdTmdbDoesNotKnowIsABare404() throws Exception {
		MockHttpServletResponse r = api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=1");
		assertThat(r.getStatus()).isEqualTo(404);
		assertThat(r.getContentAsString()).isEmpty();
		assertThat(api.get(normal, "/api/tmdb/preview?type=MOVIE").getStatus()).isEqualTo(400);
		assertThat(api.get(normal, "/api/tmdb/preview?tmdbId=949").getStatus()).isEqualTo(400);
	}

	@Test
	void thePreviewSavesNothing() throws Exception {
		api.createId(normal, movie("Something else").known("genre", List.of("Drama")));
		List<Integer> before = counts();
		for (Cookie session : List.of(normal, full)) {
			ok(api.get(session, "/api/tmdb/preview?type=MOVIE&tmdbId=949"));
			ok(api.get(session, "/api/tmdb/preview?type=SERIES&tmdbId=1396"));
			ok(api.get(session, "/api/tmdb/search?type=MOVIE&query=Heat"));
		}
		assertThat(counts()).isEqualTo(before);
	}

	/** Empties every TMDB cache and the WireMock request log, so request counts start at zero. */
	private void freshCaches() {
		caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
		tmdb.resetRequests();
	}

	@Test
	void tmdbResponsesAreCachedWithinAMode() throws Exception {
		freshCaches();
		for (Cookie session : List.of(normal, full)) {
			ok(api.get(session, "/api/tmdb/preview?type=MOVIE&tmdbId=120"));
			ok(api.get(session, "/api/tmdb/preview?type=MOVIE&tmdbId=120"));
			ok(api.get(session, "/api/tmdb/search?type=SERIES&query=The Last of Us"));
			ok(api.get(session, "/api/tmdb/search?type=SERIES&query=The Last of Us"));
		}
		// once per mode
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/movie/120")));
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/search/tv")));
	}

	/**
	 * Review R7, item 2: a TMDB answer cached in full mode would make the same title answer faster in normal mode,
	 * a timing hint about titles handled in full mode. Each mode has its own caches.
	 */
	@Test
	void aFullModePreviewDoesNotPopulateTheNormalModeCache() throws Exception {
		freshCaches();
		ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=120"));
		ok(api.get(full, "/api/tmdb/search?type=SERIES&query=The Last of Us"));
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/movie/120")));
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/search/tv")));

		ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=120"));
		ok(api.get(normal, "/api/tmdb/search?type=SERIES&query=The Last of Us"));
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/movie/120")));
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/search/tv")));
	}

	/** The add flow end to end: the preview's values, plus the status the user chooses, are a valid create. */
	private JsonNode addFromPreview(String type, int tmdbId, String status) throws Exception {
		ObjectNode request = (ObjectNode) ok(api.get(normal, "/api/tmdb/preview?type=" + type + "&tmdbId=" + tmdbId));
		request.remove("seasonCount");
		request.remove("totalEpisodes");
		// applying TMDB's genres: their TMDB ids, resolved by the server
		ArrayNode ids = JsonNodeFactory.instance.arrayNode();
		request.get("genres").forEach(g -> ids.add(g.get("tmdbGenreId").asInt()));
		request.remove("genres");
		request.set("tmdbGenreIds", ids);
		request.put("status", status);
		// TMDB has no rating: the user answers it like any field TMDB lacks
		request.set("unknownFields", JsonNodeFactory.instance.arrayNode().add("rating"));
		MockHttpServletResponse created = mvc
			.perform(MockMvcRequestBuilders.post("/api/entries")
				.cookie(normal)
				.contentType(MediaType.APPLICATION_JSON)
				.content(request.toString()))
			.andReturn()
			.getResponse();
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		return read(created);
	}

	@Test
	void aMovieAndASeriesCanBeAddedFromTheirPreview() throws Exception {
		JsonNode heat = addFromPreview("MOVIE", 949, "WATCHED");
		assertThat(heat.get("title").asString()).isEqualTo("Heat");
		assertThat(heat.get("tmdbId").asInt()).isEqualTo(949);
		assertThat(heat.get("runtimeMinutes").asInt()).isEqualTo(170);
		assertThat(heat.get("genres")).hasSize(3);
		assertThat(heat.get("fieldStates").get("description").asString()).isEqualTo("KNOWN");

		JsonNode bb = addFromPreview("SERIES", 1396, "WANT_TO_WATCH");
		assertThat(bb.get("seriesStatus").asString()).isEqualTo("ENDED");
		assertThat(bb.get("seasonCount").asInt()).isEqualTo(5);
		assertThat(bb.get("totalEpisodes").asInt()).isEqualTo(62);
		assertThat(bb.get("status").asString()).isEqualTo("WANT_TO_WATCH");

		// TMDB genres were created once, with their TMDB ids, and are shared ("Drama" and "Crime" are on both)
		assertThat(jdbc.queryForObject("select count(*) from genre", Integer.class)).isEqualTo(3);
		assertThat(jdbc.queryForList("select tmdb_genre_id from genre order by tmdb_genre_id", Integer.class))
			.containsExactly(18, 28, 80);
		// right after adding, both are duplicates by TMDB id, and their comparison is clean
		JsonNode same = ok(api.get(normal, "/api/entries/similar?type=SERIES&tmdbId=1396"));
		assertThat(same).singleElement().satisfies(n -> assertThat(n.get("sameTmdbId").asBoolean()).isTrue());
		for (JsonNode e : List.of(heat, bb)) {
			assertThat(ok(api.get(normal, "/api/entries/" + e.get("id").asString() + "/tmdb-diff")).get("differing"))
				.isEmpty();
		}
	}

	/** Checklist: hidden genres never appear in the TMDB preview in normal mode. */
	@Test
	void inNormalModeThePreviewLeavesOutHiddenGenres() throws Exception {
		jdbc.update("insert into genre (id, tmdb_genre_id, name, hidden) values (?, 18, ?, true)", UUID.randomUUID(),
				"Drama");
		jdbc.update("insert into genre (id, tmdb_genre_id, name, hidden) values (?, 28, ?, true)", UUID.randomUUID(),
				SECRET + " action");
		MockHttpServletResponse r = api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949");
		assertThat(texts(ok(r).get("genres"))).containsExactly("Crime");
		assertThat(r.getContentAsString()).doesNotContainIgnoringCase("hidden").doesNotContain(SECRET);
		assertThat(texts(ok(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=1396")).get("genres")))
			.containsExactly("Crime");
		assertThat(texts(ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("genres")))
			.containsExactly("Crime", "Drama", "Action");
	}

	/** POST-free, but parameterised: the generic GET leak test calls these without parameters only. */
	@Test
	void inNormalModeNoTmdbEndpointRevealsHiddenEntries() throws Exception {
		api.createId(full, movie("Heat").with("hidden", true).known("tmdbId", 949));
		for (String url : List.of("/api/tmdb/search?type=MOVIE&query=Heat", "/api/tmdb/preview?type=MOVIE&tmdbId=949",
				"/api/entries/similar?title=Heat&type=MOVIE&tmdbId=949")) {
			MockHttpServletResponse r = api.get(normal, url);
			assertThat(r.getStatus()).as(url).isEqualTo(200);
			assertThat(r.getContentAsString()).as(url).doesNotContainIgnoringCase("hidden").doesNotContain("\"id\"");
		}
	}

}
