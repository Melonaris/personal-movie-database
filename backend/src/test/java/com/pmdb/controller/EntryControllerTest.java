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

/** Entry create / get / update / list through the API, in both modes. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class EntryControllerTest {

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

	private boolean hiddenColumn(UUID id) {
		return jdbc.queryForObject("select hidden from entry where id = ?", Boolean.class, id);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// create
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void createsAMovieWithEveryFieldAnswered() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("Heat").known("releaseDate", "1995-12-15")
			.known("runtimeMinutes", 170));
		assertThat(r.getStatus()).isEqualTo(201);
		JsonNode e = read(r);
		assertThat(e.get("title").asString()).isEqualTo("Heat");
		assertThat(e.get("type").asString()).isEqualTo("MOVIE");
		assertThat(e.at("/fieldStates/releaseDate").asString()).isEqualTo("KNOWN");
		assertThat(e.at("/releaseDate").asString()).isEqualTo("1995-12-15");
		assertThat(e.at("/runtimeMinutes").asInt()).isEqualTo(170);
		assertThat(e.at("/fieldStates/description").asString()).isEqualTo("UNKNOWN");
		assertThat(e.at("/status").asString()).isEqualTo("WATCHED");
		assertThat(e.at("/fieldStates/lastWatched").asString()).isEqualTo("MISSING");
		assertThat(e.get("fieldStates").has("seriesStatus")).isFalse();

		UUID id = UUID.fromString(e.get("id").asString());
		JsonNode loaded = read(api.entry(normal, id));
		assertThat(loaded.get("fieldStates")).isEqualTo(e.get("fieldStates"));
		assertThat(loaded.get("releaseDate")).isEqualTo(e.get("releaseDate"));
		assertThat(loaded.has("description")).isFalse();
		assertThat(jdbc.queryForList("select field_key from entry_unknown_field where entry_id = ?", String.class, id))
			.containsExactlyInAnyOrder("originalTitle", "description", "rating");
	}

	@Test
	void createRequiresEveryFieldThatNeedsInput() throws Exception {
		MockHttpServletResponse r = api.create(normal, body().known("type", "MOVIE").known("title", "Heat"));
		assertThat(r.getStatus()).isEqualTo(400);
		JsonNode errors = read(r).get("errors");
		List<String> keys = new ArrayList<>(errors.propertyNames());
		assertThat(keys).containsExactlyInAnyOrder("status", "originalTitle", "releaseDate", "description",
				"runtimeMinutes", "rating");
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void createNeedsTypeAndTitle() throws Exception {
		assertThat(read(api.create(normal, movie("x").without("type"))).at("/errors/type").isMissingNode()).isFalse();
		assertThat(read(api.create(normal, movie("x").known("type", "BOOK"))).at("/errors/type").isMissingNode())
			.isFalse();
		assertThat(read(api.create(normal, movie("x").without("title"))).at("/errors/title").isMissingNode()).isFalse();
		assertThat(read(api.create(normal, movie("x").known("title", "  "))).at("/errors/title").isMissingNode())
			.isFalse();
	}

	@Test
	void createRejectsFieldsOfTheOtherTypeAndInvalidValues() throws Exception {
		MockHttpServletResponse r = api.create(normal, series("Lost").known("runtimeMinutes", 40));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/runtimeMinutes").asString()).contains("does not apply");
		// Bean Validation reports every bound at once
		r = api.create(normal, movie("Heat").known("runtimeMinutes", 0).known("tmdbId", 0));
		assertThat(read(r).get("errors").propertyNames()).containsExactlyInAnyOrder("runtimeMinutes", "tmdbId");
		assertThat(read(r).at("/errors/runtimeMinutes").asString()).isEqualTo("Runtime must be at least 1");
		// a value of the wrong type can't even be read (typed request): reported for its field
		r = api.create(normal, movie("Heat").known("releaseDate", "soon"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").propertyNames()).containsExactly("releaseDate");
		assertThat(read(r).at("/errors/releaseDate").asString()).isEqualTo("Release date must be a date (YYYY-MM-DD)");
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void createsASeries() throws Exception {
		JsonNode e = read(api.create(normal, series("Lost").known("seriesStatus", "ENDED")));
		assertThat(e.at("/seriesStatus").asString()).isEqualTo("ENDED");
		assertThat(e.at("/fieldStates/seasonCount").asString()).isEqualTo("MISSING");
		assertThat(e.get("fieldStates").has("runtimeMinutes")).isFalse();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// hidden flag
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void normalCreateWithHiddenTrueLeavesTheColumnFalse() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie("Heat").with("hidden", true));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(r.getContentAsString()).doesNotContainIgnoringCase("hidden");
		assertThat(hiddenColumn(UUID.fromString(read(r).get("id").asString()))).isFalse();
	}

	@Test
	void normalModeHiddenAsAFieldKeyIsRejectedExactlyLikeANonexistentField() throws Exception {
		// field keys are only named in unknownFields: there "hidden" is reported like any key that doesn't exist
		MockHttpServletResponse hidden = api.create(normal, movie("Heat").unknown("hidden"));
		MockHttpServletResponse nonsense = api.create(normal, movie("Heat").unknown("noSuchField"));
		assertThat(hidden.getStatus()).isEqualTo(400);
		assertThat(hidden.getContentAsString()).isEqualTo(nonsense.getContentAsString().replace("noSuchField", "hidden"));
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void normalModeIgnoresAnyHiddenValueExactlyLikeAnUnknownProperty() throws Exception {
		UUID id = api.createId(normal, movie("Heat"));
		for (Object value : new Object[] { true, "garbage", 42, java.util.Map.of("x", 1) }) {
			MockHttpServletResponse withHidden = api.update(normal, id, body().known("title", "Heat").with("hidden", value));
			MockHttpServletResponse withNonsense = api.update(normal, id,
					body().known("title", "Heat").with("noSuchProperty", value));
			assertThat(withHidden.getStatus()).as("hidden=%s", value).isEqualTo(200).isEqualTo(withNonsense.getStatus());
			assertThat(withHidden.getContentAsString()).doesNotContainIgnoringCase("hidden");
		}
		MockHttpServletResponse created = api.create(normal, movie("Ronin").with("hidden", "garbage"));
		assertThat(created.getStatus()).isEqualTo(201);
		assertThat(hiddenColumn(id)).isFalse();
		// full mode does read it, so a malformed value is an error there
		assertThat(api.update(full, id, body().with("hidden", "garbage")).getStatus()).isEqualTo(400);
	}

	@Test
	void fullModeCanHideAndUnhide() throws Exception {
		MockHttpServletResponse r = api.create(full, movie("Secret").with("hidden", true));
		JsonNode e = read(r);
		assertThat(e.get("hidden").asBoolean()).isTrue();
		UUID id = UUID.fromString(e.get("id").asString());
		assertThat(hiddenColumn(id)).isTrue();

		assertThat(read(api.update(full, id, body().with("hidden", false))).get("hidden").asBoolean()).isFalse();
		assertThat(hiddenColumn(id)).isFalse();
		// through the field too
		assertThat(api.update(full, id, body().known("hidden", true)).getStatus()).isEqualTo(200);
		assertThat(hiddenColumn(id)).isTrue();
		// full-mode responses always carry the hidden property
		assertThat(read(api.create(full, movie("Plain"))).get("hidden").asBoolean()).isFalse();
	}

	@Test
	void aHiddenEntryIsA404InNormalModeExactlyLikeANonexistentOne() throws Exception {
		UUID hidden = api.createId(full, movie("Secret").with("hidden", true));
		MockHttpServletResponse h = api.entry(normal, hidden);
		MockHttpServletResponse none = api.entry(normal, UUID.randomUUID());
		assertThat(h.getStatus()).isEqualTo(404).isEqualTo(none.getStatus());
		assertThat(h.getContentAsString()).isEqualTo(none.getContentAsString()).isEmpty();
		assertThat(h.getHeaderNames()).containsExactlyInAnyOrderElementsOf(none.getHeaderNames());

		MockHttpServletResponse u = api.update(normal, hidden, body().known("title", "Renamed"));
		assertThat(u.getStatus()).isEqualTo(404);
		assertThat(u.getContentAsString()).isEmpty();
		assertThat(jdbc.queryForObject("select title from entry where id = ?", String.class, hidden)).isEqualTo("Secret");

		assertThat(api.entry(full, hidden).getStatus()).isEqualTo(200);
	}

	@Test
	void normalUpdateNeverTouchesTheHiddenColumn() throws Exception {
		UUID id = api.createId(normal, movie("Heat"));
		assertThat(api.update(normal, id, body().known("title", "Heat 2").with("hidden", true)).getStatus())
			.isEqualTo(200);
		assertThat(hiddenColumn(id)).isFalse();
		assertThat(jdbc.queryForObject("select title from entry where id = ?", String.class, id)).isEqualTo("Heat 2");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// update
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void updateSetsMarksUnknownAndClears() throws Exception {
		UUID id = api.createId(normal, movie("Heat"));
		JsonNode e = read(api.update(normal, id, body().known("releaseDate", "1995-12-15").known("description", "")));
		assertThat(e.at("/fieldStates/releaseDate").asString()).isEqualTo("KNOWN");
		// clearing makes it MISSING (an open task), which an update allows
		assertThat(e.at("/fieldStates/description").asString()).isEqualTo("MISSING");
		e = read(api.update(normal, id, body().unknown("releaseDate")));
		assertThat(e.at("/fieldStates/releaseDate").asString()).isEqualTo("UNKNOWN");
		assertThat(jdbc.queryForObject("select release_date from entry where id = ?", Object.class, id)).isNull();
		// fields left out stay as they are
		assertThat(e.at("/status").asString()).isEqualTo("WATCHED");
	}

	@Test
	void updateRejectsATypeChangeAndChangesNothingOnErrors() throws Exception {
		UUID id = api.createId(normal, movie("Heat"));
		MockHttpServletResponse r = api.update(normal, id, body().known("type", "SERIES").known("title", "Changed"));
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).get("errors").propertyNames()).containsExactly("type");
		assertThat(jdbc.queryForObject("select title from entry where id = ?", String.class, id)).isEqualTo("Heat");
	}

	@Test
	void unknownIdsAndBadIdsAreErrorsWithoutDetails() throws Exception {
		assertThat(api.update(normal, UUID.randomUUID(), body().known("title", "x")).getStatus()).isEqualTo(404);
		assertThat(api.get(normal, "/api/entries/not-a-uuid").getStatus()).isEqualTo(400);
	}

	/**
	 * A wrong method or content type is a bare status from the error handler. An empty error message means the
	 * response was not made with {@code sendError}, which a real server would turn into Boot's default error body.
	 */
	@Test
	void aWrongMethodOrContentTypeIsABareStatus() throws Exception {
		UUID id = api.createId(normal, movie("Heat"));
		MockHttpServletResponse put = api.send(normal, org.springframework.http.HttpMethod.PUT, "/api/entries/" + id,
				"{\"title\":\"x\"}");
		assertThat(put.getStatus()).isEqualTo(405);
		assertThat(put.getContentAsString()).isEmpty();
		assertThat(put.getErrorMessage()).isNull();

		MockHttpServletResponse text = mvc
			.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/entries")
				.cookie(normal)
				.contentType(org.springframework.http.MediaType.TEXT_PLAIN)
				.content("title"))
			.andReturn()
			.getResponse();
		assertThat(text.getStatus()).isEqualTo(415);
		assertThat(text.getContentAsString()).isEmpty();
		assertThat(text.getErrorMessage()).isNull();

		MockHttpServletResponse unknownPath = api.get(normal, "/api/nothing-here");
		assertThat(unknownPath.getStatus()).isEqualTo(404);
		assertThat(unknownPath.getContentAsString()).isEmpty();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// list
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void listFiltersAndCountsOnlyVisibleEntries() throws Exception {
		api.createId(normal, movie("B watched"));
		api.createId(normal, series("A watchlist"));
		api.createId(normal, movie("C unknown status").unknown("status"));
		UUID needsInput = api.createId(normal, movie("D needs status"));
		api.update(normal, needsInput, body().missing("status"));
		api.createId(full, movie("E hidden watched").with("hidden", true));
		api.createId(full, series("F hidden watchlist").with("hidden", true));

		JsonNode all = read(api.get(normal, "/api/entries"));
		assertThat(titles(all)).containsExactly("A watchlist", "B watched", "C unknown status", "D needs status");
		assertThat(all.get("total").asLong()).isEqualTo(4);

		assertThat(titles(read(api.get(normal, "/api/entries?filter=WATCHLIST")))).containsExactly("A watchlist");
		JsonNode watched = read(api.get(normal, "/api/entries?filter=WATCHED"));
		assertThat(titles(watched)).containsExactly("B watched");
		assertThat(watched.get("total").asLong()).isEqualTo(1);
		assertThat(titles(read(api.get(normal, "/api/entries?filter=STATUS_NEEDS_INPUT"))))
			.containsExactly("D needs status");
		assertThat(titles(read(api.get(normal, "/api/entries?type=SERIES")))).containsExactly("A watchlist");

		JsonNode fullList = read(api.get(full, "/api/entries"));
		assertThat(fullList.get("total").asLong()).isEqualTo(6);
		assertThat(read(api.get(full, "/api/entries?filter=WATCHED")).get("total").asLong()).isEqualTo(2);
	}

	@Test
	void fullModeHiddenListFilterAcceptsOnlyTrueOrFalse() throws Exception {
		api.createId(full, movie("Visible"));
		api.createId(full, movie("Secret").with("hidden", true));
		assertThat(titles(read(api.get(full, "/api/entries?hidden=true")))).containsExactly("Secret");
		assertThat(titles(read(api.get(full, "/api/entries?hidden=false")))).containsExactly("Visible");
		assertThat(titles(read(api.get(full, "/api/entries")))).containsExactly("Secret", "Visible");
		for (String value : List.of("yes", "", "TRUE1")) {
			MockHttpServletResponse r = api.get(full, "/api/entries?hidden=" + value);
			assertThat(r.getStatus()).as("hidden=%s", value).isEqualTo(400);
			assertThat(read(r).get("errors").propertyNames()).containsExactly("hidden");
			assertThat(read(r).at("/errors/hidden").asString()).isEqualTo("Hidden must be true or false");
		}
	}

	@Test
	void listPagesAndSorts() throws Exception {
		for (String t : List.of("c", "A", "b", "d", "E")) {
			api.createId(normal, movie(t));
		}
		api.createId(full, movie("aa hidden").with("hidden", true));
		JsonNode p0 = read(api.get(normal, "/api/entries?size=2&page=0"));
		JsonNode p2 = read(api.get(normal, "/api/entries?size=2&page=2"));
		assertThat(titles(p0)).containsExactly("A", "b");
		assertThat(titles(p2)).containsExactly("E");
		assertThat(p0.get("total").asLong()).isEqualTo(5);
		assertThat(p0.get("size").asInt()).isEqualTo(2);
		assertThat(titles(read(api.get(normal, "/api/entries?sort=CREATED")))).first().isEqualTo("E");
	}

	@Test
	void releaseDateSortPutsEntriesWithoutADateLast() throws Exception {
		api.createId(normal, movie("No date"));
		api.createId(normal, movie("Old").known("releaseDate", "1990-01-01"));
		api.createId(normal, movie("New").known("releaseDate", "2020-01-01"));
		assertThat(titles(read(api.get(normal, "/api/entries?sort=RELEASE_DATE")))).containsExactly("New", "Old",
				"No date");
	}

	static List<String> titles(JsonNode page) {
		List<String> result = new ArrayList<>();
		page.get("items").forEach(i -> result.add(i.get("title").asString()));
		return result;
	}

}
