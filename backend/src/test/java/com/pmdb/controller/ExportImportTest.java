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
			.known("trailer", "https://www.youtube.com/watch?v=14oNcFxiVaQ")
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
		assertThat(api.update(full, ronin, body().missing("description")).getStatus()).isEqualTo(200);
		UUID trashed = api.createId(full, movie("Gone"));
		assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);

		// step 13: actors and roles. Visible: Peter Sellers (TMDB, picture, profile path) with two roles on Heat, one a
		// voice role; a hand-made actor with an episode count on Lost. Not for normal mode: a hidden actor on Heat, an
		// actor only on the hidden movie, one only on the trashed entry, one without any role.
		UUID sellers = person(12446, "Peter Sellers", false, "https://example.org/sellers.jpg", "/sellers.jpg");
		role(heat, sellers, "Mandrake", false, 0, null);
		role(heat, sellers, "Dr. Strangelove", true, 0, null);
		UUID aunt = person(null, "Aunt Mary", false, null, null);
		role(lost, aunt, null, true, null, 3);
		role(heat, person(99, SECRET + " actor", true, null, null), SECRET + " character", false, 1, null);
		role(secretMovie, person(98, SECRET + " only-hidden-actor", false, "https://example.org/" + SECRET + ".jpg", null),
				"x", false, 0, null);
		role(trashed, person(null, SECRET + " only-trashed-actor", false, null, null), null, false, null, null);
		person(null, SECRET + " roleless", false, null, null);

		// step 15: composers. Visible: Heat's (TMDB) and Lost's (typed by hand). Not for normal mode: one only the
		// hidden movie names, one only the trashed entry names, one no entry names.
		composer("Elliot Goldenthal", 5581, heat);
		composer("Michael Giacchino", null, lost);
		composer(SECRET + " composer", 77, secretMovie);
		composer(SECRET + " only-trashed composer", null, trashed);
		composer(SECRET + " unused composer", null);

		// step 20: directors and creators. Visible: Heat's two (TMDB, in this order) and Lost's creators (one shared
		// with Heat). Not for normal mode: one only the hidden movie names, one only the trashed entry, one unused.
		UUID mann = filmmaker("Michael Mann", 638);
		UUID abrams = filmmaker("J.J. Abrams", null);
		UUID lindelof = filmmaker("Damon Lindelof", 7);
		list("entry_director", heat, mann, abrams);
		list("entry_creator", lost, lindelof, abrams);
		list("entry_director", secretMovie, filmmaker(SECRET + " director", 77), mann);
		list("entry_director", trashed, filmmaker(SECRET + " only-trashed director", null));
		filmmaker(SECRET + " unused filmmaker", null);

		// step 21: studios and networks. Visible: Heat's Warner Bros. (TMDB) and a typed one, Lost's network (TMDB).
		// Not for normal mode: a hidden studio on Heat, a hidden network on Lost, one only the hidden movie carries, one
		// only the trashed entry carries.
		companyLabel("studio", "Warner Bros. Pictures", false, 174, heat);
		companyLabel("studio", "Own Studio", false, null, heat, lost);
		companyLabel("studio", SECRET + " studio", true, 99, heat);
		companyLabel("network", "ABC", false, 2, lost);
		companyLabel("network", SECRET + " network", true, null, lost);
		companyLabel("studio", SECRET + " only-hidden studio", false, null, secretMovie);
		companyLabel("studio", SECRET + " only-trashed studio", false, 77, trashed);

		// step 28: collections, made in full mode by the kept-apart rules. Normal: Crime (Heat, Ronin), Favourites
		// (Heat), Mann films in both (Heat: two parents, and Heat in three collections), All time holding only Crime.
		// Hidden: a tree holding the hidden movie and Lost (a normal entry), with a hidden child holding the hidden
		// series. In neither mode: a normal one whose only entry is in the trash.
		CollectionApi collections = new CollectionApi(mvc);
		UUID crime = collections.createId(full, CollectionApi.named("Crime", heat, ronin));
		UUID favourites = collections.createId(full, CollectionApi.named("Favourites", heat));
		collections.createId(full, CollectionApi.named("Mann films", heat).parents(crime, favourites));
		collections.createId(full, CollectionApi.named("All time").children(crime));
		UUID tree = collections.createId(full,
				CollectionApi.named(SECRET + " tree", secretMovie, lost).with("hidden", true));
		collections.createId(full, CollectionApi.named(SECRET + " sub", secretSeries).parents(tree).with("hidden", true));
		// a create needs a live member, so the trashed one is swapped in afterwards (members are not in the reach table)
		UUID onlyTrashed = collections.createId(full, CollectionApi.named(SECRET + " only-trashed collection", ronin));
		jdbc.update("update collection_entry set entry_id = ? where collection_id = ?", trashed, onlyTrashed);
	}

	private void companyLabel(String table, String name, boolean hidden, Integer tmdbId, UUID... entries) {
		UUID id = UUID.randomUUID();
		String idColumn = table.equals("studio") ? "tmdb_company_id" : "tmdb_network_id";
		jdbc.update("insert into " + table + " (id, name, hidden, " + idColumn + ") values (?, ?, ?, ?)", id, name,
				hidden, tmdbId);
		for (UUID e : entries) {
			jdbc.update("insert into entry_" + table + " values (?, ?)", e, id);
		}
	}

	private UUID filmmaker(String name, Integer tmdbPersonId) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into filmmaker (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		return id;
	}

	private void list(String table, UUID entry, UUID... filmmakers) {
		for (int i = 0; i < filmmakers.length; i++) {
			jdbc.update("insert into " + table + " values (?, ?, ?)", entry, filmmakers[i], i);
		}
	}

	private void composer(String name, Integer tmdbPersonId, UUID... entries) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into composer (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		for (UUID e : entries) {
			jdbc.update("update entry set composer_id = ? where id = ?", id, e);
		}
	}

	private UUID person(Integer tmdbPersonId, String name, boolean hidden, String pictureUrl, String profilePath) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into person (id, tmdb_person_id, name, hidden, picture_url, tmdb_profile_path)"
				+ " values (?, ?, ?, ?, ?, ?)", id, tmdbPersonId, name, hidden, pictureUrl, profilePath);
		return id;
	}

	private void role(UUID entry, UUID person, String character, boolean voice, Integer order, Integer episodes) {
		jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name, voice, billing_order, episode_count)"
				+ " values (?, ?, ?, ?, ?, ?, ?)", UUID.randomUUID(), entry, person, character, voice, order, episodes);
	}

	/**
	 * The export without its timestamp and with the actors' ids replaced by their position in {@code people} (the ids
	 * are only references inside the file; an import creates new actors with new ids); likewise the composers,
	 * filmmakers, entries and rounds (step 23.6) and collections (step 28). Package-private for
	 * {@code RankingExportImportTest}.
	 */
	static JsonNode comparable(JsonNode export) {
		ObjectNode copy = (ObjectNode) withoutTimestamp(export);
		Map<String, String> ids = new java.util.HashMap<>();
		JsonNode people = copy.get("people");
		for (int i = 0; i < people.size(); i++) {
			ObjectNode p = (ObjectNode) people.get(i);
			ids.put(p.get("id").asString(), "person " + i);
			p.put("id", "person " + i);
		}
		JsonNode composers = copy.get("composers");
		for (int i = 0; composers != null && i < composers.size(); i++) {
			ObjectNode c = (ObjectNode) composers.get(i);
			ids.put(c.get("id").asString(), "composer " + i);
			c.put("id", "composer " + i);
		}
		JsonNode filmmakers = copy.get("filmmakers");
		for (int i = 0; filmmakers != null && i < filmmakers.size(); i++) {
			ObjectNode f = (ObjectNode) filmmakers.get(i);
			ids.put(f.get("id").asString(), "filmmaker " + i);
			f.put("id", "filmmaker " + i);
		}
		// step 23.6: the entries' ids (references for the rounds) by position, and the rounds' ids by position
		JsonNode fileEntries = copy.get("entries");
		for (int i = 0; i < fileEntries.size(); i++) {
			ObjectNode e = (ObjectNode) fileEntries.get(i);
			ids.put(e.get("id").asString(), "entry " + i);
			e.put("id", "entry " + i);
		}
		JsonNode rounds = copy.get("rounds");
		for (int i = 0; i < rounds.size(); i++) {
			ObjectNode round = (ObjectNode) rounds.get(i);
			round.put("id", "round " + i);
			round.get("places").forEach(p -> ((ObjectNode) p).put("entry", ids.get(p.get("entry").asString())));
			// tied entries come by their (new) id: order them by their position instead
			List<JsonNode> places = new ArrayList<>();
			round.get("places").forEach(places::add);
			places.sort(java.util.Comparator.<JsonNode>comparingInt(p -> p.get("place").asInt())
				.thenComparingInt(p -> Integer.parseInt(p.get("entry").asString().substring("entry ".length()))));
			round.putArray("places").addAll(places);
		}
		for (JsonNode e : copy.get("entries")) {
			for (String list : List.of("directors", "creators")) {
				if (e.has(list)) {
					tools.jackson.databind.node.ArrayNode refs = JSON.createArrayNode();
					e.get(list).forEach(r -> refs.add(ids.get(r.asString())));
					((ObjectNode) e).set(list, refs);
				}
			}
			if (e.has("cast")) {
				e.get("cast").forEach(r -> ((ObjectNode) r).put("person", ids.get(r.get("person").asString())));
			}
			if (e.has("composer")) {
				((ObjectNode) e).put("composer", ids.get(e.get("composer").asString()));
			}
		}
		// step 28: the collections' ids by position, their parents and entries by the positions they name
		JsonNode fileCollections = copy.get("collections");
		for (int i = 0; fileCollections != null && i < fileCollections.size(); i++) {
			ObjectNode c = (ObjectNode) fileCollections.get(i);
			ids.put(c.get("id").asString(), "collection " + i);
			c.put("id", "collection " + i);
		}
		for (int i = 0; fileCollections != null && i < fileCollections.size(); i++) {
			ObjectNode c = (ObjectNode) fileCollections.get(i);
			for (String list : List.of("parents", "entries")) {
				if (c.has(list)) {
					tools.jackson.databind.node.ArrayNode refs = JSON.createArrayNode();
					c.get(list).forEach(r -> refs.add(ids.get(r.asString())));
					c.set(list, refs);
				}
			}
		}
		return copy;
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
		assertThat(export.get("version").asInt()).isEqualTo(10);
		assertThat(titles(export)).containsExactlyInAnyOrder("Heat", "Lost", SECRET + " movie", SECRET + " series",
				"Ronin");
		JsonNode heat = entryOf(export, "Heat");
		assertThat(heat.get("type").asString()).isEqualTo("MOVIE");
		assertThat(heat.get("tmdbId").asInt()).isEqualTo(949);
		assertThat(heat.get("releaseDate").asString()).isEqualTo("1995-12-15");
		assertThat(heat.get("trailer").asString()).as("step 16: the key").isEqualTo("14oNcFxiVaQ");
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
		assertThat(entryOf(export, "Ronin").has("description")).isFalse();

		// step 13: every actor (also roleless and only-trashed ones) with its flag, and every role of the exported entries
		JsonNode people = export.get("people");
		assertThat(people.findValuesAsString("name")).containsExactly("Aunt Mary", "Peter Sellers", SECRET + " actor",
				SECRET + " only-hidden-actor", SECRET + " only-trashed-actor", SECRET + " roleless");
		JsonNode sellers = people.get(1);
		assertThat(sellers.get("tmdbPersonId").asInt()).isEqualTo(12446);
		assertThat(sellers.get("pictureUrl").asString()).isEqualTo("https://example.org/sellers.jpg");
		assertThat(sellers.get("tmdbProfilePath").asString()).isEqualTo("/sellers.jpg");
		assertThat(sellers.get("hidden").asBoolean()).isFalse();
		assertThat(people.get(2).get("hidden").asBoolean()).isTrue();
		JsonNode heatCast = heat.get("cast");
		assertThat(heatCast.findValuesAsString("character")).containsExactly("Dr. Strangelove", "Mandrake",
				SECRET + " character");
		assertThat(heatCast.get(0).toString()).isEqualTo("{\"person\":\"" + sellers.get("id").asString()
				+ "\",\"character\":\"Dr. Strangelove\",\"voice\":true,\"order\":0}");
		assertThat(lost.get("cast").get(0).get("episodeCount").asInt()).isEqualTo(3);
		assertThat(entryOf(export, SECRET + " movie").get("cast")).hasSize(1);

		// step 15: every composer (also unused and only-trashed ones), entries name theirs by its file id
		JsonNode composers = export.get("composers");
		assertThat(composers.findValuesAsString("name")).containsExactly("Elliot Goldenthal", "Michael Giacchino",
				SECRET + " composer", SECRET + " only-trashed composer", SECRET + " unused composer");
		assertThat(composers.get(0).get("tmdbPersonId").asInt()).isEqualTo(5581);
		assertThat(composers.get(1).has("tmdbPersonId")).isFalse();
		assertThat(heat.get("composer").asString()).isEqualTo(composers.get(0).get("id").asString());
		assertThat(lost.get("composer").asString()).isEqualTo(composers.get(1).get("id").asString());
		assertThat(entryOf(export, "Ronin").has("composer")).isFalse();
		// step 20: every filmmaker (also unused and only-trashed ones); entries name theirs by file id, in order
		JsonNode filmmakers = export.get("filmmakers");
		assertThat(filmmakers.findValuesAsString("name")).containsExactly("Damon Lindelof", "J.J. Abrams",
				"Michael Mann", SECRET + " director", SECRET + " only-trashed director", SECRET + " unused filmmaker");
		assertThat(heat.get("directors").toString()).isEqualTo("[\"" + filmmakers.get(2).get("id").asString()
				+ "\",\"" + filmmakers.get(1).get("id").asString() + "\"]");
		assertThat(lost.get("creators").toString()).isEqualTo("[\"" + filmmakers.get(0).get("id").asString()
				+ "\",\"" + filmmakers.get(1).get("id").asString() + "\"]");
		assertThat(heat.has("creators")).isFalse();
		assertThat(entryOf(export, "Ronin").has("directors")).as("empty: absent").isFalse();
		assertThat(filmmakers.get(2).get("tmdbPersonId").asInt()).isEqualTo(638);
		assertThat(filmmakers.get(1).has("tmdbPersonId")).isFalse();
		// step 21: studios and networks like genres, with their TMDB ids and flags
		assertThat(heat.get("studios").toString()).isEqualTo("[{\"name\":\"Own Studio\",\"hidden\":false},"
				+ "{\"name\":\"Warner Bros. Pictures\",\"tmdbId\":174,\"hidden\":false},"
				+ "{\"name\":\"" + SECRET + " studio\",\"tmdbId\":99,\"hidden\":true}]");
		assertThat(lost.get("networks").toString()).isEqualTo("[{\"name\":\"ABC\",\"tmdbId\":2,\"hidden\":false},"
				+ "{\"name\":\"" + SECRET + " network\",\"hidden\":true}]");
		assertThat(entryOf(export, "Ronin").get("studios")).isEmpty();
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
		// step 13: only the actors of the roles it can see, and only those roles
		assertThat(export.get("people").findValuesAsString("name")).containsExactly("Aunt Mary", "Peter Sellers");
		assertThat(heat.get("cast").findValuesAsString("character")).containsExactly("Dr. Strangelove", "Mandrake");
		assertThat(entryOf(export, "Ronin").has("cast")).as("an entry without roles").isTrue();
		assertThat(entryOf(export, "Ronin").get("cast")).isEmpty();
		// step 15: only the composers of exported entries
		assertThat(export.get("composers").findValuesAsString("name")).containsExactly("Elliot Goldenthal",
				"Michael Giacchino");
		assertThat(heat.get("composer").asString()).isEqualTo(export.get("composers").get(0).get("id").asString());
		// step 20: only the directors and creators of exported entries
		assertThat(export.get("filmmakers").findValuesAsString("name")).containsExactly("Damon Lindelof", "J.J. Abrams",
				"Michael Mann");
		// step 21: no hidden studio or network, none only a hidden or trashed entry carries
		assertThat(heat.get("studios").toString())
			.isEqualTo("[{\"name\":\"Own Studio\"},{\"name\":\"Warner Bros. Pictures\",\"tmdbId\":174}]");
		assertThat(entryOf(export, "Lost").get("networks").toString()).isEqualTo("[{\"name\":\"ABC\",\"tmdbId\":2}]");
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
		assertThat(preview.get("collections").asInt()).as("step 28").isEqualTo(6);
		assertThat(preview.get("duplicates")).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).as("preview writes nothing").isZero();

		MockHttpServletResponse imported = post(full, "/api/import", before);
		assertThat(imported.getStatus()).isEqualTo(200);
		assertThat(read(imported).toString()).isEqualTo("{\"imported\":5,\"skipped\":0}");
		assertThat(comparable(export(full))).isEqualTo(comparable(before));
		// the hidden labels were created hidden, and nothing else became hidden
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from genre where hidden", Integer.class)).isEqualTo(1);
		// step 13: the same actors (name, TMDB id, picture, profile path, hidden flag) and roles
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(6);
		assertThat(jdbc.queryForObject("select count(*) from person where hidden", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).as("the trashed role is gone")
			.isEqualTo(5);
		// step 15: the same composers (also unused ones) and the same entry → composer links
		assertThat(jdbc.queryForObject("select count(*) from composer", Integer.class)).isEqualTo(5);
		assertThat(jdbc.queryForObject("select c.name from entry e join composer c on c.id = e.composer_id"
				+ " where e.title = 'Heat'", String.class)).isEqualTo("Elliot Goldenthal");
		assertThat(jdbc.queryForObject("select tmdb_person_id from composer where name = 'Elliot Goldenthal'",
				Integer.class)).isEqualTo(5581);
		// step 16: the same trailer
		assertThat(jdbc.queryForObject("select trailer_key from entry where title = 'Heat'", String.class))
			.isEqualTo("14oNcFxiVaQ");
		// step 20: the same filmmakers (also unused ones) and lists in order
		assertThat(jdbc.queryForObject("select count(*) from filmmaker", Integer.class)).isEqualTo(6);
		assertThat(jdbc.queryForList("select f.name from entry e join entry_director d on d.entry_id = e.id"
				+ " join filmmaker f on f.id = d.filmmaker_id where e.title = 'Heat' order by d.position", String.class))
			.containsExactly("Michael Mann", "J.J. Abrams");
		// step 21: the studios and networks of the exported entries, with their TMDB ids and flags, once each
		assertThat(jdbc.queryForList("select name || ':' || coalesce(tmdb_company_id, 0) || ':' || hidden from studio"
				+ " order by name", String.class)).containsExactlyInAnyOrder("Own Studio:0:false", "Warner Bros. Pictures:174:false",
						SECRET + " only-hidden studio:0:false", SECRET + " studio:99:true");
		assertThat(jdbc.queryForObject("select count(*) from network where hidden", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_studio", Integer.class)).isEqualTo(5);
		// step 28: the six existing collections (two hidden), their links and members, the reach table rebuilt
		assertThat(jdbc.queryForObject("select count(*) from collection", Integer.class)).isEqualTo(6);
		assertThat(jdbc.queryForList("select name from collection where hidden order by name", String.class))
			.containsExactly(SECRET + " sub", SECRET + " tree");
		assertThat(jdbc.queryForObject("select count(*) from collection_child", Integer.class)).isEqualTo(4);
		assertThat(jdbc.queryForObject("select count(*) from collection_entry", Integer.class)).isEqualTo(7);
		assertThat(jdbc.queryForObject("select count(*) from collection_reach", Integer.class))
			.as("(c, c) for six, Crime and Favourites to Mann films, All time to Crime and Mann films, the tree to sub")
			.isEqualTo(11);
	}

	@Test
	void exportWipeImportInNormalModeGivesTheSameVisibleData() throws Exception {
		seed();
		JsonNode before = export(normal);
		jdbc.update("delete from entry");
		jdbc.update("delete from person");
		jdbc.update("delete from composer");
		jdbc.update("delete from filmmaker");
		jdbc.update("delete from tag");
		jdbc.update("delete from genre");
		jdbc.update("delete from studio");
		jdbc.update("delete from network");
		jdbc.update("delete from collection");

		assertThat(post(normal, "/api/import", before).getStatus()).isEqualTo(200);
		assertThat(comparable(export(normal))).isEqualTo(comparable(before));
		assertThat(before.get("collections").findValuesAsString("name")).as("step 28")
			.containsExactly("All time", "Crime", "Favourites", "Mann films");
		assertThat(jdbc.queryForObject("select count(*) from collection where hidden", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from person where hidden", Integer.class)).isZero();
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

	/**
	 * Step 15 review, finding 1: residual risk 6 through the import. A file composer whose name (ignoring case) or TMDB
	 * person id a composer only a hidden or trashed entry names has links that row; the entry gets its spelling and no
	 * second row is created.
	 */
	@Test
	void residualRisk6AnImportedComposerOnlyHiddenEntriesNameGetsItsExistingSpelling() throws Exception {
		seed();
		JsonNode file = fileV3("{\"id\":\"a\",\"name\":\"" + (SECRET + " composer").toUpperCase() + "\"},"
				+ "{\"id\":\"b\",\"name\":\"Other spelling\",\"tmdbPersonId\":77},"
				+ "{\"id\":\"c\",\"name\":\"" + (SECRET + " only-trashed composer").toUpperCase() + "\"}",
				"{\"type\":\"MOVIE\",\"title\":\"By name\",\"composer\":\"a\"}",
				"{\"type\":\"MOVIE\",\"title\":\"By TMDB id\",\"composer\":\"b\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Trashed one\",\"composer\":\"c\"}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode export = export(normal);
		assertThat(export.get("composers").findValuesAsString("name")).contains(SECRET + " composer",
				SECRET + " only-trashed composer");
		assertThat(export.get("composers").findValuesAsString("name")).doesNotContain("Other spelling");
		assertThat(jdbc.queryForObject("select count(*) from composer", Integer.class)).as("nothing new").isEqualTo(5);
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
				"{\"type\":\"SERIES\",\"title\":\"Bad\",\"runtimeMinutes\":90,"
						+ "\"watchEvents\":[{\"watchedOn\":\"2020-01-01\"}],\"seasons\":[{\"seasonNumber\":1,\"episodeCount\":2},"
						+ "{\"seasonNumber\":1,\"episodeCount\":3}],"
						+ "\"watchthroughs\":[{\"status\":\"IN_PROGRESS\",\"currentSeason\":1,\"currentEpisode\":9}]}",
				"{\"type\":\"MOVIE\"}", "{\"title\":\"No type\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Two\",\"runtimeMinutes\":0,\"watchthroughs\":[{\"status\":\"FINISHED\"}],\"genres\":[{\"name\":\" \"}]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(normal, url, file);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.has("entries[0].title")).isFalse();
			assertThat(errors.get("entries[1].runtimeMinutes").asString()).contains("does not apply");
			assertThat(errors.get("entries[1].watchEvents").asString()).contains("movies only");
			assertThat(errors.get("entries[1].seasons").asString()).contains("listed twice");
			assertThat(errors.get("entries[1].watchthroughs[0].currentEpisode").asString()).contains("has only");
			assertThat(errors.get("entries[2].title").asString()).contains("required");
			assertThat(errors.get("entries[3].type").asString()).contains("required");
			assertThat(errors.get("entries[4].watchthroughs").asString()).contains("series only");
			assertThat(errors.get("entries[4].genres").asString()).contains("names");
			assertThat(errors.get("entries[4].runtimeMinutes").asString()).contains("at least 1");
		}
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).as("all or nothing").isZero();
	}

	@Test
	void malformedFilesAreA400() throws Exception {
		for (String json : List.of("{}", "{\"entries\":null}", "{\"entries\":[null]}", "{\"version\":11,\"entries\":[]}",
				"{\"version\":2,\"people\":[null],\"entries\":[]}",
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
		assertThat(comparable(export(normal))).isEqualTo(comparable(first));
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

	// -----------------------------------------------------------------------------------------------------------------
	// Actors and roles (file version 2, step 13)
	// -----------------------------------------------------------------------------------------------------------------

	private static JsonNode fileV2(String people, String... entries) {
		return JSON.readTree("{\"version\":2,\"people\":[" + people + "],\"entries\":[" + String.join(",", entries) + "]}");
	}

	@Test
	void aVersion1FileStillImports() throws Exception {
		assertThat(post(normal, "/api/import", fileOf("{\"type\":\"MOVIE\",\"title\":\"Old file\"}")).getStatus())
			.isEqualTo(200);
		assertThat(titles(export(normal))).containsExactly("Old file");
	}

	/**
	 * R61: skipping an entry leaves nothing of it behind, also not the actors only skipped entries name; actors no entry
	 * of the file names (a full export's roleless ones) are still created.
	 */
	@Test
	void anActorOnlySkippedEntriesUseIsNotCreated() throws Exception {
		JsonNode file = fileV2("{\"id\":\"a\",\"name\":\"Actor A\"},{\"id\":\"b\",\"name\":\"Actor B\"},"
				+ "{\"id\":\"c\",\"name\":\"Actor C\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Kept\",\"cast\":[{\"person\":\"a\"}]}",
				"{\"type\":\"MOVIE\",\"title\":\"Skipped\",\"cast\":[{\"person\":\"b\"}]}");
		((ObjectNode) file).putArray("skip").add(1);
		assertThat(read(post(full, "/api/import", file)).toString()).isEqualTo("{\"imported\":1,\"skipped\":1}");
		assertThat(jdbc.queryForList("select name from person order by name", String.class))
			.containsExactly("Actor A", "Actor C");

		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);
		((ObjectNode) file).remove("skip");
		assertThat(read(post(full, "/api/import", file)).toString()).isEqualTo("{\"imported\":2,\"skipped\":0}");
		assertThat(jdbc.queryForList("select name from person order by name", String.class))
			.containsExactly("Actor A", "Actor B", "Actor C");
	}

	@Test
	void actorsAreLinkedByTmdbIdOrCreatedAndExistingOnesAreNeverChanged() throws Exception {
		UUID existing = person(12446, "P. Sellers", false, "https://example.org/mine.jpg", null);
		JsonNode file = fileV2("{\"id\":\"a\",\"tmdbPersonId\":12446,\"name\":\"Peter Sellers\",\"pictureUrl\":"
				+ "\"https://example.org/theirs.jpg\"},{\"id\":\"b\",\"name\":\"Aunt Mary\",\"pictureUrl\":\" https://example.org/m.jpg \"},"
				+ "{\"id\":\"c\",\"name\":\"Aunt Mary\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Film\",\"cast\":[{\"person\":\"a\",\"character\":\" Mandrake \",\"voice\":true,"
						+ "\"order\":0,\"tmdbRoleKey\":\"k1\"},{\"person\":\"a\",\"character\":\"MANDRAKE\",\"tmdbRoleKey\":\"k2\"},"
						+ "{\"person\":\"b\"},"
						+ "{\"person\":\"c\"}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select name || ' ' || picture_url from person where id = ?", String.class,
				existing)).isEqualTo("P. Sellers https://example.org/mine.jpg");
		assertThat(jdbc.queryForObject("select count(*) from person where name = 'Aunt Mary'", Integer.class))
			.as("names are never matched").isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from person where picture_url = 'https://example.org/m.jpg'",
				Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class))
			.as("a repeated role (same actor, same character ignoring case and spaces) counts once (R60)")
			.isEqualTo(3);
		// a file exported before R60 carries tmdbRoleKey: ignored, it still imports
		assertThat(jdbc.queryForObject("select character_name from entry_cast where person_id = ?", String.class,
				existing)).isEqualTo("Mandrake");
	}

	/** A hand-merged file lists one TMDB person twice: both entries share one actor row (no unique violation). */
	@Test
	void twoFileActorsWithOneTmdbIdBecomeOneActor() throws Exception {
		JsonNode file = fileV2("{\"id\":\"a\",\"tmdbPersonId\":12446,\"name\":\"Peter Sellers\"},"
				+ "{\"id\":\"b\",\"tmdbPersonId\":12446,\"name\":\"P. Sellers\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Film\",\"cast\":[{\"person\":\"a\",\"character\":\"A\"},"
						+ "{\"person\":\"b\",\"character\":\"B\"}]}");
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from person where tmdb_person_id = 12446", Integer.class))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isEqualTo(2);
	}

	@Test
	void anInvalidActorOrRoleRejectsTheWholeImportKeyedByPosition() throws Exception {
		JsonNode file = fileV2("{\"id\":\"a\",\"name\":\"Fine\"},{\"id\":\"a\",\"name\":\" \",\"pictureUrl\":\"javascript:x\","
				+ "\"tmdbPersonId\":0,\"tmdbProfilePath\":\"nope\"},{\"name\":\"No id\"}",
				"{\"type\":\"MOVIE\",\"title\":\"M\",\"cast\":[{\"person\":\"a\"},{\"person\":\"zz\",\"order\":-1,"
						+ "\"episodeCount\":2,\"character\":\"" + "x".repeat(201) + "\",\"tmdbRoleKey\":\"" + "k".repeat(101)
						+ "\"}]}",
				"{\"type\":\"SERIES\",\"title\":\"S\",\"cast\":[{\"person\":\"a\",\"episodeCount\":-1}]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(full, url, file);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.has("people[0].id")).isFalse();
			for (String key : List.of("people[1].id", "people[1].name", "people[1].pictureUrl", "people[1].tmdbPersonId",
					"people[1].tmdbProfilePath", "people[2].id", "entries[0].cast[1].person", "entries[0].cast[1].order",
					"entries[0].cast[1].episodeCount", "entries[0].cast[1].character",
					"entries[1].cast[0].episodeCount")) {
				assertThat(errors.has(key)).as(url + " " + key + ": " + errors).isTrue();
			}
			assertThat(errors.has("entries[0].cast[1].tmdbRoleKey")).as("an old file's role key is ignored (R60)")
				.isFalse();
			assertThat(errors.has("entries[0].cast[0].person")).isFalse();
		}
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).as("all or nothing").isZero();
	}

	/** {@code hidden} of an actor in the file only counts in full mode. */
	@Test
	void anActorsHiddenFlagOnlyCountsInFullMode() throws Exception {
		JsonNode file = fileV2("{\"id\":\"a\",\"name\":\"" + SECRET + " imported\",\"hidden\":true}",
				"{\"type\":\"MOVIE\",\"title\":\"M\",\"cast\":[{\"person\":\"a\"}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from person where hidden", Integer.class)).isZero();
		assertThat(post(full, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from person where hidden", Integer.class)).isEqualTo(1);
		JsonNode malformed = fileV2("{\"id\":\"a\",\"name\":\"x\",\"hidden\":\"garbage\"}");
		assertThat(post(normal, "/api/import", malformed).getStatus()).isEqualTo(200);
		assertThat(post(full, "/api/import", malformed).getStatus()).isEqualTo(400);
	}

	/**
	 * R62: a malformed {@code hidden} (full mode only) names its place in the file like every other import error; normal
	 * mode ignores the values.
	 */
	@Test
	void aMalformedHiddenIsReportedWithItsPosition() throws Exception {
		JsonNode file = fileV2("{\"id\":\"a\",\"name\":\"Fine\",\"hidden\":false},{\"id\":\"b\",\"name\":\"B\",\"hidden\":\"x\"}",
				"{\"type\":\"MOVIE\",\"title\":\"M\",\"hidden\":1,\"tags\":[{\"name\":\"t\",\"hidden\":\"yes\"}],"
						+ "\"genres\":[{\"name\":\"g\",\"hidden\":true}],\"cast\":[{\"person\":\"a\"}]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(full, url, file);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.propertyNames()).as(url + " " + errors)
				.containsExactlyInAnyOrder("people[1].hidden", "entries[0].hidden", "entries[0].tags[0].hidden");
			assertThat(errors.get("people[1].hidden").asString()).isEqualTo("Hidden must be true or false");
		}
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).as("all or nothing").isZero();
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
	}

	/**
	 * Residual risks 4 and 7 (plan.md Feature 3, approved / accepted 2026-11-21) in the import: an imported actor with
	 * the TMDB id of a hidden actor links the hidden one (its role is never shown); one with the TMDB id of a
	 * visible-flagged actor only a hidden entry uses links that actor, which then shows its existing name and picture.
	 */
	@Test
	void residualRisks4And7NormalModeImportLinksActorsByTmdbId() throws Exception {
		seed();
		JsonNode file = fileV2("{\"id\":\"h\",\"tmdbPersonId\":99,\"name\":\"Someone\"},"
				+ "{\"id\":\"o\",\"tmdbPersonId\":98,\"name\":\"Someone else\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Imported\",\"cast\":[{\"person\":\"h\"},{\"person\":\"o\"}]}");
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getContentAsString()).doesNotContain(SECRET);
		assertThat(jdbc.queryForObject("select count(*) from person where tmdb_person_id in (98, 99)", Integer.class))
			.as("never a duplicate").isEqualTo(2);
		JsonNode export = export(normal);
		JsonNode cast = entryOf(export, "Imported").get("cast");
		assertThat(cast).as("the hidden actor's role is not shown").hasSize(1);
		assertThat(export.get("people").toString()).contains(SECRET + " only-hidden-actor")
			.contains("https://example.org/" + SECRET + ".jpg")
			.doesNotContain(SECRET + " actor\"");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Composers (step 15, file version 3)
	// -----------------------------------------------------------------------------------------------------------------

	private static JsonNode fileV3(String composers, String... entries) {
		return JSON.readTree("{\"version\":3,\"composers\":[" + composers + "],\"entries\":[" + String.join(",", entries)
				+ "]}");
	}

	@Test
	void composersAreLinkedByTmdbIdOrNameOrCreatedAndOnlySkippedOnesAreLeftOut() throws Exception {
		composer("E. Goldenthal", 5581);
		composer("howard shore", null);
		JsonNode file = fileV3("{\"id\":\"a\",\"name\":\"Elliot Goldenthal\",\"tmdbPersonId\":5581},"
				+ "{\"id\":\"b\",\"name\":\" Howard Shore \",\"tmdbPersonId\":117},{\"id\":\"c\",\"name\":\"New One\"},"
				+ "{\"id\":\"d\",\"name\":\"Only skipped\"},{\"id\":\"e\",\"name\":\"Unused\"}",
				"{\"type\":\"MOVIE\",\"title\":\"By TMDB id\",\"composer\":\"a\"}",
				"{\"type\":\"MOVIE\",\"title\":\"By name\",\"composer\":\"b\"}",
				"{\"type\":\"SERIES\",\"title\":\"New\",\"composer\":\"c\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Skipped\",\"composer\":\"d\"}",
				"{\"type\":\"MOVIE\",\"title\":\"Shares\",\"composer\":\"c\"}");
		((ObjectNode) file).putArray("skip").add(3);
		assertThat(read(post(normal, "/api/import", file)).toString()).isEqualTo("{\"imported\":4,\"skipped\":1}");
		// an existing composer is never renamed; one typed by hand gets the file's TMDB person id
		assertThat(jdbc.queryForList("select name || ':' || coalesce(tmdb_person_id, 0) from composer order by name",
				String.class)).containsExactly("E. Goldenthal:5581", "howard shore:117", "New One:0", "Unused:0");
		assertThat(jdbc.queryForObject("select count(distinct composer_id) from entry", Integer.class)).isEqualTo(3);
		assertThat(jdbc.queryForObject("select c.name from entry e join composer c on c.id = e.composer_id"
				+ " where e.title = 'Shares'", String.class)).isEqualTo("New One");
	}

	@Test
	void anInvalidComposerOrReferenceRejectsTheWholeImportKeyedByPosition() throws Exception {
		JsonNode file = fileV3("{\"id\":\"a\",\"name\":\" \"},{\"id\":\"a\",\"name\":\"Twice\",\"tmdbPersonId\":0},"
				+ "{\"name\":\"No id\"}", "{\"type\":\"MOVIE\",\"title\":\"Bad ref\",\"composer\":\"zz\"}");
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(r.getStatus()).isEqualTo(400);
		JsonNode errors = read(r).get("errors");
		assertThat(errors.get("composers[0].name").asString()).isEqualTo("must be 1 to 300 characters");
		assertThat(errors.get("composers[1].id").asString()).isEqualTo("is used by another composer of the file");
		assertThat(errors.get("composers[1].tmdbPersonId").asString()).isEqualTo("must be at least 1");
		assertThat(errors.get("composers[2].id").asString()).isEqualTo("is required");
		assertThat(errors.get("entries[0].composer").asString()).isEqualTo("is not a composer of the file");
		assertThat(jdbc.queryForObject("select count(*) from composer", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void aVersion2FileWithoutComposersStillImports() throws Exception {
		assertThat(post(normal, "/api/import", fileV2("", "{\"type\":\"MOVIE\",\"title\":\"V2\"}")).getStatus())
			.isEqualTo(200);
		assertThat(entryOf(export(normal), "V2").has("composer")).isFalse();
		assertThat(export(normal).get("composers")).isEmpty();
	}

	private static JsonNode fileOf(String... entries) {
		return JSON.readTree("{\"version\":1,\"entries\":[" + String.join(",", entries) + "]}");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Collections (step 28, file version 9)
	// -----------------------------------------------------------------------------------------------------------------

	private static JsonNode fileV9(String entries, String collections) {
		return JSON.readTree("{\"version\":9,\"entries\":[" + entries + "],\"collections\":[" + collections + "]}");
	}

	private static List<String> strings(JsonNode array) {
		List<String> result = new ArrayList<>();
		array.forEach(n -> result.add(n.asString()));
		return result;
	}

	private static JsonNode collectionOf(JsonNode export, String name) {
		for (JsonNode c : export.get("collections")) {
			if (c.get("name").asString().equals(name)) {
				return c;
			}
		}
		throw new AssertionError("no collection " + name);
	}

	/** Plan: the existing collections, by name, with their parents and live members; no {@code topLevel}. */
	@Test
	void theExportHasTheCollectionsThatExistForTheSession() throws Exception {
		seed();
		JsonNode export = export(full);
		assertThat(export.get("collections").findValuesAsString("name")).as("by name; not the one with only a trashed entry")
			.containsExactly("All time", "Crime", "Favourites", "Mann films", SECRET + " sub", SECRET + " tree");
		Map<String, String> entryIds = new java.util.HashMap<>();
		export.get("entries").forEach(e -> entryIds.put(e.get("title").asString(), e.get("id").asString()));
		JsonNode crime = collectionOf(export, "Crime");
		JsonNode favourites = collectionOf(export, "Favourites");
		JsonNode mann = collectionOf(export, "Mann films");
		assertThat(mann.toString()).isEqualTo("{\"id\":\"" + mann.get("id").asString() + "\",\"name\":\"Mann films\","
				+ "\"hidden\":false,\"parents\":[\"" + crime.get("id").asString() + "\",\"" + favourites.get("id").asString()
				+ "\"],\"entries\":[\"" + entryIds.get("Heat") + "\"]}");
		assertThat(strings(crime.get("entries"))).as("by title")
			.containsExactly(entryIds.get("Heat"), entryIds.get("Ronin"));
		JsonNode allTime = collectionOf(export, "All time");
		assertThat(allTime.has("entries")).as("only a sub-collection").isFalse();
		assertThat(allTime.has("parents")).as("top level").isFalse();
		assertThat(allTime.has("topLevel")).isFalse();
		assertThat(crime.get("parents").get(0).asString()).isEqualTo(allTime.get("id").asString());
		JsonNode tree = collectionOf(export, SECRET + " tree");
		assertThat(tree.get("hidden").asBoolean()).isTrue();
		assertThat(strings(tree.get("entries")))
			.containsExactly(entryIds.get("Lost"), entryIds.get(SECRET + " movie"));
		assertThat(collectionOf(export, SECRET + " sub").get("parents").get(0).asString())
			.isEqualTo(tree.get("id").asString());

		JsonNode normalExport = export(normal);
		assertThat(normalExport.get("collections").findValuesAsString("name"))
			.containsExactly("All time", "Crime", "Favourites", "Mann films");
		assertThat(collectionOf(normalExport, "Mann films").has("hidden")).isFalse();
		assertThat(collectionOf(normalExport, "Mann films").get("parents")).hasSize(2);
	}

	@Test
	void anExportWithoutCollectionsHasNoCollectionsProperty() throws Exception {
		api.createId(normal, movie("Alone"));
		assertThat(export(full).has("collections")).isFalse();
		assertThat(export(normal).has("collections")).isFalse();
	}

	/** Plan: "a normal import makes everything not hidden, which always fits". */
	@Test
	void aNormalImportOfAFullFileMakesEveryCollectionVisible() throws Exception {
		seed();
		JsonNode before = export(full);
		TestData.wipe(jdbc);
		normal = AuthTestSupport.normal(mvc);

		assertThat(read(post(normal, "/api/import/preview", before)).get("collections").asInt()).isEqualTo(6);
		assertThat(post(normal, "/api/import", before).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from collection where hidden", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from collection_child where hidden", Integer.class)).isZero();
		assertThat(export(normal).get("collections").findValuesAsString("name")).containsExactly("All time", "Crime",
				"Favourites", "Mann films", SECRET + " sub", SECRET + " tree");
	}

	/** Plan: the file checks, all or nothing, the same in the preview; the kept-apart ones in a full import only. */
	@Test
	void badCollectionsAreA400KeyedByPositionAndWriteNothing() throws Exception {
		JsonNode file = fileV9("{\"id\":\"a\",\"type\":\"MOVIE\",\"title\":\"A\"},"
				+ "{\"id\":\"h\",\"type\":\"MOVIE\",\"title\":\"H\",\"hidden\":true}",
				"{\"id\":\"c0\",\"name\":\"Zero\",\"entries\":[\"a\"]},"
						+ "{\"id\":\"c0\",\"name\":\" \",\"entries\":[\"x\"]},"
						+ "{\"name\":\"No id\",\"parents\":[\"nope\",null]},"
						+ "{\"id\":\"h1\",\"name\":\"Hidden\",\"hidden\":true,\"entries\":[\"h\",\"a\"],\"parents\":[\"c0\"]},"
						+ "{\"id\":\"n1\",\"name\":\"Normal\",\"entries\":[\"h\"]},"
						+ "{\"id\":\"l1\",\"name\":\"Loop 1\",\"parents\":[\"l2\"],\"entries\":[\"a\"]},"
						+ "{\"id\":\"l2\",\"name\":\"Loop 2\",\"parents\":[\"l1\"]},"
						+ "{\"id\":\"self\",\"name\":\"Self\",\"parents\":[\"self\"],\"entries\":[\"a\"]},"
						+ "{\"id\":\"long\",\"name\":\"" + "x".repeat(101) + "\",\"description\":\"" + "y".repeat(2001)
						+ "\",\"entries\":[\"a\"]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(full, url, file);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.get("collections[1].id").asString()).isEqualTo("is used by another collection of the file");
			assertThat(errors.get("collections[1].name").asString()).isEqualTo("is required");
			assertThat(errors.get("collections[1].entries[0]").asString()).isEqualTo("is not an entry of the file");
			assertThat(errors.get("collections[2].id").asString()).isEqualTo("is required");
			assertThat(errors.get("collections[2].parents[0]").asString()).isEqualTo("is not a collection of the file");
			assertThat(errors.get("collections[2].parents[1]").asString()).isEqualTo("is not a collection of the file");
			assertThat(errors.get("collections[3].parents[0]").asString())
				.isEqualTo("can't be linked: one is hidden and the other is not");
			assertThat(errors.has("collections[3].entries[0]")).as("a hidden collection holds hidden entries").isFalse();
			assertThat(errors.get("collections[4].entries[0]").asString())
				.isEqualTo("is hidden; only a hidden collection can hold it");
			assertThat(errors.has("collections[5].parents[0]")).as("the first link of the loop").isFalse();
			assertThat(errors.get("collections[6].parents[0]").asString()).isEqualTo("would put the collection inside itself");
			assertThat(errors.get("collections[7].parents[0]").asString()).isEqualTo("would put the collection inside itself");
			assertThat(errors.get("collections[8].name").asString()).isEqualTo("must be at most 100 characters");
			assertThat(errors.get("collections[8].description").asString()).isEqualTo("must be at most 2000 characters");
			assertThat(errors.has("collections[0].id")).isFalse();
		}
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from collection", Integer.class)).isZero();

		// normal mode: everything comes in not hidden, so the kept-apart refusals can't happen; the rest stays
		JsonNode errors = read(post(normal, "/api/import", file)).get("errors");
		assertThat(errors.has("collections[3].parents[0]")).isFalse();
		assertThat(errors.has("collections[4].entries[0]")).isFalse();
		assertThat(errors.get("collections[6].parents[0]").asString()).isEqualTo("would put the collection inside itself");
		assertThat(errors.toString()).doesNotContainIgnoringCase("hidden");
		assertThat(jdbc.queryForObject("select count(*) from collection", Integer.class)).isZero();
	}

	@Test
	void aMalformedCollectionHiddenFlagIsA400InFullModeOnly() throws Exception {
		JsonNode file = fileV9("{\"id\":\"a\",\"type\":\"MOVIE\",\"title\":\"A\"}",
				"{\"id\":\"c\",\"name\":\"C\",\"hidden\":\"garbage\",\"entries\":[\"a\"]}");
		MockHttpServletResponse r = post(full, "/api/import", file);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("collections[0].hidden")).isTrue();
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from collection where not hidden", Integer.class)).isEqualTo(1);
	}

	/**
	 * Plan: a collection that ends up with no member (none in the file, or all skipped; recursively) is left out
	 * silently with its links; the preview counts only the collections it creates. A parent named twice counts once, a
	 * {@code topLevel} in the file is ignored, and top level is "no parent".
	 */
	@Test
	void collectionsWithoutMembersAreLeftOutAndTheRestIsLinked() throws Exception {
		JsonNode file = fileV9("{\"id\":\"a\",\"type\":\"MOVIE\",\"title\":\"A\"},"
				+ "{\"id\":\"b\",\"type\":\"MOVIE\",\"title\":\"B\"},{\"type\":\"MOVIE\",\"title\":\"No id\"}",
				"{\"id\":\"empty\",\"name\":\"Empty\",\"topLevel\":true},"
						+ "{\"id\":\"onlyB\",\"name\":\"Only B\",\"entries\":[\"b\",\"b\"]},"
						+ "{\"id\":\"aboveB\",\"name\":\"Above only B\"},"
						+ "{\"id\":\"kept\",\"name\":\"Kept\",\"entries\":[\"a\",\"b\",\"a\"],"
						+ "\"parents\":[\"top\",\"top\",\"aboveB\"],\"topLevel\":true},"
						+ "{\"id\":\"top\",\"name\":\"Top\",\"parents\":[]},"
						+ "{\"id\":\"underEmpty\",\"name\":\"Under empty\",\"parents\":[\"onlyB\"]}");
		((ObjectNode) file.get("collections").get(1)).putArray("parents").add("aboveB");
		JsonNode preview = read(post(normal, "/api/import/preview", file));
		assertThat(preview.get("collections").asInt()).as("Kept, Top, Above only B and Only B").isEqualTo(4);

		((ObjectNode) file).putArray("skip").add(1);
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		assertThat(jdbc.queryForList("select name from collection order by name", String.class))
			.as("Above only B stays: Kept is in it").containsExactly("Above only B", "Kept", "Top");
		JsonNode list = read(api.get(normal, "/api/collections"));
		Map<String, JsonNode> byName = new java.util.HashMap<>();
		list.forEach(c -> byName.put(c.get("name").asString(), c));
		assertThat(strings(byName.get("Kept").get("parentIds")))
			.containsExactlyInAnyOrder(byName.get("Top").get("id").asString(),
					byName.get("Above only B").get("id").asString());
		assertThat(byName.get("Kept").get("topLevel").asBoolean()).isFalse();
		assertThat(byName.get("Kept").get("entryCount").asInt()).isEqualTo(1);
		assertThat(byName.get("Top").get("topLevel").asBoolean()).isTrue();
		assertThat(byName.get("Top").get("memberCount").asInt()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from collection_reach", Integer.class))
			.as("(c, c) for three, Top and Above only B to Kept").isEqualTo(5);
	}

	/** Plan: "Versions 1 to 8 import unchanged": an older file has no collections, and none are created. */
	@Test
	void aVersion8FileImportsWithoutCollections() throws Exception {
		JsonNode file = JSON.readTree("{\"version\":8,\"entries\":[{\"id\":\"a\",\"type\":\"MOVIE\",\"title\":\"A\"}]}");
		assertThat(read(post(normal, "/api/import/preview", file)).get("collections").asInt()).isZero();
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from collection", Integer.class)).isZero();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Trailer (step 16, file version 4)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aTrailerLinkInTheFileIsStoredAsItsKeyAndABadOneRejectsTheImport() throws Exception {
		JsonNode file = JSON.readTree("{\"version\":4,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Key\","
				+ "\"trailer\":\"14oNcFxiVaQ\"},{\"type\":\"SERIES\",\"title\":\"Link\","
				+ "\"trailer\":\"https://youtu.be/dQw4w9WgXcQ?t=3\"}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode export = export(normal);
		assertThat(entryOf(export, "Key").get("trailer").asString()).isEqualTo("14oNcFxiVaQ");
		assertThat(entryOf(export, "Link").get("trailer").asString()).isEqualTo("dQw4w9WgXcQ");

		JsonNode bad = JSON.readTree("{\"version\":4,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Ok\"},"
				+ "{\"type\":\"MOVIE\",\"title\":\"Bad\",\"trailer\":\"https://vimeo.com/1\"}]}");
		MockHttpServletResponse r = post(normal, "/api/import", bad);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("entries[1].trailer").asString())
			.isEqualTo("Trailer must be a YouTube or Dailymotion video link");
		assertThat(titles(export(normal))).containsExactlyInAnyOrder("Key", "Link");
	}

	@Test
	void aVersion3FileWithoutTrailersStillImports() throws Exception {
		assertThat(post(normal, "/api/import", fileV3("", "{\"type\":\"MOVIE\",\"title\":\"V3\"}")).getStatus())
			.isEqualTo(200);
		JsonNode v3 = entryOf(export(normal), "V3");
		assertThat(v3.has("trailer")).isFalse();
		assertThat(v3.get("unknownFields").toString()).doesNotContain("trailer");
	}


	// -----------------------------------------------------------------------------------------------------------------
	// Dailymotion trailers (step 29, Feature 21 D3: the file version stays 9)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aDailymotionTrailerSurvivesTheRoundTrip() throws Exception {
		// not Heat, whose YouTube key other assertions use
		api.createId(full, movie("Ronin").known("trailer", "https://dai.ly/x8abc12"));
		api.createId(full, series("Dark").known("trailer", "dQw4w9WgXcQ"));
		JsonNode before = export(full);
		assertThat(before.get("version").asInt()).isEqualTo(10);
		assertThat(entryOf(before, "Ronin").get("trailer").asString()).isEqualTo("dailymotion:x8abc12");
		assertThat(entryOf(before, "Dark").get("trailer").asString()).isEqualTo("dQw4w9WgXcQ");

		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);
		assertThat(post(full, "/api/import", before).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select trailer_key from entry where title = 'Ronin'", String.class))
			.isEqualTo("dailymotion:x8abc12");
		assertThat(jdbc.queryForObject("select trailer_key from entry where title = 'Dark'", String.class))
			.isEqualTo("dQw4w9WgXcQ");
		assertThat(comparable(export(full))).isEqualTo(comparable(before));
	}

	@Test
	void aDailymotionLinkInTheFileIsStoredAsItsTaggedIdAndABadOneRejectsTheImport() throws Exception {
		JsonNode file = JSON.readTree("{\"version\":9,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Stored\","
				+ "\"trailer\":\"dailymotion:k1AbC9xyz\"},{\"type\":\"SERIES\",\"title\":\"Link\","
				+ "\"trailer\":\"https://www.dailymotion.com/video/x7tgad0_some-title_news\"}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode export = export(normal);
		assertThat(entryOf(export, "Stored").get("trailer").asString()).isEqualTo("dailymotion:k1AbC9xyz");
		assertThat(entryOf(export, "Link").get("trailer").asString()).isEqualTo("dailymotion:x7tgad0");

		JsonNode bad = JSON.readTree("{\"version\":9,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Ok\"},"
				+ "{\"type\":\"MOVIE\",\"title\":\"Bad\",\"trailer\":\"https://www.dailymotion.com/video/a8abc12\"}]}");
		MockHttpServletResponse r = post(normal, "/api/import", bad);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("entries[1].trailer").asString())
			.isEqualTo("Trailer must be a YouTube or Dailymotion video link");
		assertThat(titles(export(normal))).containsExactlyInAnyOrder("Stored", "Link");
	}
	// -----------------------------------------------------------------------------------------------------------------
	// Shorts (step 30, file version 10)
	// -----------------------------------------------------------------------------------------------------------------

	private void addShorts(Cookie session, UUID entry, String... links) throws Exception {
		StringBuilder json = new StringBuilder("{\"links\":[");
		for (int i = 0; i < links.length; i++) {
			json.append(i == 0 ? "" : ",").append('"').append(links[i]).append('"');
		}
		assertThat(api.send(session, HttpMethod.POST, "/api/entries/" + entry + "/shorts",
				json.append("]}").toString()).getStatus()).isEqualTo(200);
	}

	@Test
	void shortsSurviveTheRoundTripInTheirOrderWithTheirTitles() throws Exception {
		UUID ronin = api.createId(full, movie("Ronin"));
		UUID dark = api.createId(full, series("Dark").with("hidden", true));
		api.createId(full, movie("Plain"));
		addShorts(full, ronin, "https://www.youtube.com/shorts/xizCjjwdhIw", "https://youtu.be/dQw4w9WgXcQ",
				"auQMz7wBCM0");
		addShorts(full, dark, "aaaaaaaaaaa");
		jdbc.update("update entry_short set title = 'Beaux + Oatmeal' where video_key = 'xizCjjwdhIw'");
		// a saved order: the last first
		JsonNode list = read(api.get(full, "/api/entries/" + ronin + "/shorts"));
		api.send(full, HttpMethod.PUT, "/api/entries/" + ronin + "/shorts/order", "{\"ids\":[\""
				+ list.get(2).get("id").asString() + "\",\"" + list.get(0).get("id").asString() + "\",\""
				+ list.get(1).get("id").asString() + "\"]}");

		JsonNode before = export(full);
		assertThat(before.get("version").asInt()).isEqualTo(10);
		assertThat(entryOf(before, "Ronin").get("shorts").toString()).isEqualTo("[{\"video\":\"auQMz7wBCM0\"},"
				+ "{\"video\":\"xizCjjwdhIw\",\"title\":\"Beaux + Oatmeal\"},{\"video\":\"dQw4w9WgXcQ\"}]");
		assertThat(entryOf(before, "Dark").get("shorts").toString()).isEqualTo("[{\"video\":\"aaaaaaaaaaa\"}]");
		assertThat(entryOf(before, "Plain").has("shorts")).as("left out when there are none").isFalse();

		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);
		assertThat(post(full, "/api/import", before).getStatus()).isEqualTo(200);
		assertThat(comparable(export(full))).isEqualTo(comparable(before));
	}

	@Test
	void theNormalModeExportHasOnlyTheShortsOfVisibleEntries() throws Exception {
		UUID ronin = api.createId(full, movie("Ronin"));
		UUID hidden = api.createId(full, movie(SECRET).with("hidden", true));
		addShorts(full, ronin, "xizCjjwdhIw");
		addShorts(full, hidden, "dQw4w9WgXcQ");
		JsonNode normalExport = export(normal);
		assertThat(normalExport.toString()).doesNotContain("dQw4w9WgXcQ").doesNotContain(SECRET);
		assertThat(entryOf(normalExport, "Ronin").get("shorts").toString()).isEqualTo("[{\"video\":\"xizCjjwdhIw\"}]");
		assertThat(export(full).toString()).contains("dQw4w9WgXcQ");
	}

	@Test
	void theImportChecksEveryShortAndTakesLinksAndTitlesAsTheyCome() throws Exception {
		String twentyOne = String.join(",", java.util.stream.IntStream.range(0, 21)
			.mapToObj(i -> String.format("{\"video\":\"many-shrt%02d\"}", i))
			.toList());
		JsonNode bad = JSON.readTree("{\"version\":10,\"entries\":["
				+ "{\"type\":\"MOVIE\",\"title\":\"A\",\"shorts\":[{\"video\":\"xizCjjwdhIw\"},"
				+ "{\"video\":\"https://youtu.be/xizCjjwdhIw\"}]},"
				+ "{\"type\":\"MOVIE\",\"title\":\"B\",\"shorts\":[{\"video\":\"https://www.dailymotion.com/video/x8abc12\"},"
				+ "{\"title\":\"no video\"}]},"
				+ "{\"type\":\"MOVIE\",\"title\":\"C\",\"shorts\":[" + twentyOne + "]}]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(normal, url, bad);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.get("entries[0].shorts[1]").asString()).isEqualTo("repeats a short of this entry");
			assertThat(errors.get("entries[1].shorts[0]").asString()).isEqualTo("Not a YouTube Short link");
			assertThat(errors.get("entries[1].shorts[1]").asString()).isEqualTo("Not a YouTube Short link");
			assertThat(errors.get("entries[2].shorts").asString()).isEqualTo("must have at most 20 shorts");
		}
		MockHttpServletResponse nullShort = post(normal, "/api/import", JSON.readTree(
				"{\"version\":10,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"D\",\"shorts\":[null]}]}"));
		assertThat(nullShort.getStatus()).isEqualTo(400);
		assertThat(read(nullShort).get("errors").has("entries[0].shorts[0]")).as(nullShort.getContentAsString()).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).as("all or nothing").isZero();

		// a version 9 file has no shorts; links become keys, titles are cleaned and kept
		assertThat(post(normal, "/api/import", JSON.readTree("{\"version\":9,\"entries\":[{\"type\":\"MOVIE\","
				+ "\"title\":\"Old\"}]}")).getStatus()).isEqualTo(200);
		JsonNode good = JSON.readTree("{\"version\":10,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"New\",\"shorts\":["
				+ "{\"video\":\"https://www.youtube.com/shorts/auQMz7wBCM0\",\"title\":\"  Puppies\\nplaying \"},"
				+ "{\"video\":\"https://youtu.be/dQw4w9WgXcQ\"},"
				+ "{\"video\":\"xizCjjwdhIw\",\"title\":\"  \"}]}]}");
		assertThat(post(normal, "/api/import", good).getStatus()).isEqualTo(200);
		assertThat(entryOf(export(normal), "New").get("shorts").toString())
			.isEqualTo("[{\"video\":\"auQMz7wBCM0\",\"title\":\"Puppies playing\"},"
					+ "{\"video\":\"dQw4w9WgXcQ\"},{\"video\":\"xizCjjwdhIw\"}]");
		assertThat(entryOf(export(normal), "Old").has("shorts")).isFalse();
	}

	/**
	 * A version 10 file written while the app had Instagram Reels (step 30 to 30.10) still imports: its
	 * {@code instagram:<code>} shorts are left out without an error and don't count toward the 20; Instagram links and
	 * every other invalid value are refused as before.
	 */
	@Test
	void aVersion10FileWithInstagramReelsImportsWithoutThem() throws Exception {
		String twentyReels = String.join(",", java.util.stream.IntStream.range(0, 20)
			.mapToObj(i -> String.format("{\"video\":\"instagram:reel%02dxyz\"}", i))
			.toList());
		String twentyYouTube = String.join(",", java.util.stream.IntStream.range(0, 20)
			.mapToObj(i -> String.format("{\"video\":\"youtube-%03d\"}", i))
			.toList());
		JsonNode file = JSON.readTree("{\"version\":10,\"entries\":["
				+ "{\"type\":\"MOVIE\",\"title\":\"Mixed\",\"shorts\":[{\"video\":\"instagram:DHYnmSYppVC\"},"
				+ "{\"video\":\"xizCjjwdhIw\",\"title\":\"Beaux + Oatmeal\"},{\"video\":\"instagram:DAZrdwpMEiv\"},"
				+ "{\"video\":\"auQMz7wBCM0\"},{\"video\":\"instagram:DHYnmSYppVC\"}]},"
				+ "{\"type\":\"MOVIE\",\"title\":\"Only reels\",\"shorts\":[{\"video\":\"instagram:DI6kbw0J9nl\"}]},"
				+ "{\"type\":\"SERIES\",\"title\":\"Forty\",\"shorts\":[" + twentyReels + "," + twentyYouTube
				+ "]}]}");
		assertThat(read(post(normal, "/api/import/preview", file)).get("entries").asInt()).isEqualTo(3);
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode after = export(normal);
		assertThat(entryOf(after, "Mixed").get("shorts").toString())
			.isEqualTo("[{\"video\":\"xizCjjwdhIw\",\"title\":\"Beaux + Oatmeal\"},{\"video\":\"auQMz7wBCM0\"}]");
		assertThat(entryOf(after, "Only reels").has("shorts")).isFalse();
		assertThat(entryOf(after, "Forty").get("shorts").size()).isEqualTo(20);
		assertThat(after.toString()).doesNotContain("instagram");
		assertThat(jdbc.queryForObject("select count(*) from entry_short where video_key like 'instagram:%'",
				Integer.class)).isZero();

		// an Instagram link, a near miss of the old stored form and other invalid values are still refused
		TestData.wipe(jdbc);
		normal = AuthTestSupport.normal(mvc);
		JsonNode bad = JSON.readTree("{\"version\":10,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Bad\",\"shorts\":["
				+ "{\"video\":\"instagram:DHYnmSYppVC\"},{\"video\":\"https://www.instagram.com/reel/DHYnmSYppVC\"},"
				+ "{\"video\":\"Instagram:DHYnmSYppVC\"},{\"video\":\"instagram:abcd\"},"
				+ "{\"video\":\"dailymotion:x8abc12\"}]}]}");
		for (String url : List.of("/api/import/preview", "/api/import")) {
			MockHttpServletResponse r = post(normal, url, bad);
			assertThat(r.getStatus()).as(url).isEqualTo(400);
			JsonNode errors = read(r).get("errors");
			assertThat(errors.has("entries[0].shorts[0]")).as("a removed Reel is no error").isFalse();
			for (int k = 1; k <= 4; k++) {
				assertThat(errors.get("entries[0].shorts[" + k + "]").asString()).as("shorts[%d]", k)
					.isEqualTo("Not a YouTube Short link");
			}
		}
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The removed manual rating (step 23.1)
	// -----------------------------------------------------------------------------------------------------------------

	/** An older export still carries ratings and "rating" in unknownFields: both are ignored, in both modes. */
	@Test
	void anOlderFileWithRatingsStillImports() throws Exception {
		JsonNode file = JSON.readTree("{\"version\":6,\"entries\":["
				+ "{\"type\":\"MOVIE\",\"title\":\"Rated\",\"rating\":8,\"unknownFields\":[\"originalTitle\"]},"
				+ "{\"type\":\"SERIES\",\"title\":\"Unrated\",\"unknownFields\":[\"rating\",\"description\"]},"
				+ "{\"type\":\"MOVIE\",\"title\":\"Out of range\",\"rating\":11}]}");
		for (Cookie session : List.of(normal, full)) {
			assertThat(read(post(session, "/api/import/preview", file)).get("entries").asInt()).isEqualTo(3);
		}
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		assertThat(read(r).toString()).isEqualTo("{\"imported\":3,\"skipped\":0}");
		JsonNode export = export(normal);
		assertThat(export.toString()).doesNotContain("rating");
		assertThat(entryOf(export, "Rated").get("unknownFields").toString()).isEqualTo("[\"originalTitle\"]");
		assertThat(entryOf(export, "Unrated").get("unknownFields").toString()).isEqualTo("[\"description\"]");
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where field_key = 'rating'",
				Integer.class)).isZero();
		assertThat(read(api.get(normal, "/api/tasks")).toString()).doesNotContain("rating");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Directors and creators (file version 5, step 20)
	// -----------------------------------------------------------------------------------------------------------------

	private static JsonNode fileV5(String filmmakers, String... entries) {
		return JSON.readTree("{\"version\":5,\"filmmakers\":[" + filmmakers + "],\"entries\":["
				+ String.join(",", entries) + "]}");
	}

	private List<String> listOf(String table, String title) {
		return jdbc.queryForList("select f.name from entry e join " + table + " l on l.entry_id = e.id"
				+ " join filmmaker f on f.id = l.filmmaker_id where e.title = ? order by l.position", String.class, title);
	}

	@Test
	void aVersion4FileStillImportsWithoutDirectorsOrCreators() throws Exception {
		JsonNode file = JSON.readTree("{\"version\":4,\"composers\":[],\"entries\":[{\"type\":\"MOVIE\","
				+ "\"title\":\"Old\",\"trailer\":\"14oNcFxiVaQ\"}]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(read(api.get(normal, "/api/entries")).get("items").get(0).get("fieldStates").get("director").asString())
			.isEqualTo("MISSING");
	}

	@Test
	void filmmakersAreLinkedInOrderAndOnlySkippedEntriesOnesAreNotCreated() throws Exception {
		api.create(normal, movie("Existing").known("director", List.of("lana wachowski")));
		JsonNode file = fileV5("{\"id\":\"a\",\"name\":\"Lana Wachowski\",\"tmdbPersonId\":9339},"
				+ "{\"id\":\"b\",\"name\":\"Lilly Wachowski\",\"tmdbPersonId\":9340},"
				+ "{\"id\":\"c\",\"name\":\"Only skipped\"},{\"id\":\"d\",\"name\":\"LILLY WACHOWSKI\"}",
				"{\"type\":\"MOVIE\",\"title\":\"The Matrix\",\"directors\":[\"b\",\"a\",\"d\",\"b\"]}",
				"{\"type\":\"SERIES\",\"title\":\"Sense8\",\"creators\":[\"a\"]}",
				"{\"type\":\"MOVIE\",\"title\":\"Skipped\",\"directors\":[\"c\"]}");
		assertThat(post(normal, "/api/import", ((ObjectNode) file).set("skip", JSON.readTree("[2]"))).getStatus())
			.isEqualTo(200);
		assertThat(listOf("entry_director", "The Matrix")).as("file order; one row named twice counts once")
			.containsExactly("Lilly Wachowski", "lana wachowski");
		assertThat(listOf("entry_creator", "Sense8")).containsExactly("lana wachowski");
		assertThat(jdbc.queryForList("select name from filmmaker", String.class))
			.containsExactlyInAnyOrder("lana wachowski", "Lilly Wachowski");
		assertThat(jdbc.queryForObject("select tmdb_person_id from filmmaker where name = 'lana wachowski'",
				Integer.class)).as("linked by name, given the TMDB id").isEqualTo(9339);
	}

	@Test
	void badDirectorOrCreatorReferencesAreA400KeyedByPosition() throws Exception {
		JsonNode bad = fileV5("{\"id\":\"a\",\"name\":\"A\"}",
				"{\"type\":\"MOVIE\",\"title\":\"x\",\"directors\":[\"a\",\"nobody\"]}",
				"{\"type\":\"SERIES\",\"title\":\"y\",\"directors\":[\"a\"]}",
				"{\"type\":\"MOVIE\",\"title\":\"z\",\"creators\":[\"a\"]}");
		MockHttpServletResponse r = post(normal, "/api/import", bad);
		assertThat(r.getStatus()).isEqualTo(400);
		JsonNode errors = read(r).get("errors");
		assertThat(errors.get("entries[0].directors[1]").asString()).isEqualTo("is not a filmmaker of the file");
		assertThat(errors.get("entries[1].director").asString()).isEqualTo("Director does not apply to SERIES");
		assertThat(errors.get("entries[2].creator").asString()).isEqualTo("Creator does not apply to MOVIE");
		JsonNode badFilmmaker = fileV5("{\"id\":\"a\",\"name\":\" \"},{\"id\":\"a\",\"name\":\"B\",\"tmdbPersonId\":0}",
				"{\"type\":\"MOVIE\",\"title\":\"x\"}");
		errors = read(post(normal, "/api/import/preview", badFilmmaker)).get("errors");
		assertThat(errors.get("filmmakers[0].name").asString()).isEqualTo("must be 1 to 300 characters");
		assertThat(errors.get("filmmakers[1].id").asString()).isEqualTo("is used by another filmmaker of the file");
		assertThat(errors.get("filmmakers[1].tmdbPersonId").asString()).isEqualTo("must be at least 1");
		assertThat(jdbc.queryForObject("select count(*) from filmmaker", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	/**
	 * Step 20: residual risk 6 through the import, like the composers: a file filmmaker whose name or TMDB person id a
	 * filmmaker only a hidden entry names has links that row; the entry gets its spelling and no second row.
	 */
	@Test
	void residualRisk6AnImportedFilmmakerOnlyHiddenEntriesNameGetsItsExistingSpelling() throws Exception {
		seed();
		JsonNode file = fileV5("{\"id\":\"a\",\"name\":\"" + (SECRET + " director").toUpperCase() + "\"},"
				+ "{\"id\":\"b\",\"name\":\"Other spelling\",\"tmdbPersonId\":77}",
				"{\"type\":\"MOVIE\",\"title\":\"By name\",\"directors\":[\"a\"]}",
				"{\"type\":\"SERIES\",\"title\":\"By TMDB id\",\"creators\":[\"b\"]}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		assertThat(listOf("entry_director", "By name")).containsExactly(SECRET + " director");
		assertThat(listOf("entry_creator", "By TMDB id")).containsExactly(SECRET + " director");
		assertThat(jdbc.queryForObject("select count(*) from filmmaker", Integer.class)).as("nothing new").isEqualTo(6);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Studios and networks (file version 6, step 21)
	// -----------------------------------------------------------------------------------------------------------------

	private static JsonNode fileV6(String... entries) {
		return JSON.readTree("{\"version\":6,\"entries\":[" + String.join(",", entries) + "]}");
	}

	private List<String> linked(String table, String title) {
		return jdbc.queryForList("select l.name from entry e join entry_" + table + " el on el.entry_id = e.id join "
				+ table + " l on l.id = el." + table + "_id where e.title = ? order by l.name", String.class, title);
	}

	@Test
	void aVersion5FileStillImportsWithoutStudiosOrNetworks() throws Exception {
		JsonNode file = fileV5("", "{\"type\":\"SERIES\",\"title\":\"Old\"}");
		assertThat(post(normal, "/api/import", file).getStatus()).isEqualTo(200);
		JsonNode entry = read(api.get(normal, "/api/entries")).get("items").get(0);
		assertThat(entry.get("fieldStates").get("studio").asString()).isEqualTo("MISSING");
		assertThat(entry.get("fieldStates").get("network").asString()).isEqualTo("MISSING");
	}

	@Test
	void studiosAndNetworksAreLinkedLikeGenresAndNeverToAHiddenOneInNormalMode() throws Exception {
		api.create(normal, movie("Existing").known("studio", List.of("a24")));
		jdbc.update("insert into studio (id, name, tmdb_company_id) values (?, 'Warner Bros. Pictures', 174)",
				UUID.randomUUID());
		jdbc.update("insert into network (id, name, hidden) values (?, ?, true)", UUID.randomUUID(), "Secret TV");
		JsonNode file = fileV6("{\"type\":\"MOVIE\",\"title\":\"Moonlight\",\"studios\":[{\"name\":\"A24\","
				+ "\"tmdbId\":41077},{\"name\":\"Other spelling\",\"tmdbId\":174},{\"name\":\" Plan B \","
				+ "\"hidden\":true}]}",
				"{\"type\":\"SERIES\",\"title\":\"Show\",\"networks\":[{\"name\":\"secret tv\"}],"
						+ "\"studios\":[{\"name\":\"PLAN B\"}]}",
				"{\"type\":\"MOVIE\",\"title\":\"Skipped\",\"studios\":[{\"name\":\"Only skipped\"}]}");
		assertThat(post(normal, "/api/import", ((ObjectNode) file).set("skip", JSON.readTree("[2]"))).getStatus())
			.isEqualTo(200);
		// by TMDB id, else backfilled by name, a typed name ignoring case; hidden in the file is ignored in normal mode
		assertThat(linked("studio", "Moonlight")).containsExactlyInAnyOrder("Plan B", "Warner Bros. Pictures", "a24");
		assertThat(jdbc.queryForObject("select tmdb_company_id from studio where name = 'a24'", Integer.class))
			.isEqualTo(41077);
		assertThat(linked("studio", "Show")).containsExactly("Plan B");
		assertThat(jdbc.queryForObject("select count(*) from studio where hidden", Integer.class)).isZero();
		// a name like a hidden network's: a separate visible one, no error
		assertThat(linked("network", "Show")).containsExactly("secret tv");
		assertThat(jdbc.queryForObject("select count(*) from network", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from studio where name = 'Only skipped'", Integer.class))
			.as("only skipped entries name it").isZero();

		// full mode: the file's hidden flag counts for a label that has to be created, and links a hidden one by name
		JsonNode fullFile = fileV6("{\"type\":\"SERIES\",\"title\":\"Full\",\"networks\":[{\"name\":"
				+ "\"SECRET TV\",\"hidden\":true},{\"name\":\"New hidden\",\"tmdbId\":5,\"hidden\":true}]}");
		assertThat(post(full, "/api/import", fullFile).getStatus()).isEqualTo(200);
		assertThat(linked("network", "Full")).containsExactlyInAnyOrder("New hidden", "Secret TV");
		assertThat(jdbc.queryForObject("select count(*) from network where hidden", Integer.class)).isEqualTo(2);
	}

	/**
	 * Review R107: plan.md Feature 3, residual risks 4 and 6, through the import of studios and networks. A file studio
	 * carrying the TMDB id of a hidden studio links that row silently (risk 4): the entry comes back without it. A file
	 * name of a visible-flagged studio or network that only a hidden or trashed entry carries links that row and gives
	 * its spelling (risk 6). Nothing beyond that is revealed: the answer and the entries never name the hidden one, and
	 * no second row is created.
	 */
	@Test
	void residualRisks4And6AnImportedStudioOrNetworkLinksAHiddenOneByIdAndGivesTheSpellingOfOneOnlyHiddenEntriesCarry()
			throws Exception {
		UUID hiddenStudio = UUID.randomUUID();
		jdbc.update("insert into studio (id, name, hidden, tmdb_company_id) values (?, ?, true, 900)", hiddenStudio,
				SECRET + " hidden studio");
		String onlyHidden = SECRET + " only-hidden studio";
		String onlyTrashed = SECRET + " only-trashed network";
		api.createId(full, movie(SECRET + " movie").with("hidden", true).known("studio", List.of(onlyHidden)));
		UUID trashed = api.createId(full, series("Trashed").known("network", List.of(onlyTrashed)));
		assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);

		JsonNode file = fileV6(
				"{\"type\":\"MOVIE\",\"title\":\"By id\",\"studios\":[{\"name\":\"Other spelling\",\"tmdbId\":900}]}",
				"{\"type\":\"SERIES\",\"title\":\"By name\",\"studios\":[{\"name\":\"" + onlyHidden.toUpperCase()
						+ "\"}],\"networks\":[{\"name\":\"" + onlyTrashed.toUpperCase() + "\"}]}");
		MockHttpServletResponse r = post(normal, "/api/import", file);
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getContentAsString()).doesNotContainIgnoringCase(SECRET);

		// risk 4: the hidden row is linked, the entry shows no studio
		assertThat(linked("studio", "By id")).containsExactly(SECRET + " hidden studio");
		UUID byId = jdbc.queryForObject("select id from entry where title = 'By id'", UUID.class);
		JsonNode byIdEntry = read(api.entry(normal, byId));
		assertThat(byIdEntry.get("studios")).isEmpty();
		assertThat(byIdEntry.toString()).doesNotContain(SECRET);
		assertThat(jdbc.queryForObject("select count(*) from studio where tmdb_company_id = 900", Integer.class))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from studio where name = 'Other spelling'", Integer.class))
			.as("no visible duplicate").isZero();

		// risk 6: the existing spelling, the one row
		UUID byName = jdbc.queryForObject("select id from entry where title = 'By name'", UUID.class);
		JsonNode byNameEntry = read(api.entry(normal, byName));
		assertThat(byNameEntry.get("studios").findValuesAsString("name")).containsExactly(onlyHidden);
		assertThat(byNameEntry.get("networks").findValuesAsString("name")).containsExactly(onlyTrashed);
		assertThat(jdbc.queryForObject("select count(*) from studio where lower(name) = ?", Integer.class, onlyHidden))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from network where lower(name) = ?", Integer.class, onlyTrashed))
			.isEqualTo(1);
		assertThat(export(normal).toString()).doesNotContain(SECRET + " hidden studio");
	}

	@Test
	void badStudiosOrNetworksAreA400KeyedByPosition() throws Exception {
		JsonNode bad = fileV6("{\"type\":\"MOVIE\",\"title\":\"x\",\"networks\":[{\"name\":\"HBO\"}]}",
				"{\"type\":\"MOVIE\",\"title\":\"y\",\"studios\":[{\"name\":\" \"}]}",
				"{\"type\":\"SERIES\",\"title\":\"z\",\"networks\":[{\"name\":\"" + "x".repeat(301) + "\"}]}",
				"{\"type\":\"MOVIE\",\"title\":\"w\",\"studios\":[{\"name\":\"A\",\"tmdbId\":0}]}");
		MockHttpServletResponse r = post(normal, "/api/import", bad);
		assertThat(r.getStatus()).isEqualTo(400);
		JsonNode errors = read(r).get("errors");
		assertThat(errors.get("entries[0].network").asString()).isEqualTo("Network does not apply to MOVIE");
		assertThat(errors.toString()).contains("studios");
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
		JsonNode valid = fileV6("{\"type\":\"MOVIE\",\"title\":\"y\",\"studios\":[{\"name\":\" \"}]}",
				"{\"type\":\"SERIES\",\"title\":\"z\",\"networks\":[{\"name\":\"" + "x".repeat(301) + "\"}]}",
				"{\"type\":\"MOVIE\",\"title\":\"w\",\"studios\":[{\"name\":\"A\",\"tmdbId\":0}]}");
		errors = read(post(normal, "/api/import/preview", valid)).get("errors");
		assertThat(errors.get("entries[0].studios").asString()).isEqualTo("must be a list of names");
		assertThat(errors.get("entries[1].networks").asString()).isEqualTo("names must be at most 300 characters");
		assertThat(errors.get("entries[2].studios").asString()).isEqualTo("TMDB ids must be at least 1");
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isZero();
	}

}
