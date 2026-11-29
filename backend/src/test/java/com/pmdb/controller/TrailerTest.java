package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The trailer field end to end (plan.md → Feature 7, step 16): its shape in {@code /api/fields}, setting it by link or
 * key on create and update, clearing it, rejecting other links, and the database CHECK. The link forms themselves are
 * {@code TrailerLinksTest}'s; TMDB's trailer is in the TMDB tests.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TrailerTest {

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
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private String stored(UUID id) {
		return jdbc.queryForObject("select trailer_key from entry where id = ?", String.class, id);
	}

	@Test
	void theTrailerIsAFieldWithoutTaskOrSearch() throws Exception {
		JsonNode trailer = null;
		for (JsonNode f : read(api.get(normal, "/api/fields"))) {
			if (f.get("key").asString().equals("trailer")) {
				trailer = f;
			}
		}
		assertThat(trailer).isNotNull();
		assertThat(trailer.get("type").asString()).isEqualTo("TRAILER");
		assertThat(trailer.get("widget").asString()).isEqualTo("trailer");
		assertThat(trailer.get("appliesTo").asString()).isEqualTo("ALL");
		assertThat(trailer.get("needsInput").asBoolean()).isFalse();
		assertThat(trailer.get("searchable").asBoolean()).isFalse();
		assertThat(trailer.get("readOnly").asBoolean()).isFalse();
	}

	@Test
	void aLinkIsStoredAsItsKeyChangedAndCleared() throws Exception {
		MockHttpServletResponse r = api.create(normal,
				movie("Heat").known("trailer", " https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s "));
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode heat = read(r);
		assertThat(heat.get("trailer").asString()).isEqualTo("dQw4w9WgXcQ");
		assertThat(heat.get("fieldStates").get("trailer").asString()).isEqualTo("KNOWN");
		UUID id = UUID.fromString(heat.get("id").asString());
		assertThat(stored(id)).isEqualTo("dQw4w9WgXcQ");

		// another link form, and a bare key
		assertThat(read(api.update(normal, id, body().known("trailer", "https://youtu.be/a-b_c-d_e-f?si=x")))
			.get("trailer")
			.asString()).isEqualTo("a-b_c-d_e-f");
		assertThat(read(api.update(full, id, body().known("trailer", "AbCdEfGhIjK"))).get("trailer").asString())
			.isEqualTo("AbCdEfGhIjK");

		// a PATCH without the property leaves it
		assertThat(read(api.update(normal, id, body().known("title", "Heat"))).get("trailer").asString())
			.isEqualTo("AbCdEfGhIjK");

		// blank and null clear it: MISSING, but never a task
		JsonNode cleared = read(api.update(normal, id, body().known("trailer", "  ")));
		assertThat(cleared.has("trailer")).isFalse();
		assertThat(cleared.get("fieldStates").get("trailer").asString()).isEqualTo("MISSING");
		api.update(normal, id, body().known("trailer", "AbCdEfGhIjK"));
		cleared = read(api.update(normal, id, body().missing("trailer")));
		assertThat(cleared.has("trailer")).isFalse();
		assertThat(stored(id)).isNull();
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where field_key = 'trailer'",
				Integer.class)).isZero();
		assertThat(read(api.get(normal, "/api/tasks")).toString()).doesNotContain("trailer");
	}

	@Test
	void aSeriesHasATrailerToo() throws Exception {
		JsonNode s = read(api.create(normal, series("The Bear").known("trailer", "youtube.com/shorts/dQw4w9WgXcQ")));
		assertThat(s.get("trailer").asString()).isEqualTo("dQw4w9WgXcQ");
	}

	@Test
	void aDailymotionLinkIsStoredAsItsTaggedIdAndSwitchesWithYouTube() throws Exception {
		MockHttpServletResponse r = api.create(normal,
				movie("Heat").known("trailer", " https://www.dailymotion.com/video/x7tgad0_some-title_news?start=5 "));
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode heat = read(r);
		assertThat(heat.get("trailer").asString()).isEqualTo("dailymotion:x7tgad0");
		assertThat(heat.get("fieldStates").get("trailer").asString()).isEqualTo("KNOWN");
		UUID id = UUID.fromString(heat.get("id").asString());
		assertThat(stored(id)).isEqualTo("dailymotion:x7tgad0");

		// Dailymotion -> YouTube -> Dailymotion (the stored form itself) -> Dailymotion (short link) -> cleared
		assertThat(read(api.update(normal, id, body().known("trailer", "https://youtu.be/dQw4w9WgXcQ"))).get("trailer")
			.asString()).isEqualTo("dQw4w9WgXcQ");
		assertThat(read(api.update(normal, id, body().known("trailer", "dailymotion:k8abc12"))).get("trailer")
			.asString()).isEqualTo("dailymotion:k8abc12");
		assertThat(read(api.update(full, id, body().known("trailer", "https://dai.ly/x8abc12"))).get("trailer")
			.asString()).isEqualTo("dailymotion:x8abc12");
		assertThat(stored(id)).isEqualTo("dailymotion:x8abc12");
		JsonNode cleared = read(api.update(normal, id, body().known("trailer", "")));
		assertThat(cleared.has("trailer")).isFalse();
		assertThat(stored(id)).isNull();
	}

	@Test
	void aRejectedDailymotionLinkIsA400AndChangesNothing() throws Exception {
		JsonNode heat = read(api.create(normal, movie("Heat").known("trailer", "dailymotion:x8abc12")));
		UUID id = UUID.fromString(heat.get("id").asString());
		for (String bad : new String[] { "https://www.dailymotion.com/playlist/x6hynp",
				"https://www.dailymotion.com/video/a8abc12", "https://geo.dailymotion.com/player.html",
				"https://dailymotion.com.example.org/video/x8abc12", "x8abc12", "Dailymotion:x8abc12" }) {
			MockHttpServletResponse r = api.update(normal, id, body().known("trailer", bad).known("title", "Changed"));
			assertThat(r.getStatus()).as(bad).isEqualTo(400);
			assertThat(read(r).get("errors").get("trailer").asString())
				.isEqualTo("Trailer must be a YouTube or Dailymotion video link");
		}
		assertThat(stored(id)).isEqualTo("dailymotion:x8abc12");
		assertThat(jdbc.queryForObject("select title from entry where id = ?", String.class, id)).isEqualTo("Heat");
	}

	@Test
	void theDatabaseCheckKnowsBothStoredForms() throws Exception {
		JsonNode heat = read(api.create(normal, movie("Heat")));
		UUID id = UUID.fromString(heat.get("id").asString());
		jdbc.update("update entry set trailer_key = ? where id = ?", "dailymotion:x8abc12", id);
		assertThat(stored(id)).isEqualTo("dailymotion:x8abc12");
		jdbc.update("update entry set trailer_key = ? where id = ?", "dailymotion:k1AbC9xyz", id);
		for (String bad : new String[] { "dailymotion:a8abc12", "Dailymotion:x8abc12", "vimeo:123456", "dailymotion:",
				"dailymotion:x8a", "dailymotion:x8abc12/", "x8abc12" }) {
			assertThatThrownBy(() -> jdbc.update("update entry set trailer_key = ? where id = ?", bad, id)).as(bad)
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("entry_trailer_key_check");
		}
		assertThat(stored(id)).isEqualTo("dailymotion:k1AbC9xyz");
	}

	@Test
	void otherLinksAreA400AndChangeNothing() throws Exception {
		JsonNode heat = read(api.create(normal, movie("Heat").known("trailer", "dQw4w9WgXcQ")));
		UUID id = UUID.fromString(heat.get("id").asString());
		for (String bad : new String[] { "https://vimeo.com/123456789",
				"https://youtube.com.example.org/watch?v=dQw4w9WgXcQ", "javascript:alert(1)", "dQw4w9WgXc",
				"https://www.youtube.com/playlist?list=PL1" }) {
			MockHttpServletResponse r = api.update(normal, id, body().known("trailer", bad).known("title", "Changed"));
			assertThat(r.getStatus()).as(bad).isEqualTo(400);
			assertThat(read(r).get("errors").get("trailer").asString()).isEqualTo("Trailer must be a YouTube or Dailymotion video link");
		}
		assertThat(stored(id)).isEqualTo("dQw4w9WgXcQ");
		assertThat(jdbc.queryForObject("select title from entry where id = ?", String.class, id)).isEqualTo("Heat");

		// only characters up to U+0020 count as blank (like the frontend): an em space is no link, not a clear
		String emSpace = String.valueOf((char) 0x2003);
		assertThat(api.update(normal, id, body().known("trailer", emSpace)).getStatus()).isEqualTo(400);
		assertThat(stored(id)).isEqualTo("dQw4w9WgXcQ");

		// a create with a bad one creates nothing
		MockHttpServletResponse r = api.create(normal, movie("Ronin").known("trailer", "https://vimeo.com/1"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(1);

		// too long: Bean Validation answers before the service
		r = api.update(normal, id, body().known("trailer", "https://youtu.be/dQw4w9WgXcQ?x=" + "a".repeat(2000)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("trailer").asString()).endsWith("must be a YouTube or Dailymotion video link");
	}

	@Test
	void theDatabaseRejectsAnythingButAKey() throws Exception {
		JsonNode heat = read(api.create(normal, movie("Heat")));
		UUID id = UUID.fromString(heat.get("id").asString());
		assertThatThrownBy(() -> jdbc.update("update entry set trailer_key = ? where id = ?",
				"https://youtu.be/dQw4w9WgXcQ", id))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("entry_trailer_key_check");
		jdbc.update("update entry set trailer_key = ? where id = ?", "dQw4w9WgXcQ", id);
		assertThat(stored(id)).isEqualTo("dQw4w9WgXcQ");
	}

}
