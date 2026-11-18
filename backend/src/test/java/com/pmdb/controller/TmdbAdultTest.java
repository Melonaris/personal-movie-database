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
import tools.jackson.databind.JsonNode;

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

}
