package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code GET /api/export}, {@code POST /api/import/preview} and {@code POST /api/import}: the round trip (export, wipe,
 * import, the same data), the contents of the normal-mode export (nothing hidden), what the import does with
 * {@code hidden} and with duplicates of hidden entries in normal mode, validation and the all-or-nothing rule.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ExportImportTest {

	/** Every hidden thing carries this marker in its name, so a leak shows up in any response body. */
	static final String SECRET = "zzsecret";

	private static final JsonMapper JSON = JsonMapper.builder().build();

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

	/**
	 * Visible and hidden data of every kind: a movie with viewings, a visible and a hidden tag, a TMDB genre, a hidden
	 * genre and unknown markers; a series with seasons and two watchthroughs; a hidden movie and a hidden series; a
	 * movie that only misses its description (an open task); and a trashed entry.
	 */
	private void seed() throws Exception {
		jdbc.update("insert into genre (id, name, tmdb_genre_id) values (?, 'Drama', 18)", UUID.randomUUID());
		jdbc.update("insert into genre (id, name, hidden) values (?, ?, true)", UUID.randomUUID(), SECRET + " genre");
		jdbc.update("insert into tag (id, name, hidden) values (?, ?, true)", UUID.randomUUID(), SECRET + " tag");

		UUID heat = api.createId(full, movie("Heat").known("tmdbId", 949)
			.known("releaseDate", "1995-12-15")
			.known("runtimeMinutes", 170)
			.known("rating", 9)
			.known("posterPath", "/heat.jpg")
			.known("description", "A crew of thieves.")
			.known("tag", List.of("comfort watch", SECRET + " tag"))
			.known("genre", List.of("Drama", SECRET + " genre")));
		jdbc.update("insert into watch_event (id, entry_id, watched_on, note) values (?, ?, '2020-01-02', 'with Sam')",
				UUID.randomUUID(), heat);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2023-05-06')",
				UUID.randomUUID(), heat);

		UUID lost = api.createId(full, series("Lost").known("seriesStatus", "ENDED")
			.known("seasons", List.of(Map.of("seasonNumber", 1, "episodeCount", 25),
					Map.of("seasonNumber", 2, "episodeCount", 24))));
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on, finished_on, created_at) "
				+ "values (?, ?, 'ABANDONED', '2019-01-01', '2019-02-01', now() - interval '3 day')", UUID.randomUUID(), lost);
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on, current_season, current_episode) "
				+ "values (?, ?, 'IN_PROGRESS', '2021-03-04', 2, 5)", UUID.randomUUID(), lost);

		UUID secretMovie = api.createId(full, movie(SECRET + " movie").with("hidden", true)
			.known("tmdbId", 4242)
			.known("tag", List.of(SECRET + " only-hidden-entry")));
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2022-02-02')", UUID.randomUUID(),
				secretMovie);
		UUID secretSeries = api.createId(full, series(SECRET + " series").with("hidden", true)
			.known("seasons", List.of(Map.of("seasonNumber", 1, "episodeCount", 10))));
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on) values (?, ?, 'IN_PROGRESS', "
				+ "'2022-02-02')", UUID.randomUUID(), secretSeries);

		UUID ronin = api.createId(full, movie("Ronin").known("originalTitle", "Ronin (orig)").known("description", "x").known("runtimeMinutes", 121));
		assertThat(api.update(full, ronin, body().missing("rating")).getStatus()).isEqualTo(200);
		UUID trashed = api.createId(full, movie("Gone"));
		assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
	}

	private JsonNode export(Cookie session) throws Exception {
		MockHttpServletResponse r = api.get(session, "/api/export");
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getHeader("Content-Disposition")).startsWith("attachment; filename=\"pmdb-export-");
		return read(r);
	}

	private MockHttpServletResponse post(Cookie session, String url, JsonNode file) throws Exception {
		return api.send(session, HttpMethod.POST, url, file.toString());
	}

	private static List<String> titles(JsonNode export) {
		List<String> titles = new ArrayList<>();
		export.get("entries").forEach(e -> titles.add(e.get("title").asString()));
		return titles;
	}

	private static JsonNode withoutTimestamp(JsonNode export) {
		ObjectNode copy = (ObjectNode) export.deepCopy();
		copy.remove("exportedAt");
		return copy;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Contents
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theExportHasEverythingOfAnEntryAndLeavesOutTheTrash() throws Exception {
		seed();
		JsonNode export = export(full);
		assertThat(export.get("version").asInt()).isEqualTo(1);
		assertThat(titles(export)).containsExactlyInAnyOrder("Heat", "Lost", SECRET + " movie", SECRET + " series",
				"Ronin");
		JsonNode heat = entryOf(export, "Heat");
		assertThat(heat.get("type").asString()).isEqualTo("MOVIE");
		assertThat(heat.get("tmdbId").asInt()).isEqualTo(949);
		assertThat(heat.get("releaseDate").asString()).isEqualTo("1995-12-15");
		assertThat(heat.get("rating").asInt()).isEqualTo(9);
		assertThat(heat.get("hidden").asBoolean()).isFalse();
		assertThat(heat.get("tags").toString()).contains("\"comfort watch\"", "{\"name\":\"" + SECRET + " tag\",\"hidden\":true}");
		assertThat(heat.get("genres").toString()).contains("{\"name\":\"Drama\",\"tmdbGenreId\":18,\"hidden\":false}");
		assertThat(heat.get("watchEvents")).hasSize(2);
		assertThat(heat.get("watchEvents").get(0).toString()).isEqualTo("{\"watchedOn\":\"2020-01-02\",\"note\":\"with Sam\"}");
		assertThat(heat.get("unknownFields").toString()).contains("originalTitle");
		assertThat(heat.has("runtimeMinutes")).isTrue();
		JsonNode lost = entryOf(export, "Lost");
		assertThat(lost.get("seasons").toString()).isEqualTo(
				"[{\"seasonNumber\":1,\"episodeCount\":25},{\"seasonNumber\":2,\"episodeCount\":24}]");
		assertThat(lost.get("watchthroughs")).hasSize(2);
		assertThat(lost.get("watchthroughs").get(1).get("currentSeason").asInt()).isEqualTo(2);
		assertThat(entryOf(export, SECRET + " movie").get("hidden").asBoolean()).isTrue();
		// a field the entry has no value for is left out; it is MISSING (a task) again after an import
		assertThat(entryOf(export, "Ronin").has("rating")).isFalse();
	}

	private static JsonNode entryOf(JsonNode export, String title) {
		for (JsonNode e : export.get("entries")) {
			if (e.get("title").asString().equals(title)) {
				return e;
			}
		}
		throw new AssertionError("no entry " + title);
	}

	/** Checklist: "the trash and JSON export only contain visible entries"; no hidden property, label or trace. */
	@Test
	void theNormalModeExportContainsNothingHidden() throws Exception {
		seed();
		MockHttpServletResponse r = api.get(normal, "/api/export");
		assertThat(r.getStatus()).isEqualTo(200);
		String json = r.getContentAsString();
		assertThat(json).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden").doesNotContainIgnoringCase("fullAccess");
		JsonNode export = read(r);
		assertThat(titles(export)).containsExactlyInAnyOrder("Heat", "Lost", "Ronin");
		JsonNode heat = entryOf(export, "Heat");
		assertThat(heat.get("tags").toString()).isEqualTo("[{\"name\":\"comfort watch\"}]");
		assertThat(heat.get("genres").toString()).isEqualTo("[{\"name\":\"Drama\",\"tmdbGenreId\":18}]");
		assertThat(heat.get("watchEvents")).hasSize(2);
		assertThat(entryOf(export, "Lost").get("watchthroughs")).hasSize(2);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Round trips
	// -----------------------------------------------------------------------------------------------------------------

	/** Plan: "export and import round trip: export, wipe, import → same data". */
	@Test
	void exportWipeImportInFullModeGivesTheSameData() throws Exception {
		seed();
		JsonNode before = export(full);
		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);

		JsonNode preview = read(post(full, "/api/import/preview", before));
		assertThat(preview.get("entries").asInt()).isEqualTo(5);
		assertThat(preview.get("movies").asInt()).isEqualTo(3);
		assertThat(preview.get("series").asInt()).isEqualTo(2);
		assertThat(preview.get("watchEvents").asInt()).isEqualTo(3);
		assertThat(preview.get("watchthroughs").asInt()).isEqualTo(3);
		assertThat(preview.get("duplicates")).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).as("preview writes nothing").isZero();

		MockHttpServletResponse imported = post(full, "/api/import", before);
		assertThat(imported.getStatus()).isEqualTo(200);
		assertThat(read(imported).toString()).isEqualTo("{\"imported\":5,\"skipped\":0}");
		assertThat(withoutTimestamp(export(full))).isEqualTo(withoutTimestamp(before));
		// the hidden labels were created hidden, and nothing else became hidden
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from genre where hidden", Integer.class)).isEqualTo(1);
	}

	@Test
	void exportWipeImportInNormalModeGivesTheSameVisibleData() throws Exception {
		seed();
		JsonNode before = export(normal);
		jdbc.update("delete from entry");
		jdbc.update("delete from tag");
		jdbc.update("delete from genre");

		assertThat(post(normal, "/api/import", before).getStatus()).isEqualTo(200);
		assertThat(withoutTimestamp(export(normal))).isEqualTo(withoutTimestamp(before));
		assertThat(jdbc.queryForObject("select count(*) from entry where hidden", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isZero();
	}

	@Test
	void importedEntriesWithEmptyFieldsBecomeTasks() throws Exception {
		assertThat(post(normal, "/api/import", fileOf("{\"type\":\"MOVIE\",\"title\":\"Bare\"}")).getStatus())
			.isEqualTo(200);
		JsonNode tasks = read(api.get(normal, "/api/tasks"));
		assertThat(tasks.get("total").asLong()).isEqualTo(1);
		assertThat(tasks.get("items").get(0).get("missingFields").toString()).contains("status", "description");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Hidden mode
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Checklist: "the duplicate check only sees visible entries, and creating a duplicate of a hidden entry succeeds
	 * normally": the preview of a normal session names no hidden entry, and the import creates the duplicate.
	 */
	@Test
	void aDuplicateOfAHiddenEntryIsNeitherReportedNorRefusedInNormalMode() throws Exception {
		seed();
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"" + SECRET + " movie\",\"tmdbId\":4242}",
				"{\"type\":\"MOVIE\",\"title\":\"Heat\",\"tmdbId\":949}");

		MockHttpServletResponse preview = post(normal, "/api/import/preview", file);
		assertThat(preview.getStatus()).isEqualTo(200);
		assertThat(preview.getContentAsString()).doesNotContainIgnoringCase("hidden");
		JsonNode duplicates = read(preview).get("duplicates");
		assertThat(duplicates).hasSize(1);
		assertThat(duplicates.get(0).get("index").asInt()).isEqualTo(1);
		assertThat(duplicates.get(0).get("title").asString()).isEqualTo("Heat");
		assertThat(duplicates.get(0).get("matches").get(0).get("sameTmdbId").asBoolean()).isTrue();

		MockHttpServletResponse imported = post(normal, "/api/import", file);
		assertThat(imported.getStatus()).isEqualTo(200);
		assertThat(imported.getContentAsString()).doesNotContainIgnoringCase("hidden");
		assertThat(jdbc.queryForObject("select count(*) from entry where title = ? and not hidden", Integer.class,
				SECRET + " movie")).isEqualTo(1);

		// full mode does see (and is told about) the hidden entry, and the visible copy just imported
		JsonNode fullPreview = read(post(full, "/api/import/preview", fileOf(
				"{\"type\":\"MOVIE\",\"title\":\"" + SECRET + " movie\",\"tmdbId\":4242}")));
		assertThat(fullPreview.get("duplicates")).hasSize(1);
		assertThat(fullPreview.get("duplicates").get(0).get("matches")).hasSize(2);
		assertThat(fullPreview.toString()).contains("\"hidden\":true");
	}

	/**
	 * {@code hidden} of the file only counts in full mode: in normal mode any value, even a malformed one, is ignored
	 * like an unknown property, and hidden labels come in as visible ones.
	 */
	@Test
	void theHiddenFlagsOfTheFileAreIgnoredInNormalMode() throws Exception {
		for (String value : List.of("true", "\"garbage\"", "42", "{\"a\":1}")) {
			TestData.wipe(jdbc);
			normal = AuthTestSupport.normal(mvc);
			JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"A\",\"hidden\":" + value + ",\"tags\":[{\"name\":\"t\","
					+ "\"hidden\":" + value + "}],\"genres\":[{\"name\":\"g\",\"hidden\":" + value + "}]}");
			assertThat(post(normal, "/api/import", file).getStatus()).as(value).isEqualTo(200);
			assertThat(jdbc.queryForObject("select count(*) from entry where hidden", Integer.class)).as(value).isZero();
			assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).as(value).isZero();
			assertThat(jdbc.queryForObject("select count(*) from genre where hidden", Integer.class)).as(value).isZero();
			assertThat(export(normal).get("entries").get(0).get("tags").toString()).as(value).isEqualTo("[{\"name\":\"t\"}]");
		}
	}

	@Test
	void aMalformedHiddenFlagIsA400InFullModeOnly() throws Exception {
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"A\",\"hidden\":\"garbage\"}");
		assertThat(post(full, "/api/import", file).getStatus()).isEqualTo(400);
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
	}

	/** A name is linked to the visible tag of that name, hidden or not, ignoring case; nothing says a hidden one exists. */
	@Test
	void tagsAndGenresAreLinkedIgnoringCaseAndNeverToAHiddenLabelInNormalMode() throws Exception {
		jdbc.update("insert into tag (id, name) values (?, 'Comfort')", UUID.randomUUID());
		jdbc.update("insert into tag (id, name, hidden) values (?, 'Secret', true)", UUID.randomUUID());
		jdbc.update("insert into genre (id, name, tmdb_genre_id, hidden) values (?, 'Crime', 80, true)", UUID.randomUUID());
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"A\",\"tags\":[{\"name\":\"comfort\"},{\"name\":\"COMFORT\"},"
				+ "{\"name\":\"secret\"}],\"genres\":[{\"name\":\"Crime\",\"tmdbGenreId\":80},{\"name\":\"Noir\"}]}");

		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForList("select name from tag", String.class))
			.containsExactlyInAnyOrder("Comfort", "Secret", "secret"); // the visible "secret" is new, the hidden one untouched
		assertThat(jdbc.queryForObject("select count(*) from genre where lower(name) = 'crime'", Integer.class))
			.isEqualTo(1); // the TMDB genre is linked by its id, never duplicated
		JsonNode entry = export(normal).get("entries").get(0);
		assertThat(entry.get("tags").toString()).isEqualTo("[{\"name\":\"Comfort\"},{\"name\":\"secret\"}]");
		assertThat(entry.get("genres").toString()).isEqualTo("[{\"name\":\"Noir\"}]");
		assertThat(export(full).get("entries").get(0).get("genres").toString()).contains("Crime");
	}

	/**
	 * Documents plan.md Feature 3, residual risk 6 (review R34, accepted 2026-11-20): an imported name links to the
	 * existing visible-flagged tag that only a hidden entry carries, so the normal export shows that tag's spelling,
	 * not the file's.
	 */
	@Test
	void residualRisk6AnImportedNameOnlyAHiddenEntryUsesGetsItsExistingSpelling() throws Exception {
		seed();
		String tag = SECRET + " only-hidden-entry";
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"Imported\",\"tags\":[{\"name\":\"" + tag.toUpperCase()
				+ "\"}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode imported = null;
		for (JsonNode e : export(normal).get("entries")) {
			if (e.get("title").asString().equals("Imported")) {
				imported = e;
			}
		}
		assertThat(imported).isNotNull();
		assertThat(imported.get("tags").toString()).isEqualTo("[{\"name\":\"" + tag + "\"}]");
		assertThat(jdbc.queryForObject("select count(*) from tag where lower(name) = ?", Integer.class, tag))
			.isEqualTo(1);
	}

	/** Covers {@code POST /api/import/preview} and {@code POST /api/import} in the HiddenModeLeakTest's write list. */
	@Test
	void normalModeImportAndPreviewNeverRevealHiddenEntries() throws Exception {
		seed();
		JsonNode file = fileOf("{\"type\":\"SERIES\",\"title\":\"" + SECRET + " series\"}",
				"{\"type\":\"MOVIE\",\"title\":\"" + SECRET + " trashed-lookalike\"}");
		MockHttpServletResponse preview = post(normal, "/api/import/preview", file);
		MockHttpServletResponse none = post(normal, "/api/import/preview", fileOf(
				"{\"type\":\"SERIES\",\"title\":\"" + SECRET + " series\"}"));
		assertThat(preview.getStatus()).isEqualTo(200).isEqualTo(none.getStatus());
		assertThat(read(preview).get("duplicates")).isEmpty();
		assertThat(read(none).get("duplicates")).isEmpty();
		MockHttpServletResponse imported = post(normal, "/api/import", file);
		assertThat(imported.getStatus()).isEqualTo(200);
		assertThat(imported.getContentAsString()).doesNotContainIgnoringCase("hidden").doesNotContainIgnoringCase("fullAccess");
		// the entries the file named exist twice now (the hidden one is untouched), and the normal export shows its own
		assertThat(titles(export(normal))).contains(SECRET + " series", SECRET + " trashed-lookalike");
		assertThat(jdbc.queryForObject("select count(*) from entry where hidden", Integer.class)).isEqualTo(2);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Validation, skipping, all or nothing
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void anInvalidEntryRejectsTheWholeImportKeyedByPosition() throws Exception {
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"Fine\"}",
				"{\"type\":\"SERIES\",\"title\":\"Bad\",\"runtimeMinutes\":90,\"rating\":11,"
						+ "\"watchEvents\":[{\"watchedOn\":\"2020-01-01\"}],\"seasons\":[{\"seasonNumber\":1,\"episodeCount\":2},"
						+ "{\"seasonNumber\":1,\"episodeCount\":3}],"
						+ "\"watchthroughs\":[{\"status\":\"IN_PROGRESS\",\"currentSeason\":1,\"currentEpisode\":9}]}",
				"{\"type\":\"MOVIE\"}", "{\"title\":\"No type\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Two\",\"watchthroughs\":[{\"status\":\"FINISHED\"}],\"genres\":[{\"name\":\" \"}]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(normal, url, file);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.has("entries[0].title")).isFalse();
			assertThat(errors.get("entries[1].runtimeMinutes").asString()).contains("does not apply");
			assertThat(errors.get("entries[1].rating").asString()).contains("at most 10");
			assertThat(errors.get("entries[1].watchEvents").asString()).contains("movies only");
			assertThat(errors.get("entries[1].seasons").asString()).contains("listed twice");
			assertThat(errors.get("entries[1].watchthroughs[0].currentEpisode").asString()).contains("has only");
			assertThat(errors.get("entries[2].title").asString()).contains("required");
			assertThat(errors.get("entries[3].type").asString()).contains("required");
			assertThat(errors.get("entries[4].watchthroughs").asString()).contains("series only");
			assertThat(errors.get("entries[4].genres").asString()).contains("names");
		}
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).as("all or nothing").isZero();
	}

	@Test
	void malformedFilesAreA400() throws Exception {
		for (String json : List.of("{}", "{\"entries\":null}", "{\"entries\":[null]}", "{\"version\":2,\"entries\":[]}",
				"{\"entries\":[{\"type\":\"BOOK\",\"title\":\"x\"}]}", "{\"entries\":[{\"type\":\"MOVIE\",\"title\":\"x\","
						+ "\"tags\":[null]}]}", "not json")) {
			for (String url : List.of("/api/import/preview", "/api/import")) {
				assertThat(api.send(normal, HttpMethod.POST, url, json).getStatus()).as(url + " " + json).isEqualTo(400);
			}
		}
		assertThat(api.send(normal, HttpMethod.POST, "/api/import", "{\"entries\":[]}").getStatus()).isEqualTo(200);
	}

	@Test
	void aMistypedValueIsReportedWithItsPositionInTheFile() throws Exception {
		String json = "{\"entries\":[{\"type\":\"MOVIE\",\"title\":\"x\"},{\"type\":\"BOOK\",\"title\":\"y\"}]}";
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = api.send(normal, HttpMethod.POST, url, json);
			assertThat(r.getStatus()).isEqualTo(400);
			assertThat(read(r).get("errors").toString())
				.isEqualTo("{\"entries[1].type\":\"must be one of MOVIE, SERIES\"}");
		}
	}

	@Test
	void entriesAtTheSkippedPositionsAreLeftOut() throws Exception {
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"One\"}", "{\"type\":\"MOVIE\",\"title\":\"Two\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Three\"}");
		((ObjectNode) file).putArray("skip").add(1);
		assertThat(read(post(normal, "/api/import", file)).toString()).isEqualTo("{\"imported\":2,\"skipped\":1}");
		assertThat(titles(export(normal))).containsExactly("One", "Three");
		// a skipped entry isn't validated, a position outside the file is an error
		((ObjectNode) file).putArray("skip").add(0).add(7);
		assertThat(read(post(normal, "/api/import", file)).get("errors").toString()).contains("skip");
	}

	/**
	 * Review R48: entries imported in one request without a creation time used to get {@code Instant.now()} each, which
	 * ties often (the Windows clock steps by about 0.5 ms), and ties came out in random id order. 40 entries make a
	 * random order all but certain to show; the titles run backwards, so neither the title nor chance gives file order.
	 */
	@Test
	void entriesWithoutACreationTimeKeepTheFileOrderInEveryExport() throws Exception {
		List<String> titles = new ArrayList<>();
		for (int i = 40; i > 0; i--) {
			titles.add("Entry %02d".formatted(i));
		}
		JsonNode file = fileOf(titles.stream().map(t -> "{\"type\":\"MOVIE\",\"title\":\"" + t + "\"}").toArray(String[]::new));
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode first = export(normal);
		assertThat(titles(first)).containsExactlyElementsOf(titles);
		assertThat(titles(export(full))).containsExactlyElementsOf(titles);
		assertThat(withoutTimestamp(export(normal))).isEqualTo(withoutTimestamp(first));
	}

	/** Entries with the same creation time in the file come out by title (ignoring case), the same in every export. */
	@Test
	void entriesWithTheSameCreationTimeAreExportedByTitle() throws Exception {
		JsonNode file = fileOf("{\"type\":\"MOVIE\",\"title\":\"b\",\"createdAt\":\"2020-01-01T00:00:00Z\"}",
				"{\"type\":\"MOVIE\",\"title\":\"C\",\"createdAt\":\"2020-01-01T00:00:00Z\"}",
				"{\"type\":\"MOVIE\",\"title\":\"a\",\"createdAt\":\"2020-01-01T00:00:00Z\"}",
				"{\"type\":\"MOVIE\",\"title\":\"D\",\"createdAt\":\"2020-01-01T00:00:00Z\"}",
				"{\"type\":\"MOVIE\",\"title\":\"older\",\"createdAt\":\"2019-01-01T00:00:00Z\"}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(titles(export(normal))).containsExactly("older", "a", "b", "C", "D");
	}

	@Test
	void anImportedEntryKeepsItsCreationTimeAndIsAnOrdinaryEntry() throws Exception {
		JsonNode file = fileOf("{\"type\":\"SERIES\",\"title\":\"Old\",\"createdAt\":\"2015-03-04T05:06:07Z\","
				+ "\"unknownFields\":[\"description\"],\"seasons\":[{\"seasonNumber\":1,\"episodeCount\":8}],"
				+ "\"watchthroughs\":[{\"status\":\"IN_PROGRESS\",\"startedOn\":\"2020-01-01\",\"currentSeason\":1,"
				+ "\"currentEpisode\":3}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode list = read(api.get(normal, "/api/entries"));
		JsonNode entry = list.get("items").get(0);
		assertThat(entry.get("createdAt").asString()).startsWith("2015-03-04T05:06:07");
		assertThat(entry.get("fieldStates").get("description").asString()).isEqualTo("UNKNOWN");
		assertThat(entry.get("seasonCount").asInt()).isEqualTo(1);
		assertThat(entry.get("watchthroughStatus").asString()).isEqualTo("IN_PROGRESS");
		assertThat(read(api.get(normal, "/api/continue-watching"))).hasSize(1);
		assertThat(entry.get("fieldStates").get("status").asString()).isEqualTo("MISSING");
	}

	private static JsonNode fileOf(String... entries) {
		return JSON.readTree("{\"version\":1,\"entries\":[" + String.join(",", entries) + "]}");
	}

}
