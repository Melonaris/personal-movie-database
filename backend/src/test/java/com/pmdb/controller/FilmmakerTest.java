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
import java.util.stream.IntStream;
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
 * Directors and creators end to end (plan.md → Feature 11, step 20): the REFERENCE_LIST fields in {@code /api/fields},
 * setting, replacing, reordering, linking and clearing them, the field rules and the suggestions. The hidden-mode cases
 * are in HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class FilmmakerTest {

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

	private int filmmakers() {
		return jdbc.queryForObject("select count(*) from filmmaker", Integer.class);
	}

	private static List<String> names(JsonNode entry, String property) {
		List<String> result = new ArrayList<>();
		if (entry.has(property)) {
			entry.get(property).forEach(n -> result.add(n.asString()));
		}
		return result;
	}

	private JsonNode field(String key) throws Exception {
		for (JsonNode f : read(api.get(normal, "/api/fields"))) {
			if (f.get("key").asString().equals(key)) {
				return f;
			}
		}
		throw new AssertionError("no field " + key);
	}

	@Test
	void directorAndCreatorAreReferenceListFieldsInTheFieldList() throws Exception {
		for (String[] f : new String[][] { { "director", "Director", "MOVIE" }, { "creator", "Creator", "SERIES" } }) {
			JsonNode field = field(f[0]);
			assertThat(field.get("label").asString()).isEqualTo(f[1]);
			assertThat(field.get("type").asString()).isEqualTo("REFERENCE_LIST");
			assertThat(field.get("widget").asString()).isEqualTo("reference-list");
			assertThat(field.get("appliesTo").asString()).isEqualTo(f[2]);
			assertThat(field.get("operators").toString()).isEqualTo("[\"IN\",\"HAS_VALUE\",\"IS_MISSING\"]");
			assertThat(field.get("sortable").asBoolean()).isFalse();
			assertThat(field.get("readOnly").asBoolean()).isFalse();
			assertThat(field.get("needsInput").asBoolean()).isFalse();
			assertThat(field.get("supportsUnknown").asBoolean()).isFalse();
		}
	}

	@Test
	void directorsAreSetReplacedReorderedAndCleared() throws Exception {
		MockHttpServletResponse r = api.create(normal,
				movie("The Matrix").known("director", List.of(" Lana Wachowski ", "Lilly Wachowski")));
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		JsonNode matrix = read(r);
		assertThat(names(matrix, "directors")).containsExactly("Lana Wachowski", "Lilly Wachowski");
		assertThat(matrix.get("fieldStates").get("director").asString()).isEqualTo("KNOWN");
		assertThat(matrix.get("fieldStates").has("creator")).isFalse();
		assertThat(matrix.has("creators")).isFalse();
		UUID id = UUID.fromString(matrix.get("id").asString());

		// reorder: the list order is the stored order
		r = api.update(normal, id, body().known("director", List.of("Lilly Wachowski", "Lana Wachowski")));
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
		assertThat(names(read(r), "directors")).containsExactly("Lilly Wachowski", "Lana Wachowski");
		assertThat(names(read(api.entry(normal, id)), "directors")).containsExactly("Lilly Wachowski", "Lana Wachowski");

		// replace: a present list replaces the whole list; the old filmmakers are kept
		r = api.update(normal, id, body().known("director", List.of("Someone Else", "Lana Wachowski")));
		assertThat(names(read(r), "directors")).containsExactly("Someone Else", "Lana Wachowski");
		assertThat(filmmakers()).isEqualTo(3);

		// a PATCH without directors leaves them alone
		assertThat(names(read(api.update(normal, id, body().known("title", "The Matrix"))), "directors"))
			.containsExactly("Someone Else", "Lana Wachowski");

		// clear: null and [] both make it MISSING, absent from the response
		r = api.update(normal, id, body().missing("director"));
		assertThat(read(r).has("directors")).isFalse();
		assertThat(read(r).get("fieldStates").get("director").asString()).isEqualTo("MISSING");
		api.update(normal, id, body().known("director", List.of("Lana Wachowski")));
		r = api.update(normal, id, body().known("director", List.of()));
		assertThat(read(r).has("directors")).isFalse();
		assertThat(filmmakers()).as("filmmakers no entry uses any more are kept").isEqualTo(3);
		assertThat(jdbc.queryForObject("select count(*) from entry_director", Integer.class)).isZero();
	}

	@Test
	void namesLinkIgnoringCaseAndOneFilmmakerServesBothLists() throws Exception {
		api.create(normal, movie("Some film").known("director", List.of("David Benioff")));
		JsonNode got = read(api.create(normal, series("Game of Thrones").known("creator",
				List.of("DAVID BENIOFF", "D.B. Weiss", "david benioff"))));
		assertThat(names(got, "creators")).as("the existing spelling; a repeated name counts once")
			.containsExactly("David Benioff", "D.B. Weiss");
		assertThat(got.get("fieldStates").get("creator").asString()).isEqualTo("KNOWN");
		assertThat(got.has("directors")).isFalse();
		assertThat(filmmakers()).isEqualTo(2);
		// the list and the search responses carry them too
		assertThat(names(read(api.get(normal, "/api/entries?type=SERIES")).get("items").get(0), "creators"))
			.containsExactly("David Benioff", "D.B. Weiss");
		assertThat(names(read(api.entry(full, UUID.fromString(got.get("id").asString()))), "creators"))
			.containsExactly("David Benioff", "D.B. Weiss");
	}

	@Test
	void anEntryWithoutDirectorsHasNoTaskForIt() throws Exception {
		api.create(normal, movie("No director"));
		api.create(normal, series("No creator"));
		assertThat(read(api.get(normal, "/api/tasks")).toString()).doesNotContain("director").doesNotContain("creator");
	}

	@Test
	void badValuesAreRejectedBeforeAnythingIsWritten() throws Exception {
		assertError(api.create(normal, movie("Unknown").unknown("director")), "director",
				"Director can't be unknown; leave it empty instead");
		assertError(api.create(normal, movie("Blank").known("director", List.of("A", " "))), "director",
				"Director must be a list of names");
		assertError(api.create(normal, movie("Too long").known("director", List.of("x".repeat(301)))), "director",
				"Director names must be at most 300 characters");
		List<String> many = IntStream.rangeClosed(1, 21).mapToObj(i -> "Name " + i).toList();
		assertError(api.create(normal, movie("Too many").known("director", many)), "director",
				"Director must have at most 20 names");
		// the other type: like any field that doesn't apply
		assertError(api.create(normal, movie("Wrong type").known("creator", List.of("A"))), "creator",
				"Creator does not apply to MOVIE");
		assertError(api.create(normal, series("Wrong type").known("director", List.of("A"))), "director",
				"Director does not apply to SERIES");
		assertError(api.create(normal, series("Wrong type").with("tmdbDirectorIds", List.of(9339))), "director",
				"Director does not apply to SERIES");
		assertError(api.create(normal, movie("Both").known("director", List.of("A")).with("tmdbDirectorIds", List.of(9339))
			.known("tmdbId", 603)), "director", "send either directors or tmdbDirectorIds");
		// review 20.10 finding 2: the lists are bounded before anything is read from them
		List<String> huge = IntStream.rangeClosed(1, 201).mapToObj(i -> "N" + i).toList();
		assertError(api.create(normal, movie("Huge").known("director", huge)), "director",
				"Director must have at most 200 items");
		assertError(api.create(normal, series("Huge").with("tmdbCreatorIds", IntStream.rangeClosed(1, 201).boxed().toList())),
				"tmdbCreatorIds", "must have at most 200 items");
		assertThat(filmmakers()).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();

		// exactly 300 characters and 20 names (a repeated one counted once) are fine
		List<String> twenty = new ArrayList<>(many.subList(0, 20));
		twenty.add("NAME 1");
		MockHttpServletResponse r = api.create(normal, movie("Long").known("director", twenty));
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(201);
		assertThat(names(read(r), "directors")).hasSize(20);
		assertThat(api.create(normal, series("Long").known("creator", List.of("y".repeat(300)))).getStatus())
			.isEqualTo(201);
	}

	private static void assertError(MockHttpServletResponse r, String key, String message) throws Exception {
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(400);
		assertThat(read(r).get("errors").get(key).asString()).isEqualTo(message);
	}

	@Test
	void suggestionsListDirectorsAndCreatorsByNameContainingTheQuery() throws Exception {
		api.create(normal, movie("A").known("director", List.of("Kathryn Bigelow", "james cameron")));
		api.create(normal, series("B").known("creator", List.of("Vince Gilligan", "Kathryn Bigelow")));
		assertThat(read(api.get(normal, "/api/filmmakers")).findValuesAsString("name")).containsExactly("james cameron",
				"Kathryn Bigelow", "Vince Gilligan");
		assertThat(read(api.get(normal, "/api/filmmakers?q=GIL")).findValuesAsString("name"))
			.containsExactly("Vince Gilligan");
		assertThat(read(api.get(normal, "/api/filmmakers?limit=1")).findValuesAsString("name"))
			.containsExactly("james cameron");
		assertThat(read(api.get(normal, "/api/filmmakers?q=vince")).get(0).has("tmdbPersonId")).isFalse();
		assertThat(read(api.get(full, "/api/filmmakers")).get(0).has("hidden")).as("one shape for both modes").isFalse();
	}

	@Test
	void anUnusedFilmmakerIsOnlySuggestedInFullMode() throws Exception {
		UUID id = api.createId(normal, movie("A").known("director", List.of("Kathryn Bigelow")));
		api.update(normal, id, body().missing("director"));
		assertThat(read(api.get(normal, "/api/filmmakers"))).isEmpty();
		assertThat(read(api.get(full, "/api/filmmakers")).findValuesAsString("name")).containsExactly("Kathryn Bigelow");
		assertThat(names(read(api.update(normal, id, body().known("director", List.of("KATHRYN BIGELOW")))),
				"directors"))
			.containsExactly("Kathryn Bigelow");
		assertThat(filmmakers()).isEqualTo(1);
	}

	private List<String> search(String json) throws Exception {
		MockHttpServletResponse r = api.send(normal, org.springframework.http.HttpMethod.POST, "/api/entries/search",
				json);
		assertThat(r.getStatus()).as(json + ": " + r.getContentAsString()).isEqualTo(200);
		List<String> titles = new ArrayList<>();
		read(r).get("items").forEach(e -> titles.add(e.get("title").asString()));
		return titles;
	}

	private static String cond(String field, String cmp, String value) {
		return "{\"filter\":{\"field\":\"" + field + "\",\"cmp\":\"" + cmp + "\""
				+ (value == null ? "" : ",\"value\":" + value) + "}}";
	}

	@Test
	void theSearchFindsEntriesByDirectorOrCreatorIgnoringCase() throws Exception {
		api.create(normal, movie("The Matrix").known("director", List.of("Lana Wachowski", "Lilly Wachowski")));
		api.create(normal, movie("Bound").known("director", List.of("lilly wachowski")));
		api.create(normal, movie("Heat").known("director", List.of("Michael Mann")));
		api.create(normal, movie("No director"));
		api.create(normal, series("Sense8").known("creator", List.of("Lana Wachowski", "J. Michael Straczynski")));
		api.create(normal, series("No creator"));

		assertThat(search(cond("director", "IN", "[\"LILLY WACHOWSKI\"]"))).containsExactly("Bound", "The Matrix");
		assertThat(search(cond("director", "IN", "[\"michael mann\",\"nobody\"]"))).containsExactly("Heat");
		assertThat(search(cond("director", "IN", "[\"Lana Wachowski\",\"Lilly Wachowski\"]")))
			.as("one row per entry").containsExactly("Bound", "The Matrix");
		assertThat(search(cond("director", "HAS_VALUE", null))).as("movies only").containsExactly("Bound", "Heat",
				"The Matrix");
		assertThat(search(cond("director", "IS_MISSING", null))).as("never a series").containsExactly("No director");
		assertThat(search(cond("creator", "IN", "[\"lana wachowski\"]"))).containsExactly("Sense8");
		assertThat(search(cond("creator", "HAS_VALUE", null))).containsExactly("Sense8");
		assertThat(search(cond("creator", "IS_MISSING", null))).containsExactly("No creator");
		assertThat(search(cond("director", "IN", "[\"nobody\"]"))).isEmpty();

		// only IN, HAS_VALUE and IS_MISSING; not sortable
		for (String bad : List.of(cond("director", "EQ", "\"Michael Mann\""), cond("creator", "CONTAINS", "\"x\""),
				"{\"sort\":[{\"field\":\"director\",\"dir\":\"ASC\"}]}")) {
			assertThat(api.send(normal, org.springframework.http.HttpMethod.POST, "/api/entries/search", bad).getStatus())
				.as(bad).isEqualTo(400);
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// TMDB (Heat 949: Michael Mann 638; The Last of Us 100088: Neil Druckmann 1295692, Craig Mazin 35796)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void thePreviewCarriesDirectorsForMoviesAndCreatorsForSeriesInBothModes() throws Exception {
		for (Cookie session : List.of(normal, full)) {
			JsonNode heat = read(api.get(session, "/api/tmdb/preview?type=MOVIE&tmdbId=949"));
			assertThat(heat.get("directors").toString()).isEqualTo("[{\"tmdbPersonId\":638,\"name\":\"Michael Mann\"}]");
			assertThat(heat.has("creators")).isFalse();
			JsonNode show = read(api.get(session, "/api/tmdb/preview?type=SERIES&tmdbId=100088"));
			assertThat(show.get("creators").toString()).isEqualTo("[{\"tmdbPersonId\":1295692,\"name\":\"Neil Druckmann\"},"
					+ "{\"tmdbPersonId\":35796,\"name\":\"Craig Mazin\"}]");
			assertThat(show.has("directors")).isFalse();
		}
		assertThat(read(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=550000")).get("directors").toString())
			.as("no crew").isEqualTo("[]");
	}

	@Test
	void tmdbPeopleAreTakenOverByTheirPersonIdInTheOrderSent() throws Exception {
		JsonNode show = api.createFromPreview(normal, "SERIES", 100088, java.util.Map.of());
		assertThat(names(show, "creators")).containsExactly("Neil Druckmann", "Craig Mazin");
		assertThat(jdbc.queryForList("select tmdb_person_id from filmmaker order by name", Integer.class))
			.containsExactly(35796, 1295692);
		// only one ticked, and the order as sent
		JsonNode one = api.createFromPreview(normal, "SERIES", 100088,
				java.util.Map.of("tmdbCreatorIds", List.of(35796)));
		assertThat(names(one, "creators")).containsExactly("Craig Mazin");
		UUID id = UUID.fromString(one.get("id").asString());
		assertThat(names(read(api.update(normal, id, body().with("tmdbCreatorIds", List.of(35796, 1295692, 35796)))),
				"creators"))
			.containsExactly("Craig Mazin", "Neil Druckmann");
		// none ticked: MISSING
		JsonNode none = api.createFromPreview(normal, "SERIES", 100088, java.util.Map.of("tmdbCreatorIds", List.of()));
		assertThat(none.has("creators")).isFalse();
		assertThat(none.get("fieldStates").get("creator").asString()).isEqualTo("MISSING");
		assertThat(filmmakers()).isEqualTo(2);
	}

	@Test
	void aTmdbPersonLinksAHandTypedNameAndGivesItTheTmdbId() throws Exception {
		api.create(normal, series("Typed").known("creator", List.of("craig mazin")));
		JsonNode show = api.createFromPreview(normal, "SERIES", 100088, java.util.Map.of());
		assertThat(names(show, "creators")).as("the existing spelling").containsExactly("Neil Druckmann", "craig mazin");
		assertThat(jdbc.queryForObject("select tmdb_person_id from filmmaker where name = 'craig mazin'", Integer.class))
			.isEqualTo(35796);
		assertThat(filmmakers()).isEqualTo(2);
	}

	/**
	 * Review 20.10 finding 1 (residual risk 6, plan.md → Feature 3): a TMDB person linked by name to a hand-typed
	 * filmmaker only a hidden entry names fills in its TMDB id, so normal mode then sees it exactly like a filmmaker the
	 * link created (skipping the fill-in would leave it without one, a difference normal mode could see).
	 */
	@Test
	void residualRisk6ATmdbPersonFillsTheTmdbIdOfANameOnlyAHiddenEntryUsesLikeANewOne() throws Exception {
		api.create(full, series("zzsecret show").with("hidden", true).known("creator", List.of("Craig Mazin")));
		JsonNode show = api.createFromPreview(normal, "SERIES", 100088, java.util.Map.of());
		assertThat(names(show, "creators")).containsExactly("Neil Druckmann", "Craig Mazin");
		JsonNode suggested = read(api.get(normal, "/api/filmmakers?q=mazin"));
		assertThat(suggested.get(0).get("tmdbPersonId").asInt()).as("like a new one").isEqualTo(35796);
		assertThat(filmmakers()).isEqualTo(2);
	}

	@Test
	void tmdbIdsNeedATmdbTitleThatHasThem() throws Exception {
		assertError(api.create(normal, movie("No TMDB id").with("tmdbDirectorIds", List.of(638))), "tmdbDirectorIds",
				"needs the entry's TMDB id");
		assertError(api.create(normal, movie("Wrong").known("tmdbId", 949).with("tmdbDirectorIds", List.of(638, 240))),
				"tmdbDirectorIds", "is not a director of this title on TMDB");
		assertError(api.create(normal, series("Wrong").known("tmdbId", 100088).with("tmdbCreatorIds", List.of(638))),
				"tmdbCreatorIds", "is not a creator of this title on TMDB");
		MockHttpServletResponse r = api.create(normal, movie("Zero").known("tmdbId", 949)
			.with("tmdbDirectorIds", List.of(0)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("tmdbDirectorIds").asString()).contains("must only contain TMDB person ids");
		r = api.create(normal, movie("Unknown title").known("tmdbId", 999999)
			.with("tmdbDirectorIds", List.of(638)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("tmdbId")).isTrue();
		// in normal mode an adult title doesn't exist, exactly like an unknown one
		r = api.create(normal, movie("Adult").known("tmdbId", 990100).with("tmdbDirectorIds", List.of(638)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("tmdbId")).isTrue();
		// an update checks against the TMDB id the entry has after it
		UUID id = api.createId(normal, movie("Heat").known("tmdbId", 949));
		assertError(api.update(normal, id, body().known("tmdbId", 935).with("tmdbDirectorIds", List.of(638))),
				"tmdbDirectorIds", "is not a director of this title on TMDB");
		assertThat(names(read(api.update(normal, id, body().with("tmdbDirectorIds", List.of(638)))), "directors"))
			.containsExactly("Michael Mann");
		assertThat(filmmakers()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(1);
	}

	@Test
	void deletingAnEntryForGoodKeepsItsFilmmakers() throws Exception {
		UUID id = api.createId(normal, movie("A").known("director", List.of("Kathryn Bigelow")));
		assertThat(api.delete(normal, "/api/entries/" + id).getStatus()).isEqualTo(204);
		assertThat(read(api.get(normal, "/api/filmmakers"))).as("only a trashed entry names it").isEmpty();
		assertThat(api.delete(normal, "/api/trash/" + id).getStatus()).isEqualTo(204);
		assertThat(filmmakers()).isEqualTo(1);
	}

}
