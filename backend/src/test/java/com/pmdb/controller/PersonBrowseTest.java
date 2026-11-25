package com.pmdb.controller;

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
 * The Actors page's endpoint end to end (step 22, plan.md → Feature 13): {@code GET /api/people/browse} with its sorts,
 * the name filter, No picture yet, paging, the entry count and the newest entry, and the full-mode extras
 * ({@code hasHiddenEntries}, {@code hidden=true}). The normal-mode leak cases are in HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class PersonBrowseTest {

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

	private UUID person(String name, String pictureUrl, boolean isHidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into person (id, name, picture_url, hidden) values (?, ?, ?, ?)", id, name, pictureUrl,
				isHidden);
		return id;
	}

	private UUID person(String name) {
		return person(name, null, false);
	}

	private void role(UUID entry, UUID person, String character) {
		jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name) values (?, ?, ?, ?)",
				UUID.randomUUID(), entry, person, character);
	}

	private UUID entry(String title, String releaseDate) throws Exception {
		return api.createId(normal,
				releaseDate == null ? movie(title) : movie(title).known("releaseDate", releaseDate));
	}

	private JsonNode browse(Cookie session, String query) throws Exception {
		return ok(api.get(session, "/api/people/browse" + (query.isEmpty() ? "" : "?" + query)));
	}

	private static List<String> names(JsonNode page) {
		List<String> names = new ArrayList<>();
		page.get("items").forEach(i -> names.add(i.at("/person/name").asString()));
		return names;
	}

	private static List<String> ids(JsonNode page) {
		List<String> ids = new ArrayList<>();
		page.get("items").forEach(i -> ids.add(i.at("/person/id").asString()));
		return ids;
	}

	private static JsonNode item(JsonNode page, UUID person) {
		for (JsonNode i : page.get("items")) {
			if (i.at("/person/id").asString().equals(person.toString())) {
				return i;
			}
		}
		throw new AssertionError("no item for " + person + " in " + page);
	}

	@Test
	void sortsByNameIgnoringCaseByTheNameAsWrittenThenId() throws Exception {
		UUID movie = entry("Heat", null);
		UUID bob = person("bob Zed");
		UUID alice1 = person("Alice");
		UUID alice2 = person("alice");
		UUID zoe = person("Zoe Adams");
		for (UUID p : List.of(bob, alice1, alice2, zoe)) {
			role(movie, p, null);
		}
		List<String> alices = new ArrayList<>(List.of(alice1.toString(), alice2.toString()));
		alices.sort(null);

		JsonNode page = browse(normal, "");
		assertThat(ids(page)).containsExactly(alices.get(0), alices.get(1), bob.toString(), zoe.toString());
		assertThat(browse(normal, "sort=name")).isEqualTo(page);
		assertThat(page.get("total").asInt()).isEqualTo(4);
		assertThat(page.get("page").asInt()).isZero();
		assertThat(page.get("size").asInt()).isEqualTo(25);
	}

	@Test
	void sortsByMostEntriesThenNameThenId() throws Exception {
		UUID heat = entry("Heat", null);
		UUID ronin = entry("Ronin", null);
		UUID casino = entry("Casino", null);
		UUID one = person("Bea");
		UUID three = person("Cid");
		UUID twoA = person("Amy");
		UUID twoB = person("amy");
		role(heat, one, null);
		for (UUID e : List.of(heat, ronin, casino)) {
			role(e, three, null);
		}
		for (UUID p : List.of(twoA, twoB)) {
			role(heat, p, null);
			role(ronin, p, null);
		}
		List<String> amys = new ArrayList<>(List.of(twoA.toString(), twoB.toString()));
		amys.sort(null);

		JsonNode page = browse(normal, "sort=entries");
		assertThat(ids(page)).containsExactly(three.toString(), amys.get(0), amys.get(1), one.toString());
		assertThat(item(page, three).get("entryCount").asInt()).isEqualTo(3);
		assertThat(item(page, one).get("entryCount").asInt()).isEqualTo(1);
	}

	@Test
	void anUnknownSortIsA400() throws Exception {
		MockHttpServletResponse r = api.get(normal, "/api/people/browse?sort=newest");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/sort").asString()).isEqualTo("must be name or entries");
		assertThat(api.get(normal, "/api/people/browse?sort=ENTRIES").getStatus()).isEqualTo(200);
	}

	@Test
	void theNameFilterIgnoresCaseAndSpacesAround() throws Exception {
		UUID movie = entry("Heat", null);
		role(movie, person("Al Pacino"), null);
		role(movie, person("Val Kilmer"), null);
		role(movie, person("Ashley Judd"), null);

		assertThat(names(browse(normal, "q= AL "))).containsExactly("Al Pacino", "Val Kilmer");
		assertThat(names(browse(normal, "q=al&sort=entries"))).containsExactly("Al Pacino", "Val Kilmer");
		assertThat(browse(normal, "q=al").get("total").asInt()).isEqualTo(2);
		assertThat(names(browse(normal, "q=  "))).hasSize(3);
		// LIKE wildcards are plain text
		assertThat(names(browse(normal, "q=%"))).isEmpty();
	}

	@Test
	void noPictureListsOnlyActorsWithoutAPictureUrl() throws Exception {
		UUID movie = entry("Heat", null);
		role(movie, person("With picture", "https://example.org/a.jpg", false), null);
		role(movie, person("Without picture"), null);

		assertThat(names(browse(normal, "noPicture=true"))).containsExactly("Without picture");
		assertThat(browse(normal, "noPicture=true").get("total").asInt()).isEqualTo(1);
		assertThat(names(browse(normal, "noPicture=false"))).hasSize(2);
		JsonNode with = browse(normal, "q=with p").get("items").get(0);
		assertThat(with.at("/person/pictureUrl").asString()).isEqualTo("https://example.org/a.jpg");
	}

	@Test
	void pagesAndClampsTheSize() throws Exception {
		UUID movie = entry("Heat", null);
		IntStream.range(0, 30).forEach(i -> role(movie, person("Actor %02d".formatted(i)), null));

		JsonNode first = browse(normal, "");
		assertThat(first.get("items")).hasSize(25);
		assertThat(first.get("total").asInt()).isEqualTo(30);
		JsonNode second = browse(normal, "page=1");
		assertThat(names(second)).containsExactly("Actor 25", "Actor 26", "Actor 27", "Actor 28", "Actor 29");
		assertThat(second.get("page").asInt()).isEqualTo(1);
		assertThat(names(browse(normal, "page=2&size=10"))).containsExactly("Actor 20", "Actor 21", "Actor 22",
				"Actor 23", "Actor 24", "Actor 25", "Actor 26", "Actor 27", "Actor 28", "Actor 29");
		assertThat(browse(normal, "page=9").get("items")).isEmpty();
		assertThat(browse(normal, "page=9").get("total").asInt()).isEqualTo(30);
		assertThat(browse(normal, "page=-3").get("page").asInt()).isZero();
		JsonNode tiny = browse(normal, "size=0");
		assertThat(tiny.get("size").asInt()).isEqualTo(1);
		assertThat(tiny.get("items")).hasSize(1);
		assertThat(browse(normal, "size=1000").get("size").asInt()).isEqualTo(200);
		assertThat(browse(normal, "page=2147483647&size=200").get("items")).isEmpty();
		assertThat(api.get(normal, "/api/people/browse?page=x").getStatus()).isEqualTo(400);
	}

	@Test
	void severalRolesOnOneEntryCountOnce() throws Exception {
		UUID movie = entry("Dr. Strangelove", "1964-01-29");
		UUID sellers = person("Peter Sellers");
		role(movie, sellers, "Mandrake");
		role(movie, sellers, "Muffley");
		role(movie, sellers, "Strangelove");

		JsonNode page = browse(normal, "");
		assertThat(page.get("total").asInt()).isEqualTo(1);
		assertThat(item(page, sellers).get("entryCount").asInt()).isEqualTo(1);
	}

	@Test
	void latestIsTheEntryThePersonPageListsFirst() throws Exception {
		UUID actor = person("Val Kilmer");
		UUID heat = entry("Heat", "1995-12-15");
		UUID willow = entry("Willow", "1988-05-20");
		UUID undated = entry("Aaa undated", null);
		for (UUID e : List.of(heat, willow, undated)) {
			role(e, actor, null);
		}
		JsonNode latest = item(browse(normal, ""), actor).get("latest");
		assertThat(latest.get("id").asString()).isEqualTo(heat.toString());
		assertThat(latest.get("title").asString()).isEqualTo("Heat");
		assertThat(latest.get("releaseDate").asString()).isEqualTo("1995-12-15");
		JsonNode personPage = ok(api.get(normal, "/api/people/" + actor + "/entries"));
		assertThat(personPage.at("/entries/0/entry/id").asString()).isEqualTo(heat.toString());

		// same release date: title ignoring case decides
		UUID alsoHeat = entry("a heat twin", "1995-12-15");
		role(alsoHeat, actor, null);
		assertThat(item(browse(normal, ""), actor).at("/latest/id").asString()).isEqualTo(alsoHeat.toString());

		// only undated entries: the first by title, no release date property
		UUID other = person("Only undated");
		UUID b = entry("b undated", null);
		role(b, other, null);
		role(undated, other, null);
		JsonNode onlyUndated = item(browse(normal, ""), other).get("latest");
		assertThat(onlyUndated.get("id").asString()).isEqualTo(undated.toString());
		assertThat(onlyUndated.has("releaseDate")).isFalse();
	}

	@Test
	void actorsWithoutALiveEntryAreNotListed() throws Exception {
		person("No roles");
		UUID trashed = entry("Trashed", null);
		role(trashed, person("Only in trash"), null);
		api.delete(normal, "/api/entries/" + trashed);
		UUID movie = entry("Heat", null);
		UUID listed = person("Listed");
		role(movie, listed, null);
		role(trashed, listed, null);

		for (Cookie session : List.of(normal, full)) {
			JsonNode page = browse(session, "");
			assertThat(names(page)).containsExactly("Listed");
			assertThat(item(page, listed).get("entryCount").asInt()).as("the trashed entry doesn't count").isEqualTo(1);
		}
	}

	@Test
	void fullModeCountsHiddenEntriesListsHiddenActorsAndMarksHiddenEntries() throws Exception {
		UUID visible = entry("Visible", "2001-01-01");
		UUID hiddenMovie = api.createId(full, movie("Hidden movie").known("releaseDate", "2020-01-01")
			.with("hidden", true));
		UUID hiddenSeries = api.createId(full, series("Hidden series").with("hidden", true));
		UUID visibleOnly = person("Visible only");
		UUID mixed = person("Mixed");
		UUID hiddenOnly = person("Hidden only");
		UUID hiddenActor = person("Hidden actor", null, true);
		role(visible, visibleOnly, null);
		role(visible, mixed, null);
		role(hiddenMovie, mixed, null);
		role(hiddenSeries, mixed, null);
		role(hiddenMovie, hiddenOnly, null);
		role(visible, hiddenActor, null);

		JsonNode page = browse(full, "");
		assertThat(names(page)).containsExactly("Hidden actor", "Hidden only", "Mixed", "Visible only");
		assertThat(item(page, mixed).get("entryCount").asInt()).isEqualTo(3);
		assertThat(item(page, mixed).at("/latest/title").asString()).isEqualTo("Hidden movie");
		assertThat(item(page, mixed).get("hasHiddenEntries").asBoolean()).isTrue();
		assertThat(item(page, hiddenOnly).get("hasHiddenEntries").asBoolean()).isTrue();
		assertThat(item(page, visibleOnly).get("hasHiddenEntries").asBoolean()).isFalse();
		assertThat(item(page, hiddenActor).get("hasHiddenEntries").asBoolean()).isFalse();
		assertThat(item(page, hiddenActor).at("/person/hidden").asBoolean()).isTrue();
		assertThat(item(page, visibleOnly).at("/person/hidden").asBoolean()).isFalse();
		assertThat(ids(browse(full, "sort=entries")).get(0)).isEqualTo(mixed.toString());

		// normal mode: the same actors as the person pages, counted from visible entries only
		JsonNode seen = browse(normal, "");
		assertThat(names(seen)).containsExactly("Mixed", "Visible only");
		assertThat(item(seen, mixed).get("entryCount").asInt()).isEqualTo(1);
		assertThat(item(seen, mixed).at("/latest/title").asString()).isEqualTo("Visible");
		assertThat(item(seen, mixed).has("hasHiddenEntries")).isFalse();
		assertThat(item(seen, mixed).get("person").has("hidden")).isFalse();
	}

	@Test
	void onlyHiddenListsHiddenActorsAndActorsWithAHiddenEntryAlsoWithNoPicture() throws Exception {
		UUID visible = entry("Visible", null);
		UUID hiddenMovie = api.createId(full, movie("Hidden movie").with("hidden", true));
		UUID visibleOnly = person("Visible only");
		UUID mixed = person("Mixed", "https://example.org/m.jpg", false);
		UUID hiddenOnly = person("Hidden only");
		UUID hiddenActor = person("Hidden actor", "https://example.org/h.jpg", true);
		role(visible, visibleOnly, null);
		role(visible, mixed, null);
		role(hiddenMovie, mixed, null);
		role(hiddenMovie, hiddenOnly, null);
		role(visible, hiddenActor, null);
		// a role on a hidden entry in the trash marks nothing
		UUID hiddenTrashed = api.createId(full, movie("Hidden trashed").with("hidden", true));
		role(hiddenTrashed, visibleOnly, null);
		api.delete(full, "/api/entries/" + hiddenTrashed);

		JsonNode marked = browse(full, "hidden=true");
		assertThat(names(marked)).containsExactly("Hidden actor", "Hidden only", "Mixed");
		assertThat(marked.get("total").asInt()).isEqualTo(3);
		assertThat(names(browse(full, "hidden=true&noPicture=true"))).containsExactly("Hidden only");
		assertThat(names(browse(full, "hidden=true&q=mix"))).containsExactly("Mixed");
		assertThat(names(browse(full, "hidden=false"))).containsExactly("Visible only");
		MockHttpServletResponse bad = api.get(full, "/api/people/browse?hidden=yes");
		assertThat(bad.getStatus()).isEqualTo(400);
		assertThat(read(bad).at("/errors/hidden").isMissingNode()).isFalse();

		// normal mode ignores the parameter, whatever its value
		JsonNode plain = browse(normal, "");
		for (String value : List.of("true", "false", "yes")) {
			assertThat(browse(normal, "hidden=" + value)).as(value).isEqualTo(plain);
		}
		assertThat(names(plain)).containsExactly("Mixed", "Visible only");
	}

}
