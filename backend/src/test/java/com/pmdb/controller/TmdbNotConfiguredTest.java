package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Without a TMDB key (the default test context, see the test application.properties) the app works: TMDB calls answer
 * 503 with a clear message in the error format, and entries can still be added and edited by hand.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TmdbNotConfiguredTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	@BeforeEach
	void setUp() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
	}

	@AfterEach
	void tearDown() {
		TestData.wipe(jdbc);
	}

	@Test
	void tmdbCallsAnswer503WithAClearMessage() throws Exception {
		for (String url : List.of("/api/tmdb/search?type=MOVIE&query=Heat", "/api/tmdb/preview?type=MOVIE&tmdbId=949")) {
			MockHttpServletResponse r = api.get(normal, url);
			assertThat(r.getStatus()).as(url).isEqualTo(503);
			assertThat(read(r).get("errors").get("tmdb").asString()).contains("not configured");
		}
	}

	@Test
	void entriesCanStillBeAddedByHand() throws Exception {
		UUID id = api.createId(normal, movie("Heat").known("tmdbId", 949));
		assertThat(api.entry(normal, id).getStatus()).isEqualTo(200);
		assertThat(api.get(normal, "/api/entries/similar?title=Heat").getStatus()).isEqualTo(200);
	}

}
