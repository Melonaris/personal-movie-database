package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.model.SessionContext;
import com.pmdb.repository.ComposerRepository;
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
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * The composer end to end (plan.md → Feature 6, step 15): the REFERENCE field in {@code /api/fields}, setting, linking
 * and clearing it on an entry, the suggestions, the search and sort, and TMDB's composers. The hidden-mode cases are in
 * HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class ComposerTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	ComposerRepository composerRepository;

	@Autowired
	TransactionTemplate tx;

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

	private int composers() {
		return jdbc.queryForObject("select count(*) from composer", Integer.class);
	}

	@Test
	void theComposerIsAReferenceFieldInTheFieldList() throws Exception {
		JsonNode composer = null;
		for (JsonNode f : read(api.get(normal, "/api/fields"))) {
			if (f.get("key").asString().equals("composer")) {
				composer = f;
			}
		}
		assertThat(composer).isNotNull();
		assertThat(composer.get("type").asString()).isEqualTo("REFERENCE");
		assertThat(composer.get("widget").asString()).isEqualTo("reference");
		assertThat(composer.get("appliesTo").asString()).isEqualTo("ALL");
		assertThat(composer.get("needsInput").asBoolean()).isFalse();
		assertThat(composer.get("sortable").asBoolean()).isTrue();
		assertThat(composer.get("readOnly").asBoolean()).isFalse();
		assertThat(composer.get("supportsUnknown").asBoolean()).isFalse();
		assertThat(composer.get("operators").toString()).isEqualTo("[\"EQ\",\"NEQ\",\"IN\",\"HAS_VALUE\",\"IS_MISSING\"]");
	}

	@Test
	void aComposerIsSetLinkedIgnoringCaseChangedAndCleared() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("Heat").known("composer", "  Elliot Goldenthal "));
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode heat = read(r);
		assertThat(heat.get("composer").asString()).isEqualTo("Elliot Goldenthal");
		assertThat(heat.get("fieldStates").get("composer").asString()).isEqualTo("KNOWN");
		UUID heatId = UUID.fromString(heat.get("id").asString());

		// another entry with the same name in other case links the one composer row, with its spelling
		JsonNode other = read(api.create(normal, series("Other").known("composer", "ELLIOT GOLDENTHAL")));
		assertThat(other.get("composer").asString()).isEqualTo("Elliot Goldenthal");
		assertThat(composers()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(distinct composer_id) from entry", Integer.class)).isEqualTo(1);

		// change: a new name creates a composer, the old one is kept
		r = api.update(normal, heatId, body().known("composer", "Hans Zimmer"));
		assertThat(read(r).get("composer").asString()).isEqualTo("Hans Zimmer");
		assertThat(composers()).isEqualTo(2);

		// a PATCH without composer leaves it alone
		assertThat(read(api.update(normal, heatId, body().known("title", "Heat"))).get("composer").asString())
			.isEqualTo("Hans Zimmer");

		// clear: null and blank both make it MISSING; the composer row stays
		r = api.update(normal, heatId, body().missing("composer"));
		assertThat(read(r).has("composer")).isFalse();
		assertThat(read(r).get("fieldStates").get("composer").asString()).isEqualTo("MISSING");
		api.update(normal, heatId, body().known("composer", "Hans Zimmer"));
		r = api.update(normal, heatId, body().known("composer", "   "));
		assertThat(read(r).has("composer")).isFalse();
		assertThat(composers()).as("a composer no entry uses any more is kept").isEqualTo(2);

		// the list and the detail carry it too
		assertThat(read(api.entry(normal, UUID.fromString(other.get("id").asString()))).get("composer").asString())
			.isEqualTo("Elliot Goldenthal");
		assertThat(read(api.get(normal, "/api/entries?type=SERIES")).get("items").get(0).get("composer").asString())
			.isEqualTo("Elliot Goldenthal");
	}

	@Test
	void anEntryWithoutComposerHasNoTaskForIt() throws Exception {
		UUID id = api.createId(normal, movie("No composer"));
		JsonNode entry = read(api.entry(normal, id));
		assertThat(entry.get("fieldStates").get("composer").asString()).isEqualTo("MISSING");
		assertThat(read(api.get(normal, "/api/tasks")).toString()).doesNotContain("composer");
	}

	@Test
	void badComposerValuesAreRejectedBeforeAnythingIsWritten() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("Unknown").unknown("composer"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("composer")).isTrue();

		r = api.create(normal, movie("Too long").known("composer", "x".repeat(301)));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("composer").asString()).contains("300");

		r = api.create(normal, movie("Both").known("composer", "A").with("tmdbComposerId", 5581).known("tmdbId", 949));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("composer").asString()).isEqualTo("send either composer or tmdbComposerId");

		r = api.create(normal, movie("Zero").with("tmdbComposerId", 0));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(composers()).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();

		// exactly 300 characters is fine
		assertThat(api.create(normal, movie("Long").known("composer", "y".repeat(300))).getStatus()).isEqualTo(201);
	}

	@Test
	void suggestionsListComposersByNameContainingTheQuery() throws Exception {
		api.create(normal, movie("A").known("composer", "Howard Shore"));
		api.create(normal, movie("B").known("composer", "hans zimmer"));
		api.create(normal, movie("C").known("composer", "Randy Newman"));
		assertThat(read(api.get(normal, "/api/composers")).findValuesAsString("name")).containsExactly("hans zimmer",
				"Howard Shore", "Randy Newman");
		assertThat(read(api.get(normal, "/api/composers?q=HO")).findValuesAsString("name")).containsExactly("Howard Shore");
		assertThat(read(api.get(normal, "/api/composers?limit=1")).findValuesAsString("name")).containsExactly("hans zimmer");
		assertThat(read(api.get(normal, "/api/composers?q=zimmer")).get(0).has("tmdbPersonId")).isFalse();
		assertThat(read(api.get(full, "/api/composers")).get(0).has("hidden")).as("one shape for both modes").isFalse();
	}

	private List<String> search(String json) throws Exception {
		MockHttpServletResponse r = api.send(normal, org.springframework.http.HttpMethod.POST, "/api/entries/search",
				json);
		assertThat(r.getStatus()).as(json + ": " + r.getContentAsString()).isEqualTo(200);
		List<String> titles = new java.util.ArrayList<>();
		read(r).get("items").forEach(e -> titles.add(e.get("title").asString()));
		return titles;
	}

	private static String cond(String cmp, String value) {
		return "{\"filter\":{\"field\":\"composer\",\"cmp\":\"" + cmp + "\"" + (value == null ? "" : ",\"value\":" + value)
				+ "}}";
	}

	@Test
	void theSearchFindsEntriesByComposerIgnoringCaseAndSortsByIt() throws Exception {
		api.create(normal, movie("Heat").known("composer", "Elliot Goldenthal"));
		api.create(normal, movie("Alien 3").known("composer", "elliot goldenthal"));
		api.create(normal, series("The Last of Us").known("composer", "Gustavo Santaolalla"));
		api.create(normal, movie("Silent"));

		assertThat(search(cond("EQ", "\"ELLIOT GOLDENTHAL\""))).containsExactly("Alien 3", "Heat");
		assertThat(search(cond("IN", "[\"gustavo santaolalla\",\"nobody\"]"))).containsExactly("The Last of Us");
		assertThat(search(cond("NEQ", "\"Elliot Goldenthal\""))).as("NEQ includes entries without a composer")
			.containsExactly("Silent", "The Last of Us");
		assertThat(search(cond("HAS_VALUE", null))).containsExactly("Alien 3", "Heat", "The Last of Us");
		assertThat(search(cond("IS_MISSING", null))).containsExactly("Silent");
		assertThat(search(cond("EQ", "\"nobody\""))).isEmpty();

		// sorted by composer name ignoring case, entries without one last (both directions), then by title
		assertThat(search("{\"sort\":[{\"field\":\"composer\",\"dir\":\"ASC\"}]}")).containsExactly("Alien 3", "Heat",
				"The Last of Us", "Silent");
		assertThat(search("{\"sort\":[{\"field\":\"composer\",\"dir\":\"DESC\"}]}")).containsExactly("The Last of Us",
				"Alien 3", "Heat", "Silent");

		// a bad value is a 400 like for any text
		MockHttpServletResponse bad = api.send(normal, org.springframework.http.HttpMethod.POST, "/api/entries/search",
				cond("CONTAINS", "\"x\""));
		assertThat(bad.getStatus()).isEqualTo(400);
	}

	@Test
	void anUnusedComposerIsOnlySuggestedInFullMode() throws Exception {
		UUID id = api.createId(normal, movie("A").known("composer", "Howard Shore"));
		api.update(normal, id, body().missing("composer"));
		assertThat(read(api.get(normal, "/api/composers"))).isEmpty();
		assertThat(read(api.get(full, "/api/composers")).findValuesAsString("name")).containsExactly("Howard Shore");
		// typing its name again links it
		assertThat(read(api.update(normal, id, body().known("composer", "howard shore"))).get("composer").asString())
			.isEqualTo("Howard Shore");
		assertThat(composers()).isEqualTo(1);
		assertThat(List.of(read(api.get(normal, "/api/composers")).get(0).get("name").asString()))
			.containsExactly("Howard Shore");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// TMDB (Heat 949: Elliot Goldenthal 5581; The Last of Us 100088: Gustavo Santaolalla 278 and David Fleming 1639821)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void thePreviewOffersTmdbsComposersAndOneIsTakenOverByItsPersonId() throws Exception {
		JsonNode preview = read(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=100088"));
		assertThat(preview.get("composers").toString()).isEqualTo(
				"[{\"tmdbPersonId\":278,\"name\":\"Gustavo Santaolalla\"},{\"tmdbPersonId\":1639821,\"name\":\"David Fleming\"}]");
		assertThat(read(api.get(full, "/api/tmdb/preview?type=SERIES&tmdbId=100088")).get("composers").size())
			.isEqualTo(2);

		// the user picks the second one
		JsonNode created = api.createFromPreview(normal, "SERIES", 100088, java.util.Map.of("tmdbComposerId", 1639821));
		assertThat(created.get("composer").asString()).isEqualTo("David Fleming");
		assertThat(jdbc.queryForObject("select tmdb_person_id from composer", Integer.class)).isEqualTo(1639821);

		// a second entry with the same TMDB composer links the same row
		api.createFromPreview(normal, "MOVIE", 949, java.util.Map.of("tmdbComposerId", 5581));
		JsonNode again = api.createFromPreview(normal, "SERIES", 100088, java.util.Map.of("tmdbComposerId", 1639821));
		assertThat(again.get("composer").asString()).isEqualTo("David Fleming");
		assertThat(composers()).isEqualTo(2);
	}

	@Test
	void aTmdbComposerLinksAHandTypedComposerOfTheSameNameAndGivesItTheTmdbId() throws Exception {
		api.create(normal, movie("Typed").known("composer", "elliot goldenthal"));
		JsonNode heat = api.createFromPreview(normal, "MOVIE", 949, java.util.Map.of("tmdbComposerId", 5581));
		assertThat(heat.get("composer").asString()).as("the existing spelling").isEqualTo("elliot goldenthal");
		assertThat(composers()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select tmdb_person_id from composer", Integer.class)).isEqualTo(5581);
	}

	@Test
	void aTmdbComposerNeedsATmdbTitleThatHasIt() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("No TMDB id").with("tmdbComposerId", 5581));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("tmdbComposerId").asString()).isEqualTo("needs the entry's TMDB id");

		r = api.create(normal, movie("Wrong").known("tmdbId", 949).with("tmdbComposerId", 278));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").get("tmdbComposerId").asString())
			.isEqualTo("is not a composer of this title on TMDB");

		r = api.create(normal, movie("Unknown title").known("tmdbId", 999999).with("tmdbComposerId", 5581));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("tmdbId")).isTrue();

		// in normal mode an adult title doesn't exist, exactly like an unknown one
		r = api.create(normal, movie("Adult").known("tmdbId", 990100).with("tmdbComposerId", 5581));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").has("tmdbId")).isTrue();
		assertThat(composers()).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void theComparisonScreenOffersTmdbsComposerWhenTheEntrysIsNoneOfThem() throws Exception {
		UUID id = api.createId(normal, movie("Heat").known("tmdbId", 949));
		JsonNode diff = read(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("differing").toString()).contains("\"composer\"");
		assertThat(diff.get("tmdb").get("composers").toString())
			.isEqualTo("[{\"tmdbPersonId\":5581,\"name\":\"Elliot Goldenthal\"}]");
		assertThat(diff.get("current").get("composers").toString()).isEqualTo("[]");

		// a hand-typed composer of the same name (no TMDB id) is the same composer: no difference
		api.update(normal, id, body().known("composer", "ELLIOT GOLDENTHAL"));
		diff = read(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("differing").toString()).doesNotContain("composer");
		assertThat(diff.get("tmdb").has("composers")).isFalse();

		// another composer differs; taking TMDB's over goes through the normal update
		api.update(normal, id, body().known("composer", "Hans Zimmer"));
		diff = read(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("current").get("composers").toString()).isEqualTo("[{\"name\":\"Hans Zimmer\"}]");
		JsonNode taken = read(api.update(normal, id, body().with("tmdbComposerId", 5581)));
		// the composer typed earlier is linked by name and kept its spelling (now with TMDB's person id)
		assertThat(taken.get("composer").asString()).isEqualTo("ELLIOT GOLDENTHAL");
		diff = read(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("differing").toString()).doesNotContain("composer");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Step 15 review
	// -----------------------------------------------------------------------------------------------------------------

	/** Review finding 2: names are lowered by the database on both sides, like the unique index. */
	@Test
	void namesWithNonAsciiCharactersLinkIgnoringCaseLikeTheUniqueIndex() throws Exception {
		for (String[] pair : new String[][] { { "İstanbul Ensemble", "İSTANBUL ENSEMBLE" }, { "Ärger Quartett", "ÄRGER QUARTETT" },
				{ "Ólafur Arnalds", "ólafur arnalds" } }) {
			assertThat(api.create(normal, movie(pair[0]).known("composer", pair[0])).getStatus()).isEqualTo(201);
			MockHttpServletResponse r = api.create(normal, movie(pair[1]).known("composer", pair[1]));
			assertThat(r.getStatus()).as(pair[1] + ": " + r.getContentAsString()).isEqualTo(201);
			assertThat(read(r).get("composer").asString()).isEqualTo(pair[0]);
		}
		assertThat(composers()).isEqualTo(3);
	}

	/**
	 * Review finding 3: creating a composer that another save created in the meantime (the same name in any case, or the
	 * same TMDB person id) is no unique violation; the one row stays.
	 */
	@Test
	void creatingAComposerThatExistsAlreadyIsNoUniqueViolation() throws Exception {
		api.create(normal, movie("A").known("composer", "Howard Shore"));
		tx.executeWithoutResult(s -> {
			composerRepository.createIfAbsent(SessionContext.NORMAL, "HOWARD SHORE", null);
			composerRepository.createIfAbsent(SessionContext.NORMAL, "Howard Shore", 117);
		});
		jdbc.update("update composer set tmdb_person_id = 117");
		tx.executeWithoutResult(s -> composerRepository.createIfAbsent(SessionContext.NORMAL, "Someone else", 117));
		assertThat(jdbc.queryForList("select name || ':' || tmdb_person_id from composer", String.class))
			.containsExactly("Howard Shore:117");
		// and a new one is created
		tx.executeWithoutResult(s -> composerRepository.createIfAbsent(SessionContext.NORMAL, "New One", null));
		assertThat(composers()).isEqualTo(2);
	}

	/**
	 * Review finding 1: residual risk 6 through TMDB. A TMDB composer whose TMDB person id a composer only a hidden entry
	 * names has is linked to that row, and the entry shows its spelling; never a second row, never an error.
	 */
	@Test
	void residualRisk6ATmdbComposerOnlyAHiddenEntryNamesKeepsItsSpelling() throws Exception {
		UUID hidden = api.createId(full, movie("zzsecret movie").with("hidden", true));
		jdbc.update("insert into composer (id, name, tmdb_person_id) values (?, 'zzsecret goldenthal', 5581)",
				UUID.randomUUID());
		jdbc.update("update entry set composer_id = (select id from composer) where id = ?", hidden);
		assertThat(read(api.get(normal, "/api/composers"))).as("not offered").isEmpty();
		JsonNode heat = api.createFromPreview(normal, "MOVIE", 949, java.util.Map.of("tmdbComposerId", 5581));
		assertThat(heat.get("composer").asString()).isEqualTo("zzsecret goldenthal");
		assertThat(composers()).isEqualTo(1);
	}

	@Test
	void tmdbWithoutAComposerIsNeverADifference() throws Exception {
		// edge movie 550000 has no crew at all
		UUID id = api.createId(normal, movie("Own composer").known("tmdbId", 550000).known("composer", "Someone"));
		JsonNode diff = read(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("differing").toString()).doesNotContain("composer");
		assertThat(read(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=550000")).get("composers").toString())
			.isEqualTo("[]");
	}

}
