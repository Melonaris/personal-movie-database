package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static com.pmdb.controller.EntryControllerTest.titles;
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
import tools.jackson.databind.JsonNode;

/** Soft delete, trash list, restore, permanent delete with cascades, empty trash; hidden filtering included. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class TrashTest {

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

	private int count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Integer.class, args);
	}

	@Test
	void deletedEntriesVanishFromEverythingButTheTrash() throws Exception {
		UUID heat = api.createId(normal, movie("Heat").known("tag", List.of("crime")));
		api.createId(normal, movie("Ronin"));
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);

		assertThat(jdbc.queryForObject("select deleted_at from entry where id = ?", Object.class, heat)).isNotNull();
		assertThat(api.entry(normal, heat).getStatus()).isEqualTo(404);
		JsonNode list = read(api.get(normal, "/api/entries"));
		assertThat(titles(list)).containsExactly("Ronin");
		assertThat(list.get("total").asLong()).isEqualTo(1);
		assertThat(read(api.get(normal, "/api/entries?filter=WATCHED")).get("total").asLong()).isEqualTo(1);
		assertThat(read(api.get(normal, "/api/tags")).toString()).doesNotContain("crime");
		assertThat(api.update(normal, heat, EntryApi.body().known("title", "x")).getStatus()).isEqualTo(404);
		// a second delete is a 404: it's no longer a live entry
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(404);

		JsonNode trash = read(api.get(normal, "/api/trash"));
		assertThat(titles(trash)).containsExactly("Heat");
		assertThat(trash.get("total").asLong()).isEqualTo(1);
		assertThat(trash.at("/items/0/deletedAt").isMissingNode()).isFalse();
	}

	@Test
	void restoreBringsItBack() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		api.delete(normal, "/api/entries/" + heat);
		MockHttpServletResponse r = api.post(normal, "/api/trash/" + heat + "/restore");
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(read(r).has("deletedAt")).isFalse();
		assertThat(api.entry(normal, heat).getStatus()).isEqualTo(200);
		assertThat(read(api.get(normal, "/api/trash")).get("total").asLong()).isZero();
		// only entries in the trash can be restored
		assertThat(api.post(normal, "/api/trash/" + heat + "/restore").getStatus()).isEqualTo(404);
	}

	@Test
	void permanentDeleteCascadesToEverythingAttached() throws Exception {
		UUID movie = api.createId(normal, movie("Heat").known("tag", List.of("crime")));
		UUID series = api.createId(normal, series("Lost").known("tag", List.of("crime")));
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, current_date)", UUID.randomUUID(),
				movie);
		jdbc.update("insert into series_season values (?, 1, 24)", series);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(),
				series);
		UUID genre = UUID.randomUUID();
		jdbc.update("insert into genre (id, name) values (?, 'Drama')", genre);
		jdbc.update("insert into entry_genre values (?, ?)", movie, genre);

		// not in the trash yet: permanent delete is refused
		assertThat(api.delete(normal, "/api/trash/" + movie).getStatus()).isEqualTo(404);
		api.delete(normal, "/api/entries/" + movie);
		api.delete(normal, "/api/entries/" + series);
		assertThat(api.delete(normal, "/api/trash/" + movie).getStatus()).isEqualTo(204);
		assertThat(api.delete(normal, "/api/trash/" + series).getStatus()).isEqualTo(204);

		assertThat(count("select count(*) from entry")).isZero();
		for (String table : List.of("entry_tag", "entry_genre", "entry_unknown_field", "watch_event", "series_season",
				"watchthrough")) {
			assertThat(count("select count(*) from " + table)).as(table).isZero();
		}
		// the labels themselves stay
		assertThat(count("select count(*) from tag")).isEqualTo(1);
		assertThat(count("select count(*) from genre")).isEqualTo(1);
		assertThat(api.delete(normal, "/api/trash/" + movie).getStatus()).isEqualTo(404);
	}

	@Test
	void hiddenEntriesInTheTrashStayHiddenAndSurviveANormalEmptyTrash() throws Exception {
		UUID visible = api.createId(normal, movie("Visible"));
		UUID hidden = api.createId(full, movie("Secret").with("hidden", true));
		// normal mode can't delete a hidden entry: 404, like a nonexistent one
		assertThat(api.delete(normal, "/api/entries/" + hidden).getStatus()).isEqualTo(404);
		api.delete(normal, "/api/entries/" + visible);
		assertThat(api.delete(full, "/api/entries/" + hidden).getStatus()).isEqualTo(204);

		MockHttpServletResponse normalTrash = api.get(normal, "/api/trash");
		assertThat(titles(read(normalTrash))).containsExactly("Visible");
		assertThat(read(normalTrash).get("total").asLong()).isEqualTo(1);
		assertThat(normalTrash.getContentAsString()).doesNotContain("Secret").doesNotContainIgnoringCase("hidden");
		JsonNode fullTrash = read(api.get(full, "/api/trash"));
		assertThat(fullTrash.get("total").asLong()).isEqualTo(2);
		assertThat(fullTrash.toString()).contains("\"hidden\":true");

		assertThat(api.post(normal, "/api/trash/" + hidden + "/restore").getStatus()).isEqualTo(404);
		assertThat(api.delete(normal, "/api/trash/" + hidden).getStatus()).isEqualTo(404);

		assertThat(api.delete(normal, "/api/trash").getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForList("select title from entry", String.class)).containsExactly("Secret");
		assertThat(api.delete(full, "/api/trash").getStatus()).isEqualTo(204);
		assertThat(count("select count(*) from entry")).isZero();
	}

	@Test
	void emptyTrashOnlyTouchesTheTrash() throws Exception {
		api.createId(normal, movie("Kept"));
		UUID gone = api.createId(normal, movie("Gone"));
		api.delete(normal, "/api/entries/" + gone);
		api.delete(normal, "/api/trash");
		assertThat(jdbc.queryForList("select title from entry", String.class)).containsExactly("Kept");
	}

}
