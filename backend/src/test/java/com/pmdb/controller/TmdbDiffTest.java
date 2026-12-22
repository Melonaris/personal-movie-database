package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The comparison screen ({@code GET /api/entries/{id}/tmdb-diff}) against the WireMock fixtures, and taking values over
 * through the normal {@code PATCH /api/entries/{id}}, including season data.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class TmdbDiffTest {

	static final String HEAT_OVERVIEW = "Obsessive master thief Neil McCauley leads a top-notch crew on various daring"
			+ " heists throughout Los Angeles while determined detective Vincent Hanna pursues him without rest. Each"
			+ " man recognizes and respects the ability and the dedication of the other even though they are aware"
			+ " their cat-and-mouse game may end in violence.";

	static final List<Map<String, Integer>> BREAKING_BAD_SEASONS = List.of(season(1, 7), season(2, 13), season(3, 13),
			season(4, 13), season(5, 16));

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

	static Map<String, Integer> season(int number, int episodes) {
		return Map.of("seasonNumber", number, "episodeCount", episodes);
	}

	/** Heat exactly as TMDB has it. */
	static EntryApi.Body heatFromTmdb() {
		return movie("Heat").known("tmdbId", 949)
			.known("originalTitle", "Heat")
			.known("releaseDate", "1995-12-15")
			.known("description", HEAT_OVERVIEW)
			.known("posterPath", "/umSVjVdbVwtx5ryCA2QXL44Durm.jpg")
			.known("runtimeMinutes", 170)
			.known("genre", List.of("Crime", "Drama", "Action"))
			.known("composer", "Elliot Goldenthal")
			.known("director", List.of("Michael Mann"))
			.known("studio", List.of("Warner Bros. Pictures")) // step 21: one of TMDB's is no difference
			.known("trailer", "14oNcFxiVaQ");
	}

	private JsonNode diff(Cookie session, UUID id) throws Exception {
		MockHttpServletResponse r = api.get(session, "/api/entries/" + id + "/tmdb-diff");
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		return read(r);
	}

	private static List<String> texts(JsonNode list) {
		List<String> result = new ArrayList<>();
		list.forEach(n -> result.add(n.isObject() ? n.get("name").asString() : n.asString())); // genres: {tmdbGenreId, name}
		return result;
	}

	private static List<String> properties(JsonNode node) {
		List<String> result = new ArrayList<>();
		node.propertyNames().forEach(result::add);
		return result;
	}

	@Test
	void anEntryThatMatchesTmdbHasNoDifferences() throws Exception {
		UUID id = api.createId(normal, heatFromTmdb());
		JsonNode d = diff(normal, id);
		assertThat(d.get("entryId").asString()).isEqualTo(id.toString());
		assertThat(d.get("tmdbId").asInt()).isEqualTo(949);
		assertThat(d.get("differing")).isEmpty();
		assertThat(properties(d.get("current"))).containsExactlyInAnyOrder("type", "tmdbId");
		assertThat(properties(d.get("tmdb"))).containsExactlyInAnyOrder("type", "tmdbId");
	}

	@Test
	void theDiffListsOnlyTheDifferingFieldsWithBothValues() throws Exception {
		UUID id = api.createId(normal, heatFromTmdb().known("runtimeMinutes", 160)
			.known("title", "Heat (director's cut)")
			.unknown("releaseDate")
			.missing("posterPath")
			.known("genre", List.of("Crime", "drama")));
		JsonNode d = diff(normal, id);
		assertThat(texts(d.get("differing"))).containsExactly("title", "releaseDate", "posterPath", "runtimeMinutes",
				"genre");
		JsonNode current = d.get("current");
		JsonNode tmdb = d.get("tmdb");
		assertThat(current.get("title").asString()).isEqualTo("Heat (director's cut)");
		assertThat(tmdb.get("title").asString()).isEqualTo("Heat");
		assertThat(current.has("releaseDate")).as("unknown: no value").isFalse();
		assertThat(tmdb.get("releaseDate").asString()).isEqualTo("1995-12-15");
		assertThat(current.get("runtimeMinutes").asInt()).isEqualTo(160);
		assertThat(tmdb.get("runtimeMinutes").asInt()).isEqualTo(170);
		assertThat(texts(current.get("genres"))).containsExactly("Crime", "drama");
		assertThat(texts(tmdb.get("genres"))).containsExactly("Crime", "Drama", "Action");
		// the same fields only
		for (JsonNode side : List.of(current, tmdb)) {
			assertThat(side.has("description")).isFalse();
			assertThat(side.has("originalTitle")).isFalse();
		}
	}

	@Test
	void fieldsTmdbDoesNotProvideAreNeverListed() throws Exception {
		UUID id = api.createId(normal, movie("Untitled Short").known("tmdbId", 550000).known("originalTitle", "Untitled Short")
			.known("description", "my own notes")
			.known("runtimeMinutes", 12)
			.known("genre", List.of("Short"))
			.known("studio", List.of("Regency Enterprises")));
		assertThat(diff(normal, id).get("differing")).isEmpty();
	}

	@Test
	void seasonsAreComparedAsAWholeAndCanBeTakenOver() throws Exception {
		UUID id = api.createId(normal, series("Breaking Bad").known("tmdbId", 1396)
			.known("originalTitle", "Breaking Bad")
			.known("releaseDate", "2008-01-20")
			.known("seriesStatus", "RETURNING")
			.with("seasons", BREAKING_BAD_SEASONS.subList(0, 4)));
		JsonNode before = read(api.entry(normal, id));
		assertThat(before.get("seasonCount").asInt()).isEqualTo(4);
		assertThat(before.get("totalEpisodes").asInt()).isEqualTo(46);

		JsonNode d = diff(normal, id);
		assertThat(texts(d.get("differing"))).contains("seriesStatus", "seasons").doesNotContain("title");
		assertThat(d.get("current").get("seasonCount").asInt()).isEqualTo(4);
		assertThat(d.get("tmdb").get("seasonCount").asInt()).isEqualTo(5);
		assertThat(d.get("tmdb").get("totalEpisodes").asInt()).isEqualTo(62);
		assertThat(d.get("tmdb").get("seriesStatus").asString()).isEqualTo("ENDED");

		// take over the seasons and the status (a normal PATCH), leave the rest
		MockHttpServletResponse taken = api.update(normal, id,
				body().known("seriesStatus", "ENDED").with("seasons", BREAKING_BAD_SEASONS));
		assertThat(taken.getStatus()).as(taken.getContentAsString()).isEqualTo(200);
		JsonNode after = read(taken);
		assertThat(after.get("seasonCount").asInt()).isEqualTo(5);
		assertThat(after.get("totalEpisodes").asInt()).isEqualTo(62);
		assertThat(texts(diff(normal, id).get("differing"))).doesNotContain("seriesStatus", "seasons");
		assertThat(jdbc.queryForObject("select count(*) from series_season where entry_id = ?", Integer.class, id))
			.isEqualTo(5);
	}

	/** Step 35: the comparison screen offers the released episodes, not the announced ones. */
	@Test
	void seasonsAreComparedByTheirReleasedEpisodes() throws Exception {
		UUID id = api.createId(normal, series("Fake Airing Test Series").known("tmdbId", 990201)
			.with("seasons", List.of(season(1, 3), season(2, 6), season(3, 2))));
		JsonNode d = diff(normal, id);
		assertThat(texts(d.get("differing"))).contains("seasons");
		assertThat(d.get("tmdb").get("totalEpisodes").asInt()).isEqualTo(6);
		api.update(normal, id, body().with("seasons", List.of(season(1, 3), season(2, 3))));
		assertThat(texts(diff(normal, id).get("differing"))).doesNotContain("seasons");
	}

	/** Step 16: TMDB's trailer on the preview and in the diff; TMDB without one is no difference. */
	@Test
	void theTrailerIsOnThePreviewAndDiffersLikeAnyField() throws Exception {
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("trailer").asString())
			.isEqualTo("14oNcFxiVaQ");
		assertThat(ok(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("trailer").asString())
			.as("the full-mode preview too")
			.isEqualTo("14oNcFxiVaQ");
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990301")).has("trailer"))
			.as("only teasers: no trailer")
			.isFalse();

		UUID own = api.createId(normal, heatFromTmdb().known("trailer", "https://youtu.be/dQw4w9WgXcQ"));
		JsonNode d = diff(normal, own);
		assertThat(texts(d.get("differing"))).containsExactly("trailer");
		assertThat(d.get("current").get("trailer").asString()).isEqualTo("dQw4w9WgXcQ");
		assertThat(d.get("tmdb").get("trailer").asString()).isEqualTo("14oNcFxiVaQ");
		// taking it over is a normal update with the key
		api.update(normal, own, body().known("trailer", d.get("tmdb").get("trailer").asString()));
		assertThat(diff(normal, own).get("differing")).isEmpty();

		UUID none = api.createId(normal, heatFromTmdb().missing("trailer"));
		assertThat(texts(diff(normal, none).get("differing"))).containsExactly("trailer");

		// a trailer set by hand on a title TMDB has none for is never a difference
		UUID teasersOnly = api.createId(normal, movie("Heat (only teasers)").known("tmdbId", 990301)
			.known("trailer", "dQw4w9WgXcQ"));
		assertThat(texts(diff(normal, teasersOnly).get("differing"))).doesNotContain("trailer");
	}

	/**
	 * Step 20: a director or creator list differs when TMDB has candidates and the entry's list is empty or names
	 * someone who is none of them (by TMDB person id, else by name ignoring case); TMDB having nobody never differs.
	 */
	@Test
	void directorsAndCreatorsDifferWhenTheEntrysListNamesSomeoneElseOrNobody() throws Exception {
		UUID none = api.createId(normal, heatFromTmdb().missing("director"));
		JsonNode d = diff(normal, none);
		assertThat(texts(d.get("differing"))).containsExactly("director");
		assertThat(d.get("tmdb").get("directors").toString()).isEqualTo("[{\"tmdbPersonId\":638,\"name\":\"Michael Mann\"}]");
		assertThat(d.get("current").get("directors").toString()).isEqualTo("[]");
		assertThat(d.get("tmdb").has("creators")).isFalse();

		// someone else as well: differs; the current side lists the entry's names in order
		UUID more = api.createId(normal, heatFromTmdb().known("director", List.of("michael mann", "Someone Else")));
		d = diff(normal, more);
		assertThat(texts(d.get("differing"))).containsExactly("director");
		assertThat(d.get("current").get("directors").toString())
			.isEqualTo("[{\"name\":\"michael mann\"},{\"name\":\"Someone Else\"}]");
		// taking TMDB's over replaces the list by the ticked ones; the hand-typed name links by name and gets the id
		JsonNode taken = read(api.update(normal, more, body().with("tmdbDirectorIds", List.of(638))));
		assertThat(texts(taken.get("directors"))).containsExactly("michael mann");
		assertThat(diff(normal, more).get("differing")).isEmpty();
		assertThat(jdbc.queryForObject("select tmdb_person_id from filmmaker where name = 'michael mann'", Integer.class))
			.isEqualTo(638);

		// a series: creators (The Last of Us 100088: Neil Druckmann, Craig Mazin); one of them alone is no difference
		UUID show = api.createId(normal, series("The Last of Us").known("tmdbId", 100088)
			.known("creator", List.of("Craig Mazin")));
		assertThat(texts(diff(normal, show).get("differing"))).doesNotContain("creator").doesNotContain("director");
		api.update(normal, show, body().known("creator", List.of("Craig Mazin", "Nobody From TMDB")));
		d = diff(normal, show);
		assertThat(texts(d.get("differing"))).contains("creator");
		assertThat(d.get("tmdb").get("creators").toString()).isEqualTo(
				"[{\"tmdbPersonId\":1295692,\"name\":\"Neil Druckmann\"},{\"tmdbPersonId\":35796,\"name\":\"Craig Mazin\"}]");
		assertThat(d.get("tmdb").has("directors")).isFalse();

		// TMDB without a director (edge movie 550000 has no crew) is never a difference
		UUID own = api.createId(normal, movie("Own").known("tmdbId", 550000).known("director", List.of("Someone")));
		assertThat(texts(diff(normal, own).get("differing"))).doesNotContain("director");
	}

	@Test
	void takingAValueOverRemovesTheUnknownMarker() throws Exception {
		UUID id = api.createId(normal, heatFromTmdb().unknown("releaseDate"));
		assertThat(read(api.entry(normal, id)).get("fieldStates").get("releaseDate").asString()).isEqualTo("UNKNOWN");
		JsonNode updated = read(api.update(normal, id, body().known("releaseDate", "1995-12-15")));
		assertThat(updated.get("fieldStates").get("releaseDate").asString()).isEqualTo("KNOWN");
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field where entry_id = ?", Integer.class, id))
			.isZero();
		assertThat(diff(normal, id).get("differing")).isEmpty();
	}

	@Test
	void theDiffSavesNothing() throws Exception {
		UUID id = api.createId(normal, heatFromTmdb().known("runtimeMinutes", 99));
		String before = api.entry(normal, id).getContentAsString();
		diff(normal, id);
		diff(full, id);
		assertThat(api.entry(normal, id).getContentAsString()).isEqualTo(before);
	}

	@Test
	void badRequests() throws Exception {
		UUID noTmdb = api.createId(normal, movie("Home video"));
		MockHttpServletResponse r = api.get(normal, "/api/entries/" + noTmdb + "/tmdb-diff");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("tmdbId")).isTrue();

		UUID unknownToTmdb = api.createId(normal, movie("Lost film").known("tmdbId", 1));
		MockHttpServletResponse lost = api.get(normal, "/api/entries/" + unknownToTmdb + "/tmdb-diff");
		assertThat(lost.getStatus()).isEqualTo(400);
		assertThat(read(lost).get("errors").get("tmdbId").asString()).contains("TMDB has no");

		assertThat(api.get(normal, "/api/entries/" + UUID.randomUUID() + "/tmdb-diff").getStatus()).isEqualTo(404);
	}

	@Test
	void seasonsAreForSeriesOnlyAndValidated() throws Exception {
		MockHttpServletResponse onMovie = api.create(normal, movie("Heat").with("seasons", List.of(season(1, 3))));
		assertThat(onMovie.getStatus()).isEqualTo(400);
		assertThat(read(onMovie).get("errors").get("seasons").asString()).contains("do not apply");
		MockHttpServletResponse twice = api.create(normal,
				series("Twice").with("seasons", List.of(season(1, 3), season(1, 4))));
		assertThat(twice.getStatus()).isEqualTo(400);
		assertThat(read(twice).get("errors").has("seasons")).isTrue();
		MockHttpServletResponse negative = api.create(normal, series("Neg").with("seasons", List.of(season(1, -1))));
		assertThat(negative.getStatus()).isEqualTo(400);
		assertThat(read(negative).get("errors").has("seasons")).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
		// an empty list removes all seasons
		UUID id = api.createId(normal, series("Some show").with("seasons", List.of(season(1, 3))));
		JsonNode cleared = read(api.update(normal, id, body().with("seasons", List.of())));
		assertThat(cleared.has("seasonCount")).isFalse();
		assertThat(cleared.get("fieldStates").get("seasonCount").asString()).isEqualTo("MISSING");
	}

	/** Checklist: a hidden entry is a bare 404 in normal mode; hidden genres never show up in the diff. */
	@Test
	void inNormalModeTheDiffRevealsNothingHidden() throws Exception {
		UUID hidden = api.createId(full, heatFromTmdb().with("hidden", true));
		MockHttpServletResponse r = api.get(normal, "/api/entries/" + hidden + "/tmdb-diff");
		assertThat(r.getStatus()).isEqualTo(404);
		assertThat(r.getContentAsString()).isEmpty();
		assertThat(diff(full, hidden).get("differing")).isEmpty();

		// a visible Heat whose Drama genre is hidden (linked in full mode, then the genre hidden)
		UUID visible = api.createId(full, heatFromTmdb());
		jdbc.update("update genre set tmdb_genre_id = 18, hidden = true where name = 'Drama'");
		MockHttpServletResponse d = api.get(normal, "/api/entries/" + visible + "/tmdb-diff");
		assertThat(d.getStatus()).isEqualTo(200);
		assertThat(read(d).get("differing")).isEmpty();
		assertThat(d.getContentAsString()).doesNotContain("Drama").doesNotContainIgnoringCase("hidden");
		assertThat(diff(full, visible).get("differing")).isEmpty();
		// taking TMDB's genres over in normal mode keeps the hidden link
		api.update(normal, visible, body().known("genre", List.of("Crime", "Action")));
		assertThat(jdbc.queryForObject("select count(*) from entry_genre where entry_id = ?", Integer.class, visible))
			.isEqualTo(3);
	}

}
