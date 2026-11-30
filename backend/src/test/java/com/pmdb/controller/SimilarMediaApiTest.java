package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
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
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * {@code GET /api/entries/{id}/similar-media} (step 33, plan.md → Feature 24) through the API, against the WireMock
 * fixtures: the response's shape, the 404s, TMDB's 503 and one cache per mode. The rules themselves:
 * SimilarMediaServiceTest; normal mode with hidden data: HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class SimilarMediaApiTest {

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

	private String url(UUID id) {
		return "/api/entries/" + id + "/similar-media";
	}

	@Test
	void eachRecommendationHasItsTmdbValuesAndTheLibraryEntryWhenThereIsOne() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("tmdbId", 949));
		UUID theHeat = api.createId(normal, movie("The Heat").known("tmdbId", 136795));
		JsonNode list = ok(api.get(normal, url(heat)));
		assertThat(list).hasSize(20);
		JsonNode first = list.get(0);
		assertThat(first.get("tmdbId").asInt()).isEqualTo(136795);
		assertThat(first.get("type").asString()).isEqualTo("MOVIE");
		assertThat(first.get("title").asString()).isEqualTo("The Heat");
		assertThat(first.get("releaseDate").asString()).isEqualTo("2013-06-27");
		assertThat(first.get("year").asInt()).isEqualTo(2013);
		assertThat(first.get("posterPath").asString()).startsWith("/");
		assertThat(first.get("entryId").asString()).isEqualTo(theHeat.toString());
		JsonNode notInLibrary = list.get(1);
		assertThat(notInLibrary.get("tmdbId").asInt()).isEqualTo(4242);
		// absent, not null: no entry, no poster
		assertThat(notInLibrary.has("entryId")).isFalse();
		assertThat(notInLibrary.has("posterPath")).isFalse();
		assertThat(list.toString()).doesNotContainIgnoringCase("hidden").doesNotContain("\"tmdbId\":949,");
	}

	@Test
	void anEntryWithoutATmdbIdHasNoneAndAnUnknownOrTrashedEntryIsABare404() throws Exception {
		assertThat(ok(api.get(normal, url(api.createId(normal, movie("By hand")))))).isEmpty();
		MockHttpServletResponse unknown = api.get(full, url(UUID.randomUUID()));
		assertThat(unknown.getStatus()).isEqualTo(404);
		assertThat(unknown.getContentAsString()).isEmpty();
		UUID trashed = api.createId(normal, movie("Heat").known("tmdbId", 949));
		api.delete(normal, "/api/entries/" + trashed);
		assertThat(api.get(normal, url(trashed)).getStatus()).isEqualTo(404);
		assertThat(api.get(normal, "/api/entries/not-a-uuid/similar-media").getStatus()).isEqualTo(400);
	}

	@Test
	void aTmdbOutageIsThe503OfEveryTmdbCall() throws Exception {
		UUID broken = api.createId(normal, movie("Broken").known("tmdbId", 999500));
		MockHttpServletResponse r = api.get(normal, url(broken));
		assertThat(r.getStatus()).isEqualTo(503);
		assertThat(read(r).get("errors").get("tmdb").asString()).isEqualTo("TMDB answered with an error (500)");
	}

	/** One cache per mode (review R7, item 2): a full-mode answer never makes the normal-mode one faster. */
	@Test
	void theRecommendationsAreCachedPerMode() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("tmdbId", 949));
		caches.getCacheNames().forEach(name -> caches.getCache(name).clear());
		tmdb.resetRequests();
		ok(api.get(full, url(heat)));
		ok(api.get(full, url(heat)));
		tmdb.verify(1, getRequestedFor(urlPathEqualTo("/3/movie/949/recommendations")));
		ok(api.get(normal, url(heat)));
		ok(api.get(normal, url(heat)));
		tmdb.verify(2, getRequestedFor(urlPathEqualTo("/3/movie/949/recommendations")));
		assertThat(caches.getCacheNames()).containsAll(List.of("tmdb-recs-normal", "tmdb-recs-full"));
	}

}
