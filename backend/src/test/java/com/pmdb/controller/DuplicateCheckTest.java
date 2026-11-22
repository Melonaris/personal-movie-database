package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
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
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The duplicate check of the add flow ({@code GET /api/entries/similar}): title similarity ({@code pg_trgm}) and the
 * TMDB id. Warnings only: duplicates can always be created. In normal mode it only ever sees visible entries.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DuplicateCheckTest {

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

	private MockHttpServletResponse similar(Cookie session, String query) throws Exception {
		return api.get(session, "/api/entries/similar?" + query);
	}

	private JsonNode similarJson(Cookie session, String query) throws Exception {
		MockHttpServletResponse r = similar(session, query);
		assertThat(r.getStatus()).as(query + ": " + r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private static String title(String t) {
		return "title=" + t;
	}

	private static List<String> titles(JsonNode list) {
		List<String> result = new ArrayList<>();
		list.forEach(n -> result.add(n.get("title").asString()));
		return result;
	}

	@Test
	void aSimilarTitleIsFoundWithTypeAndYear() throws Exception {
		api.createId(normal, movie("The Lord of the Rings").known("releaseDate", "2001-12-18"));
		api.createId(normal, movie("Heat"));
		JsonNode found = similarJson(normal, title("lord of the ring"));
		assertThat(titles(found)).containsExactly("The Lord of the Rings");
		assertThat(found.get(0).get("type").asString()).isEqualTo("MOVIE");
		assertThat(found.get(0).get("year").asInt()).isEqualTo(2001);
		assertThat(found.get(0).get("sameTmdbId").asBoolean()).isFalse();
		assertThat(similarJson(normal, title("Casablanca"))).isEmpty();
	}

	@Test
	void theOriginalTitleCountsTooAndTheBestMatchComesFirst() throws Exception {
		api.createId(normal, movie("Das Boot").known("originalTitle", "Das Boot"));
		api.createId(normal, movie("Spirited Away").known("originalTitle", "Sen to Chihiro no kamikakushi"));
		api.createId(normal, movie("Spirited Away Again"));
		assertThat(titles(similarJson(normal, title("Sen to Chihiro no kamikakushi")))).containsExactly("Spirited Away");
		assertThat(titles(similarJson(normal, title("Spirited Away")))).containsExactly("Spirited Away",
				"Spirited Away Again");
	}

	@Test
	void theTypeRestrictsTheMatchesAndTrashedEntriesNeverMatch() throws Exception {
		api.createId(normal, movie("Fargo"));
		api.createId(normal, series("Fargo"));
		UUID trashed = api.createId(normal, movie("Fargo Trashed"));
		api.delete(normal, "/api/entries/" + trashed);
		assertThat(similarJson(normal, title("Fargo") + "&type=SERIES")).singleElement()
			.satisfies(n -> assertThat(n.get("type").asString()).isEqualTo("SERIES"));
		assertThat(titles(similarJson(normal, title("Fargo")))).containsExactly("Fargo", "Fargo");
	}

	@Test
	void theSameTmdbIdIsTheStrongerWarningAndComesFirst() throws Exception {
		UUID sameId = api.createId(normal, movie("Heat (1995)").known("tmdbId", 949));
		api.createId(normal, movie("Heat"));
		api.createId(normal, series("Heat").known("tmdbId", 949)); // tv ids are a different namespace
		JsonNode found = similarJson(normal, title("Heat") + "&type=MOVIE&tmdbId=949");
		assertThat(found.get(0).get("id").asString()).isEqualTo(sameId.toString());
		assertThat(found.get(0).get("sameTmdbId").asBoolean()).isTrue();
		assertThat(titles(found)).containsExactly("Heat (1995)", "Heat");
		assertThat(similarJson(normal, "type=MOVIE&tmdbId=949")).singleElement()
			.satisfies(n -> assertThat(n.get("title").asString()).isEqualTo("Heat (1995)"));
		assertThat(similarJson(normal, "type=MOVIE&tmdbId=1")).isEmpty();
	}

	@Test
	void creatingASecondEntryWithTheSameTmdbIdSucceeds() throws Exception {
		api.createId(normal, movie("Heat").known("tmdbId", 949));
		assertThat(api.create(normal, movie("Heat").known("tmdbId", 949)).getStatus()).isEqualTo(201);
		assertThat(similarJson(normal, "type=MOVIE&tmdbId=949")).hasSize(2);
	}

	@Test
	void aHiddenEntryIsNeverFoundInNormalModeButIsInFullMode() throws Exception {
		api.createId(full, movie("The Lord of the Rings").with("hidden", true).known("tmdbId", 120));
		for (String q : List.of(title("lord of the ring"), title("The Lord of the Rings"), "type=MOVIE&tmdbId=120",
				title("The Lord of the Rings") + "&type=MOVIE&tmdbId=120")) {
			MockHttpServletResponse r = similar(normal, q);
			assertThat(r.getStatus()).isEqualTo(200);
			assertThat(r.getContentAsString()).as(q).isEqualTo("[]");
		}
		JsonNode inFull = similarJson(full, title("lord of the ring") + "&type=MOVIE&tmdbId=120");
		assertThat(inFull).singleElement().satisfies(n -> {
			assertThat(n.get("hidden").asBoolean()).isTrue();
			assertThat(n.get("sameTmdbId").asBoolean()).isTrue();
		});
		// and a visible duplicate of the hidden entry can be created normally
		assertThat(api.create(normal, movie("The Lord of the Rings").known("tmdbId", 120)).getStatus()).isEqualTo(201);
		JsonNode afterwards = similarJson(normal, "type=MOVIE&tmdbId=120");
		assertThat(afterwards).singleElement();
		assertThat(afterwards.get(0).has("hidden")).isFalse();
	}

	@Test
	void eachMatchCarriesItsPosterStatusAndWatchingOnBothPaths() throws Exception {
		UUID lost = api.createId(normal, series("Lost").known("tmdbId", 4607).known("posterPath", "/lost.jpg"));
		assertThat(api.send(normal, HttpMethod.POST, "/api/entries/" + lost + "/watchthroughs", null).getStatus())
			.isEqualTo(201);
		String lostStatus = read(api.entry(normal, lost)).get("status").asString();
		api.createId(normal, movie("Lost Highway"));
		api.createId(normal, series("Lost Girl").unknown("status"));
		for (Cookie session : List.of(normal, full)) {
			JsonNode byTmdbId = similarJson(session, "type=SERIES&tmdbId=4607");
			assertThat(byTmdbId).singleElement().satisfies(n -> {
				assertThat(n.get("posterPath").asString()).isEqualTo("/lost.jpg");
				assertThat(n.get("status").asString()).isEqualTo(lostStatus);
				assertThat(n.get("watching").asBoolean()).isTrue();
			});
			JsonNode byTitle = similarJson(session, title("Lost"));
			for (JsonNode n : byTitle) {
				switch (n.get("title").asString()) {
					case "Lost" -> {
						assertThat(n.get("posterPath").asString()).isEqualTo("/lost.jpg");
						assertThat(n.get("status").asString()).isEqualTo(lostStatus);
						assertThat(n.get("watching").asBoolean()).isTrue();
					}
					case "Lost Highway" -> {
						assertThat(n.has("posterPath")).isFalse();
						assertThat(n.get("status").asString()).isEqualTo("WATCHED");
						assertThat(n.get("watching").asBoolean()).isFalse();
					}
					case "Lost Girl" -> {
						assertThat(n.has("status")).isFalse();
						assertThat(n.get("watching").asBoolean()).isFalse();
					}
					default -> throw new AssertionError("unexpected match " + n);
				}
			}
			assertThat(titles(byTitle)).contains("Lost", "Lost Highway", "Lost Girl");
		}
	}

	@Test
	void aHiddenWatchedSeriesNeverShowsItsPosterOrWatchingInNormalMode() throws Exception {
		UUID hidden = api.createId(full,
				series("Twin Peaks").with("hidden", true).known("tmdbId", 1920).known("posterPath", "/tp.jpg"));
		assertThat(api.send(full, HttpMethod.POST, "/api/entries/" + hidden + "/watchthroughs", null).getStatus())
			.isEqualTo(201);
		for (String q : List.of(title("Twin Peaks"), "type=SERIES&tmdbId=1920")) {
			MockHttpServletResponse r = similar(normal, q);
			assertThat(r.getContentAsString()).as(q).isEqualTo("[]");
			assertThat(similarJson(full, q)).singleElement()
				.satisfies(n -> assertThat(n.get("watching").asBoolean()).isTrue());
		}
	}

	@Test
	void badRequestsUseTheErrorFormat() throws Exception {
		MockHttpServletResponse none = similar(normal, "");
		assertThat(none.getStatus()).isEqualTo(400);
		assertThat(read(none).get("errors").has("title")).isTrue();
		MockHttpServletResponse blank = similar(normal, "title=  ");
		assertThat(blank.getStatus()).isEqualTo(400);
		MockHttpServletResponse noType = similar(normal, "tmdbId=949");
		assertThat(noType.getStatus()).isEqualTo(400);
		assertThat(read(noType).get("errors").has("type")).isTrue();
		MockHttpServletResponse badType = similar(normal, "title=x&type=BOOK");
		assertThat(badType.getStatus()).isEqualTo(400);
		assertThat(read(badType).get("errors").has("type")).isTrue();
	}

}
