package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * TMDB genres are linked by {@code tmdb_genre_id} ({@code EntryRequest.tmdbGenreIds}), on create and when taking TMDB's
 * genres over. plan.md: "TMDB import: a hidden genre is still linked (it's TMDB data), just not shown". Heat (949) has
 * Crime 80, Drama 18, Action 28 on TMDB; Breaking Bad (1396) has Drama 18, Crime 80.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TmdbGenreLinkingTest {

	static final String SECRET = "zzsecret";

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

	/** A hidden genre for TMDB's Drama (18), with a name that must never show up in normal mode. */
	private UUID seedHiddenDrama() {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into genre (id, tmdb_genre_id, name, hidden) values (?, 18, ?, true)", id,
				SECRET + " drama");
		return id;
	}

	/** Heat from TMDB, with the given TMDB genre ids applied. */
	private static EntryApi.Body heat(List<Integer> tmdbGenreIds) {
		return movie("Heat").known("tmdbId", 949).known("runtimeMinutes", 170).with("tmdbGenreIds", tmdbGenreIds);
	}

	private JsonNode created(Cookie session, EntryApi.Body body) throws Exception {
		MockHttpServletResponse r = api.create(session, body);
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		return read(r);
	}

	private static List<String> names(JsonNode labels) {
		List<String> result = new ArrayList<>();
		labels.forEach(n -> result.add(n.get("name").asString()));
		return result;
	}

	private List<Integer> tmdbGenreIdsOf(String entryId) {
		return jdbc.queryForList("select g.tmdb_genre_id from entry_genre eg join genre g on g.id = eg.genre_id"
				+ " where eg.entry_id = ?::uuid order by g.tmdb_genre_id", Integer.class, entryId);
	}

	/** Inserts a new visible genre without TMDB id and links it to the entry, bypassing the API's name linking. */
	private void linkNewGenre(String entryId, String name) {
		UUID genre = UUID.randomUUID();
		jdbc.update("insert into genre (id, name) values (?, ?)", genre, name);
		jdbc.update("insert into entry_genre (entry_id, genre_id) values (?::uuid, ?)", entryId, genre);
	}

	private int count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Integer.class, args);
	}

	/**
	 * Documents plan.md Feature 3, residual risk 6 (review R34, accepted 2026-11-20): a visible-flagged genre with
	 * TMDB's id that only a hidden entry carries (here hand-typed as {@code drama} in full mode, later given id 18)
	 * keeps its spelling, so normal mode's {@code tmdbGenreIds: [18]} shows {@code drama} instead of TMDB's
	 * {@code Drama}.
	 */
	@Test
	void residualRisk6ATmdbGenreOnlyAHiddenEntryUsesKeepsItsSpelling() throws Exception {
		api.createId(full, movie(SECRET + " movie").with("hidden", true).known("genre", List.of("drama")));
		jdbc.update("update genre set tmdb_genre_id = 18 where name = 'drama'");
		assertThat(api.get(normal, "/api/genres").getContentAsString()).doesNotContainIgnoringCase("drama");

		JsonNode heat = created(normal, heat(List.of(18)));
		assertThat(names(heat.get("genres"))).containsExactly("drama");
		assertThat(count("select count(*) from genre where tmdb_genre_id = 18")).isEqualTo(1);
	}

	@Test
	void anImportCreatesGenresWithTheirTmdbIdAndReusesThemByTmdbId() throws Exception {
		JsonNode heat = created(normal, heat(List.of(80, 18, 28)));
		assertThat(names(heat.get("genres"))).containsExactly("Action", "Crime", "Drama");
		JsonNode bb = created(normal,
				series("Breaking Bad").known("tmdbId", 1396).with("tmdbGenreIds", List.of(18, 80)));
		assertThat(names(bb.get("genres"))).containsExactly("Crime", "Drama");
		assertThat(jdbc.queryForList("select tmdb_genre_id from genre order by tmdb_genre_id", Integer.class))
			.containsExactly(18, 28, 80);
		// a renamed genre is still TMDB's genre: matched by id, not by name
		jdbc.update("update genre set name = 'Krimi' where tmdb_genre_id = 80");
		JsonNode again = created(normal, heat(List.of(80)));
		assertThat(names(again.get("genres"))).containsExactly("Krimi");
		assertThat(count("select count(*) from genre")).isEqualTo(3);
	}

	@Test
	void namesAndTmdbGenreIdsTogetherGiveTheUnion() throws Exception {
		JsonNode heat = created(normal, heat(List.of(80)).known("genre", List.of("Heist")));
		assertThat(names(heat.get("genres"))).containsExactly("Crime", "Heist");
		assertThat(count("select count(*) from genre where name = 'Heist' and tmdb_genre_id is null")).isEqualTo(1);
	}

	/** Checklist: a TMDB import in normal mode links a hidden genre silently, without any visible difference. */
	@Test
	void inNormalModeAnImportLinksTheHiddenGenreSilently() throws Exception {
		// the same import without a hidden genre, for comparison
		JsonNode control = created(normal, heat(List.of(80, 28)));
		TestData.wipe(jdbc);
		normal = AuthTestSupport.normal(mvc); // the wipe ends the sessions
		full = AuthTestSupport.full(mvc);

		UUID hiddenDrama = seedHiddenDrama();
		// the preview leaves it out, so the client applies Crime and Action only
		JsonNode preview = read(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949"));
		assertThat(names(preview.get("genres"))).containsExactly("Crime", "Action");

		MockHttpServletResponse r = api.create(normal, heat(List.of(80, 28)));
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode heat = read(r);
		String id = heat.get("id").asString();
		assertThat(r.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden")
			.doesNotContain(hiddenDrama.toString());
		assertThat(names(heat.get("genres"))).isEqualTo(names(control.get("genres")));
		assertThat(heat.get("fieldStates")).isEqualTo(control.get("fieldStates"));
		assertThat(heat.propertyNames()).containsExactlyInAnyOrderElementsOf(control.propertyNames());

		// linked, and no second (visible) Drama
		assertThat(tmdbGenreIdsOf(id)).containsExactly(18, 28, 80);
		assertThat(count("select count(*) from genre where tmdb_genre_id = 18")).isEqualTo(1);
		assertThat(count("select count(*) from genre")).isEqualTo(3);

		// later reads in normal mode don't show it either
		for (String url : List.of("/api/entries/" + id, "/api/entries", "/api/genres", "/api/genres?q=drama",
				"/api/entries/" + id + "/tmdb-diff", "/api/tmdb/preview?type=MOVIE&tmdbId=949")) {
			MockHttpServletResponse read = api.get(normal, url);
			assertThat(read.getStatus()).as(url).isEqualTo(200);
			assertThat(read.getContentAsString()).as(url).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden")
				.doesNotContain(hiddenDrama.toString());
		}
		// the genres match TMDB's as far as normal mode can tell
		assertThat(read(api.get(normal, "/api/entries/" + id + "/tmdb-diff")).get("differing").toString())
			.doesNotContain("genre");
		assertThat(names(read(api.get(normal, "/api/genres")))).containsExactly("Action", "Crime");

		// full mode shows it linked, with the hidden flag
		JsonNode inFull = read(api.get(full, "/api/entries/" + id));
		assertThat(names(inFull.get("genres"))).containsExactly("Action", "Crime", SECRET + " drama");
		assertThat(inFull.get("genres").get(2).get("hidden").asBoolean()).isTrue();
	}

	@Test
	void inNormalModeTheIdOfAHiddenGenreIsLinkedWithoutAnErrorOrADuplicate() throws Exception {
		seedHiddenDrama();
		MockHttpServletResponse r = api.create(normal, heat(List.of(80, 18, 28)));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(r.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
		assertThat(names(read(r).get("genres"))).containsExactly("Action", "Crime");
		assertThat(count("select count(*) from genre where tmdb_genre_id = 18")).isEqualTo(1);
		assertThat(count("select count(*) from genre where name ilike 'drama'")).isZero();
	}

	@Test
	void inNormalModeASeriesWhoseOnlyTmdbGenresAreHiddenLooksLikeOneWithoutGenres() throws Exception {
		seedHiddenDrama();
		jdbc.update("insert into genre (id, tmdb_genre_id, name, hidden) values (?, 80, ?, true)", UUID.randomUUID(),
				SECRET + " crime");
		JsonNode preview = read(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=1396"));
		assertThat(preview.get("genres")).isEmpty();
		JsonNode bb = created(normal, series("Breaking Bad").known("tmdbId", 1396).with("tmdbGenreIds", List.of()));
		assertThat(bb.get("genres")).isEmpty();
		assertThat(bb.get("fieldStates").get("genre").asString()).isEqualTo("MISSING");
		assertThat(bb.toString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
		assertThat(tmdbGenreIdsOf(bb.get("id").asString())).containsExactly(18, 80);
		assertThat(count("select count(*) from genre")).isEqualTo(2);
	}

	@Test
	void fullModeChoosesHiddenGenresItselfAndGetsNothingAdded() throws Exception {
		UUID hiddenDrama = seedHiddenDrama();
		JsonNode preview = read(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=949"));
		assertThat(names(preview.get("genres"))).containsExactly("Crime", "Drama", "Action");

		JsonNode withoutDrama = created(full, heat(List.of(80)));
		assertThat(tmdbGenreIdsOf(withoutDrama.get("id").asString())).containsExactly(80);

		JsonNode withDrama = created(full, heat(List.of(80, 18)));
		assertThat(tmdbGenreIdsOf(withDrama.get("id").asString())).containsExactly(18, 80);
		assertThat(withDrama.get("genres")).anySatisfy(g -> {
			assertThat(g.get("id").asString()).isEqualTo(hiddenDrama.toString());
			assertThat(g.get("hidden").asBoolean()).isTrue();
		});
		assertThat(count("select count(*) from genre where tmdb_genre_id = 18")).isEqualTo(1);
	}

	@Test
	void aGenreWithoutTmdbIdGetsItWhenATmdbGenreOfThatNameIsApplied() throws Exception {
		created(normal, movie("Some heist").known("genre", List.of("crime")));
		JsonNode heat = created(normal, heat(List.of(80, 28)));
		assertThat(names(heat.get("genres"))).containsExactly("Action", "crime");
		assertThat(count("select count(*) from genre")).isEqualTo(2);
		assertThat(count("select count(*) from genre where name = 'crime' and tmdb_genre_id = 80")).isEqualTo(1);
	}

	/**
	 * Review R10: in normal mode only genres the session can see (not hidden <i>and</i> carried by a visible live entry)
	 * are backfill candidates. A not-hidden "drama" carried only by a hidden entry must not make the visible "Drama"
	 * ambiguous: normal mode sees exactly what it sees without the hidden entry.
	 */
	@Test
	void inNormalModeAGenreOnlyOnHiddenEntriesIsNoBackfillCandidate() throws Exception {
		List<String> withHidden = backfillDramaInNormalMode(true);
		TestData.wipe(jdbc);
		normal = AuthTestSupport.normal(mvc); // the wipe ends the sessions
		full = AuthTestSupport.full(mvc);
		List<String> without = backfillDramaInNormalMode(false);

		assertThat(without).containsExactly("genres: [Drama]", "heat: [Drama]");
		assertThat(withHidden).isEqualTo(without);
	}

	/**
	 * Visible "Drama" (no TMDB id), optionally a second, visible "drama" only a hidden entry carries, then Heat with
	 * TMDB's Drama (18): normal mode's genre list and Heat's genres.
	 */
	private List<String> backfillDramaInNormalMode(boolean hiddenEntryWithDrama) throws Exception {
		created(normal, movie("Some drama").known("genre", List.of("Drama")));
		if (hiddenEntryWithDrama) {
			// a case duplicate from before review R12 (the API links "drama" to "Drama" now), so seeded directly
			JsonNode secret = created(full, movie("Secret").with("hidden", true));
			linkNewGenre(secret.get("id").asString(), "drama");
		}
		JsonNode heat = created(normal, heat(List.of(18)));
		return List.of("genres: " + names(read(api.get(normal, "/api/genres"))),
				"heat: " + names(heat.get("genres")));
	}

	@Test
	void anAmbiguousNameIsNotBackfilledAndANormalSessionNeverBackfillsAHiddenGenre() throws Exception {
		// two visible genres called Action without TMDB id: which one is TMDB's is unclear, so a new one is created
		created(normal, movie("Action one").known("genre", List.of("Action")));
		// a case duplicate from before review R12 (the API links "action" to "Action" now), so seeded directly
		linkNewGenre(created(normal, movie("Action two")).get("id").asString(), "action");
		// a hidden Crime without TMDB id: normal mode must not touch it
		UUID hiddenCrime = UUID.randomUUID();
		jdbc.update("insert into genre (id, name, hidden) values (?, 'Crime', true)", hiddenCrime);

		JsonNode heat = created(normal, heat(List.of(80, 28)));
		assertThat(names(heat.get("genres"))).containsExactly("Action", "Crime");
		assertThat(heat.toString()).doesNotContain(hiddenCrime.toString());
		assertThat(count("select count(*) from genre where tmdb_genre_id is null")).isEqualTo(3);
		assertThat(count("select count(*) from genre where tmdb_genre_id in (28, 80) and hidden = false")).isEqualTo(2);
		assertThat(jdbc.queryForObject("select tmdb_genre_id from genre where id = ?", Integer.class, hiddenCrime))
			.isNull();
	}

	@Test
	void takingTmdbsGenresOverOnTheComparisonScreen() throws Exception {
		seedHiddenDrama();
		UUID id = api.createId(normal, movie("Heat").known("tmdbId", 949).known("genre", List.of("Crime")));
		JsonNode diff = read(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("differing").toString()).contains("genre");
		assertThat(names(diff.get("tmdb").get("genres"))).containsExactly("Crime", "Action");
		List<Integer> offered = new ArrayList<>();
		diff.get("tmdb").get("genres").forEach(g -> offered.add(g.get("tmdbGenreId").asInt()));

		MockHttpServletResponse taken = api.update(normal, id, body().with("tmdbGenreIds", offered));
		assertThat(taken.getStatus()).as(taken.getContentAsString()).isEqualTo(200);
		assertThat(names(read(taken).get("genres"))).containsExactly("Action", "Crime");
		assertThat(taken.getContentAsString()).doesNotContain(SECRET).doesNotContainIgnoringCase("hidden");
		// Crime got its TMDB id (same row), Action is new, the hidden Drama is linked too
		assertThat(tmdbGenreIdsOf(id.toString())).containsExactly(18, 28, 80);
		assertThat(count("select count(*) from genre")).isEqualTo(3);
		assertThat(read(api.get(normal, "/api/entries/" + id + "/tmdb-diff")).get("differing").toString())
			.doesNotContain("genre");
	}

	@Test
	void tmdbGenreIdsMustBelongToTheEntrysTmdbTitle() throws Exception {
		int genres = count("select count(*) from genre");
		MockHttpServletResponse noTmdbId = api.create(normal, movie("Home video").with("tmdbGenreIds", List.of(80)));
		assertThat(noTmdbId.getStatus()).isEqualTo(400);
		assertThat(read(noTmdbId).get("errors").has("genre")).isTrue();

		MockHttpServletResponse notOfTheTitle = api.create(normal, heat(List.of(80, 99)));
		assertThat(notOfTheTitle.getStatus()).isEqualTo(400);
		assertThat(read(notOfTheTitle).get("errors").get("genre").asString()).contains("99");

		MockHttpServletResponse unknownTitle = api.create(normal,
				movie("Lost film").known("tmdbId", 1).with("tmdbGenreIds", List.of(80)));
		assertThat(unknownTitle.getStatus()).isEqualTo(400);
		assertThat(read(unknownTitle).get("errors").has("tmdbId")).isTrue();

		assertThat(count("select count(*) from entry")).isZero();
		assertThat(count("select count(*) from genre")).isEqualTo(genres);
	}

}
