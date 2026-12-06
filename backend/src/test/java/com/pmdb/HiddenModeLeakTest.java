package com.pmdb;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

import com.pmdb.controller.CollectionApi;
import com.pmdb.controller.EntryApi;
import com.pmdb.controller.TestData;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.security.FullAccessHandlerMapping;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;

/**
 * The hidden-mode leak checklist from plan.md (Feature 3), end to end through the API: hidden entries, tags and genres
 * are seeded in full mode, then every normal-mode endpoint is checked for any trace of them. Items not covered here
 * have their own tests (see the comments on each test) or belong to later steps.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class HiddenModeLeakTest {

	/** Every seeded hidden thing carries this marker in its name, so a leak shows up in any response body. */
	static final String SECRET = "zzsecret";

	/**
	 * Query strings for GET endpoints that need parameters (without them the endpoint answers 400 and never runs its
	 * query). Keyed by the mapping pattern; every listed query is called. The TMDB values are backed by the WireMock
	 * fixtures. A new GET endpoint with a required parameter must be added here, the generic test fails otherwise.
	 */
	static final Map<String, List<String>> SAMPLE_QUERY = Map.of(
			"/api/entries/similar", List.of("title=" + SECRET + "&type=MOVIE", "tmdbId=4242&type=MOVIE"),
			// "fake adult" / 990100 / 990110: TMDB's adult titles (step 10), which normal mode never sees
			"/api/tmdb/search", List.of("type=MOVIE&query=Heat", "type=MOVIE&query=fake adult",
					"type=SERIES&query=fake adult"),
			"/api/tmdb/preview", List.of("type=MOVIE&tmdbId=949", "type=MOVIE&tmdbId=990100",
					"type=SERIES&tmdbId=990110", "type=MOVIE&tmdbId=990101"),
			// step 22: no required parameters, but every filter and the full-only one (ignored in normal mode) is called
			"/api/people/browse", List.of("", "sort=entries", "noPicture=true", "q=" + SECRET, "hidden=true",
					"hidden=true&noPicture=true&sort=entries"),
			// the Genres page (docs/drafts/genres-page.md): the sorts and the name filter
			"/api/genres/browse", List.of("", "sort=entries", "q=" + SECRET, "sort=entries&q=" + SECRET),
			// the Tags page (docs/drafts/tags-page.md): the same
			"/api/tags/browse", List.of("", "sort=entries", "q=" + SECRET, "sort=entries&q=" + SECRET),
			// the Studios and Networks page (plan.md Feature 17): the same
			"/api/studios/browse", List.of("", "sort=entries", "q=" + SECRET, "sort=entries&q=" + SECRET),
			"/api/networks/browse", List.of("", "sort=entries", "q=" + SECRET, "sort=entries&q=" + SECRET),
			// step 28: a collection's entry list, with its type filter and paging (no required parameters)
			"/api/collections/{id}/entries", List.of("", "type=MOVIE", "type=SERIES", "page=1&size=1"),
			// a link looked up while an entry is created: reads nothing of the library
			"/api/shorts/title", List.of("link=xizCjjwdhIw"));

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping mappings;

	EntryApi api;

	Cookie normal;

	Cookie full;

	UUID visibleMovie;

	UUID hiddenMovie;

	UUID hiddenSeries;

	UUID hiddenTrashed;

	UUID hiddenTag;

	UUID hiddenGenre;

	UUID visibleTrashed;

	/** Step 21: a hidden studio and a hidden network on the visible movie. */
	UUID hiddenStudio;

	UUID hiddenNetwork;

	/** Step 13: a hidden actor (TMDB's Al Pacino, Heat's first-billed) with a role on the visible movie. */
	UUID hiddenActor;

	UUID hiddenActorRole;

	/** A visible-flagged actor (TMDB's Robert De Niro, with a picture) whose only role is on the hidden movie. */
	UUID onlyOnHiddenActor;

	UUID onlyOnHiddenRole;

	/** A visible-flagged actor whose only role is on a visible entry in the trash. */
	UUID onlyInTrashActor;

	/**
	 * Step 28: collections, all made in full mode, by the user's rules (hidden and normal collections kept apart, step
	 * 28.3a). Visible: Saga (the visible movie), Phase One and Shared in Saga (the visible movie). Absent in normal mode:
	 * a hidden top-level one holding the visible and the hidden movie, a hidden child of it (the visible movie), a hidden
	 * one holding only the hidden series, and a normal one whose only entry is in the trash (absent in full mode too).
	 */
	CollectionApi collections;

	UUID saga;

	UUID phase;

	UUID shared;

	UUID hiddenTop;

	UUID hiddenChild;

	UUID hiddenLeaf;

	UUID onlyTrashedCollection;

	/** Heat (949): Al Pacino's and Robert De Niro's characters on TMDB (with their TMDB person ids 1158 and 380). */
	static final String PACINO_CHARACTER = "Lt. Vincent Hanna";

	static final String DE_NIRO_CHARACTER = "Neil McCauley";

	@BeforeEach
	void seed() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);

		hiddenGenre = UUID.randomUUID();
		// the hidden genre is TMDB's Crime (80, a genre of movie 949 in the fixtures), so the preview's genre filter runs
		jdbc.update("insert into genre (id, name, hidden, tmdb_genre_id) values (?, ?, true, 80)", hiddenGenre,
				SECRET + " genre");
		jdbc.update("insert into genre (id, name) values (?, 'Drama')", UUID.randomUUID());

		// a visible entry carrying a hidden tag and a hidden genre
		visibleMovie = api.createId(full, movie("Heat").known("tmdbId", 949)
			.known("tag", List.of("crime", SECRET + " tag"))
			.known("genre", List.of("Drama", SECRET + " genre")));
		hiddenTag = jdbc.queryForObject("select id from tag where name = ?", UUID.class, SECRET + " tag");
		patchLabel(full, "tags", hiddenTag, "{\"hidden\":true}");

		// hidden entries: one of each type, one in the trash; they carry tags only they use
		hiddenMovie = api.createId(full, movie(SECRET + " movie").with("hidden", true)
			.known("tmdbId", 4242)
			.known("tag", List.of(SECRET + " only-hidden-entry")));
		hiddenSeries = api.createId(full, series(SECRET + " series").with("hidden", true));
		hiddenTrashed = api.createId(full, movie(SECRET + " trashed").with("hidden", true));
		assertThat(api.delete(full, "/api/entries/" + hiddenTrashed).getStatus()).isEqualTo(204);
		jdbc.update("insert into series_season values (?, 1, 10)", hiddenSeries);
		jdbc.update("insert into watchthrough (id, entry_id, status) values (?, ?, 'IN_PROGRESS')", UUID.randomUUID(),
				hiddenSeries);
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, current_date)", UUID.randomUUID(),
				hiddenMovie);
		// step 30: shorts of hidden entries (one in the trash), keys ("zzsecretsht", 11 characters) and titles with the
		// marker
		for (UUID owner : List.of(hiddenMovie, hiddenSeries, hiddenTrashed)) {
			jdbc.update("insert into entry_short (id, entry_id, video_key, title, position) values (?, ?, ?, ?, 0)",
					UUID.randomUUID(), owner, SECRET + "sht", SECRET + " short");
		}

		// a visible entry in the trash, so the trash isn't trivially empty
		visibleTrashed = api.createId(normal, movie("Ronin"));
		api.delete(normal, "/api/entries/" + visibleTrashed);

		// step 13: actors normal mode can't see (names and characters with the marker)
		hiddenActor = person(1158, SECRET + " actor", true, null);
		hiddenActorRole = role(visibleMovie, hiddenActor, SECRET + " character");
		onlyOnHiddenActor = person(380, SECRET + " only-hidden-actor", false, "https://example.org/" + SECRET + ".jpg");
		onlyOnHiddenRole = role(hiddenMovie, onlyOnHiddenActor, SECRET + " role");
		onlyInTrashActor = person(null, SECRET + " only-trashed-actor", false, null);
		role(visibleTrashed, onlyInTrashActor, SECRET + " trashed role");

		// step 15: a composer only the hidden movie names, one only a visible entry in the trash names (its name is
		// not secret: the trash lists that visible entry with its composer), and the visible movie's composer
		composer(SECRET + " composer", 2949, hiddenMovie);
		composer("Trash-only composer", null, visibleTrashed);
		composer("Elliot Goldenthal", 5581, visibleMovie);

		// step 20: a director only the hidden movie names, a creator only the hidden series names, a director only a
		// visible entry in the trash names (not secret, like the trash-only composer), and the visible movie's director
		filmmaker(SECRET + " director", 2638, "entry_director", hiddenMovie);
		filmmaker(SECRET + " creator", null, "entry_creator", hiddenSeries);
		filmmaker("Trash-only director", null, "entry_director", visibleTrashed);
		filmmaker("Michael Mann", 638, "entry_director", visibleMovie);

		// step 21: a hidden studio and a hidden network on the visible movie, ones only the hidden entries carry, one
		// only a hidden entry in the trash carries, and visible ones of the visible movie (networks belong to series,
		// but the database doesn't check the type and a movie's networks are shown like a series', so the visible
		// movie carries them here and the seed keeps its counts)
		hiddenStudio = companyLabel("studio", SECRET + " studio", true, 4242, visibleMovie);
		hiddenNetwork = companyLabel("network", SECRET + " network", true, 4243, visibleMovie);
		companyLabel("studio", SECRET + " only-hidden-studio", false, null, hiddenMovie, hiddenSeries);
		companyLabel("network", SECRET + " only-hidden-network", false, 4244, hiddenSeries);
		companyLabel("studio", SECRET + " only-trashed-studio", false, null, hiddenTrashed);
		companyLabel("studio", "Regency Enterprises", false, 508, visibleMovie);
		companyLabel("network", "HBO", false, 49, visibleMovie);

		// the Genres page: a genre only hidden entries carry, one only a trashed entry carries, and Drama (visible) on
		// the hidden movie too (its normal count is the visible movie alone, its full count both)
		genreLabel(SECRET + " only-hidden-genre", hiddenMovie, hiddenSeries);
		// a visible entry's genre in the trash is listed there (the trash shows visible labels), so its name is not secret
		genreLabel("Trash-only genre", visibleTrashed);
		jdbc.update("insert into entry_genre (entry_id, genre_id) values (?, (select id from genre where name = 'Drama'))",
				hiddenMovie);

		// the Tags page: a tag only a visible trashed entry carries (not secret, the trash lists visible labels), and
		// "crime" (visible) on the hidden movie too (its normal count is the visible movie alone, its full count both)
		tagLabel("Trash-only tag", visibleTrashed);
		jdbc.update("insert into entry_tag (entry_id, tag_id) values (?, (select id from tag where name = 'crime'))",
				hiddenMovie);

		seedCollections();
	}

	/** Step 28: the collections of {@link #collections}' comment, through the API in full mode. */
	private void seedCollections() throws Exception {
		collections = new CollectionApi(mvc);
		saga = collections.createId(full, CollectionApi.named("Saga", visibleMovie));
		phase = collections.createId(full, CollectionApi.named("Phase One", visibleMovie).parents(saga));
		shared = collections.createId(full, CollectionApi.named("Shared", visibleMovie).parents(saga));
		hiddenTop = collections.createId(full,
				CollectionApi.named(SECRET + " top", visibleMovie, hiddenMovie).with("hidden", true));
		hiddenChild = collections.createId(full,
				CollectionApi.named(SECRET + " child", visibleMovie).parents(hiddenTop).with("hidden", true));
		hiddenLeaf = collections.createId(full, CollectionApi.named(SECRET + " leaf", hiddenSeries).with("hidden", true));
		// a create needs a live member, so the trashed one is swapped in afterwards (members are not in the reach table)
		onlyTrashedCollection = collections.createId(full, CollectionApi.named(SECRET + " only-trashed", visibleMovie));
		jdbc.update("update collection_entry set entry_id = ? where collection_id = ?", visibleTrashed,
				onlyTrashedCollection);
	}

	/** Step 28: the seeded collections normal mode can't see. */
	private List<UUID> absentCollections() {
		return List.of(hiddenTop, hiddenChild, hiddenLeaf, onlyTrashedCollection);
	}

	/** The Tags page: a tag (not hidden) carried by the given entries. */
	private void tagLabel(String name, UUID... entries) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into tag (id, name) values (?, ?)", id, name);
		for (UUID e : entries) {
			jdbc.update("insert into entry_tag (entry_id, tag_id) values (?, ?)", e, id);
		}
	}

	/** The Genres page: a genre (not hidden) carried by the given entries. */
	private void genreLabel(String name, UUID... entries) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into genre (id, name) values (?, ?)", id, name);
		for (UUID e : entries) {
			jdbc.update("insert into entry_genre (entry_id, genre_id) values (?, ?)", e, id);
		}
	}

	/** Step 21: a studio or network ({@code table}) linked to the given entries. */
	private UUID companyLabel(String table, String name, boolean isHidden, Integer tmdbId, UUID... entries) {
		UUID id = UUID.randomUUID();
		String idColumn = table.equals("studio") ? "tmdb_company_id" : "tmdb_network_id";
		jdbc.update("insert into " + table + " (id, name, hidden, " + idColumn + ") values (?, ?, ?, ?)", id, name,
				isHidden, tmdbId);
		for (UUID e : entries) {
			jdbc.update("insert into entry_" + table + " values (?, ?)", e, id);
		}
		return id;
	}

	private UUID filmmaker(String name, Integer tmdbPersonId, String list, UUID entry) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into filmmaker (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		jdbc.update("insert into " + list + " values (?, ?, 0)", entry, id);
		return id;
	}

	private UUID composer(String name, Integer tmdbPersonId, UUID entry) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into composer (id, name, tmdb_person_id) values (?, ?, ?)", id, name, tmdbPersonId);
		jdbc.update("update entry set composer_id = ? where id = ?", id, entry);
		return id;
	}

	private UUID person(Integer tmdbPersonId, String name, boolean isHidden, String pictureUrl) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into person (id, tmdb_person_id, name, hidden, picture_url) values (?, ?, ?, ?, ?)", id,
				tmdbPersonId, name, isHidden, pictureUrl);
		return id;
	}

	private UUID role(UUID entry, UUID person, String character) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name, billing_order)"
				+ " values (?, ?, ?, ?, 0)", id, entry, person, character);
		return id;
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private MockHttpServletResponse patchLabel(Cookie session, String kind, UUID id, String json) throws Exception {
		return mvc
			.perform(patch("/api/" + kind + "/" + id).cookie(session).contentType(MediaType.APPLICATION_JSON).content(json))
			.andReturn()
			.getResponse();
	}

	/** A normal-mode response: no hidden data, no {@code hidden} property, no {@code fullAccess}. */
	private static void assertNoTrace(String what, MockHttpServletResponse r) throws Exception {
		assertThat(r.getStatus()).as(what + " status").isNotEqualTo(403);
		assertThat(r.getContentAsString()).as(what)
			.doesNotContain(SECRET)
			.doesNotContainIgnoringCase("hidden")
			.doesNotContainIgnoringCase("fullAccess");
		assertThat(r.getHeaderNames()).as(what + " headers").noneMatch(h -> h.toLowerCase().contains("hidden"));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// "Integration test: every GET or search endpoint, called in normal mode with hidden rows seeded, must return none
	// of them." Discovers every GET endpoint, so a new endpoint is covered automatically.
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void everyGetEndpointInNormalModeReturnsNoTraceOfHiddenData() throws Exception {
		List<String> checked = new ArrayList<>();
		for (Map.Entry<RequestMappingInfo, HandlerMethod> m : mappings.getHandlerMethods().entrySet()) {
			RequestMappingInfo info = m.getKey();
			// no method condition at all = every method (the Genres page's browse path, which answers GET and HEAD only)
			boolean anyMethod = info.getMethodsCondition().getMethods().isEmpty();
			if (!anyMethod && !info.getMethodsCondition().getMethods().contains(RequestMethod.GET)) {
				continue;
			}
			for (String pattern : info.getDirectPaths().isEmpty() ? info.getPatternValues() : info.getDirectPaths()) {
				if (!pattern.startsWith("/api/")) {
					continue;
				}
				for (String query : SAMPLE_QUERY.getOrDefault(pattern, List.of(""))) {
					List<UUID> ids = new ArrayList<>(List.of(hiddenMovie, hiddenSeries, hiddenTrashed, hiddenTag,
							hiddenGenre, hiddenActor, onlyOnHiddenActor, onlyInTrashActor));
					ids.addAll(absentCollections());
					for (UUID id : ids) {
						String url = pattern.replace("{id}", id.toString()) + (query.isEmpty() ? "" : "?" + query);
						MockHttpServletResponse r = api.get(normal, url);
						assertNoTrace("GET " + url, r);
						// a 400 means the call never ran its query: it needs a SAMPLE_QUERY entry
						assertThat(r.getStatus() / 100 == 2 || r.getStatus() == 404)
							.as("GET " + url + " answered " + r.getStatus() + ": add a SAMPLE_QUERY for " + pattern)
							.isTrue();
						checked.add(pattern);
						if (!pattern.contains("{")) {
							break;
						}
						// an id the session can't see answers like one that doesn't exist
						assertThat(r.getStatus()).as("GET " + url).isEqualTo(404);
					}
				}
			}
		}
		assertThat(checked).contains("/api/entries", "/api/entries/{id}", "/api/trash", "/api/tags", "/api/genres",
				"/api/fields", "/api/auth/session", "/api/entries/similar", "/api/tmdb/search", "/api/tmdb/preview",
				"/api/entries/{id}/tmdb-diff", "/api/entries/{id}/watch-events", "/api/entries/{id}/watchthroughs",
				"/api/continue-watching", "/api/tasks", "/api/export", "/api/saved-searches", "/api/entries/{id}/cast",
				"/api/people/{id}/entries", "/api/people", "/api/people/browse", "/api/composers", "/api/filmmakers",
				"/api/ranking/round", "/api/ranking/status", "/api/genres/browse", "/api/tags/browse",
				"/api/studios/browse", "/api/networks/browse", "/api/people/picture-tasks", "/api/collections",
				"/api/collections/{id}", "/api/collections/{id}/entries", "/api/entries/{id}/collections",
				"/api/entries/{id}/shorts", "/api/entries/{id}/similar-media",
				// the changelog page: the test CHANGELOG.full.md's entries all carry SECRET
				"/api/changelog");
		// actor suggestions (D2) never offer an actor normal mode can't see
		assertNoTrace("people q", api.get(normal, "/api/people?q=" + SECRET));
		assertThat(read(api.get(normal, "/api/people?q=" + SECRET))).isEmpty();
		assertThat(read(api.get(full, "/api/people?q=" + SECRET))).hasSize(3);
		// the preview really ran and left out the hidden genre (TMDB's Crime, linked to the hidden genre row)
		assertThat(read(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("genres").toString())
			.contains("Drama")
			.doesNotContain("Crime");
		// the list views with every filter and sort
		for (String q : List.of("filter=WATCHLIST", "filter=WATCHED", "filter=STATUS_NEEDS_INPUT", "type=SERIES",
				"type=MOVIE", "sort=CREATED", "sort=UPDATED", "sort=RELEASE_DATE", "q=" + SECRET)) {
			assertNoTrace(q, api.get(normal, "/api/entries?" + q));
			assertNoTrace(q, api.get(normal, "/api/tags?" + q));
			assertNoTrace(q, api.get(normal, "/api/genres?" + q));
		}
	}

	/**
	 * The Genres page (docs/drafts/genres-page.md): normal mode lists only what visible live entries carry, with their
	 * visible counts and no {@code hidden} property; full mode lists every live carried genre with its flag. Non-GET
	 * methods on the browse path answer like an unknown path.
	 */
	/**
	 * Step 33 (plan.md → Feature 24): TMDB recommends 4242 for the visible movie (Heat, 949; the derived fixture), the
	 * hidden movie's TMDB id. Normal mode gets the recommendation as a title it doesn't have (no {@code entryId}, so
	 * adding it works as for any other title), full mode with the hidden movie. A hidden entry's own list is the bare
	 * 404 (the generic GET test).
	 */
	@Test
	void theSimilarTabNeverNamesAHiddenEntryInNormalMode() throws Exception {
		String url = "/api/entries/" + visibleMovie + "/similar-media";
		MockHttpServletResponse r = api.get(normal, url);
		assertNoTrace("GET " + url, r);
		assertThat(r.getContentAsString()).doesNotContain(hiddenMovie.toString());
		JsonNode match = recommendation(read(r), 4242);
		assertThat(match.get("title").asString()).isEqualTo("Fake Recommendation Test Movie");
		assertThat(match.has("entryId")).isFalse();
		assertThat(recommendation(read(api.get(full, url)), 4242).get("entryId").asString())
			.isEqualTo(hiddenMovie.toString());
		MockHttpServletResponse own = api.get(normal, "/api/entries/" + hiddenMovie + "/similar-media");
		assertThat(own.getStatus()).isEqualTo(404);
		assertThat(own.getContentAsString()).isEmpty();
	}

	private static JsonNode recommendation(JsonNode list, int tmdbId) {
		for (JsonNode item : list) {
			if (item.get("tmdbId").asInt() == tmdbId) {
				return item;
			}
		}
		throw new AssertionError("no recommendation " + tmdbId + " in " + list);
	}

	@Test
	void theGenresPageListsAndCountsOnlyWhatNormalModeCanSee() throws Exception {
		MockHttpServletResponse normalPage = api.get(normal, "/api/genres/browse?sort=entries");
		assertNoTrace("genres browse", normalPage);
		JsonNode rows = read(normalPage);
		assertThat(rows.toString()).doesNotContain(SECRET).doesNotContain("Trash-only genre");
		assertThat(countOf(rows, "Drama")).isEqualTo(1);

		JsonNode fullRows = read(api.get(full, "/api/genres/browse?sort=entries"));
		assertThat(countOf(fullRows, "Drama")).isEqualTo(2);
		assertThat(countOf(fullRows, SECRET + " only-hidden-genre")).isEqualTo(2);
		assertThat(countOf(fullRows, SECRET + " genre")).isEqualTo(1);
		assertThat(fullRows.toString()).doesNotContain("Trash-only genre");
		assertThat(hiddenFlagOf(fullRows, SECRET + " genre")).isTrue();

		// unknown path comparison: a wrong method on the browse path is the unknown path's answer in normal mode
		for (HttpMethod method : List.of(HttpMethod.PATCH, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE)) {
			for (String body : Arrays.asList(null, "{\"hidden\":true}")) {
				assertThat(EntryApi.whole(api.send(normal, method, "/api/genres/browse", body)))
					.as(method + " /api/genres/browse in normal mode")
					.isEqualTo(EntryApi.whole(api.send(normal, method, "/api/genres/" + UUID.randomUUID(), body)));
			}
		}
	}

	/**
	 * The Tags page (docs/drafts/tags-page.md): the same rules as the Genres page. Normal mode lists only what visible
	 * live entries carry, with visible counts and no {@code hidden} property; a wrong method on the browse path answers
	 * like an unknown path, and hiding a tag stays full mode only.
	 */
	@Test
	void theTagsPageListsAndCountsOnlyWhatNormalModeCanSee() throws Exception {
		MockHttpServletResponse normalPage = api.get(normal, "/api/tags/browse?sort=entries");
		assertNoTrace("tags browse", normalPage);
		JsonNode rows = read(normalPage);
		assertThat(rows.toString()).doesNotContain(SECRET).doesNotContain("Trash-only tag");
		assertThat(rows.toString()).doesNotContain("hidden");
		assertThat(tagCountOf(rows, "crime")).isEqualTo(1);

		JsonNode fullRows = read(api.get(full, "/api/tags/browse?sort=entries"));
		assertThat(tagCountOf(fullRows, "crime")).isEqualTo(2);
		assertThat(tagCountOf(fullRows, SECRET + " only-hidden-entry")).isEqualTo(1);
		assertThat(tagCountOf(fullRows, SECRET + " tag")).isEqualTo(1);
		assertThat(fullRows.toString()).doesNotContain("Trash-only tag");
		assertThat(tagHiddenFlagOf(fullRows, SECRET + " tag")).isTrue();

		for (HttpMethod method : List.of(HttpMethod.PATCH, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE)) {
			for (String body : Arrays.asList(null, "{\"hidden\":true}")) {
				assertThat(EntryApi.whole(api.send(normal, method, "/api/tags/browse", body)))
					.as(method + " /api/tags/browse in normal mode")
					.isEqualTo(EntryApi.whole(api.send(normal, method, "/api/tags/" + UUID.randomUUID(), body)));
			}
		}
		// hiding a tag stays full mode only: a normal session's PATCH is the unknown path's answer, for a real tag too
		assertThat(EntryApi.whole(api.send(normal, HttpMethod.PATCH, "/api/tags/" + hiddenTag, "{\"hidden\":false}")))
			.isEqualTo(EntryApi.whole(api.send(normal, HttpMethod.PATCH, "/api/tags/" + UUID.randomUUID(),
					"{\"hidden\":false}")));
	}

	private static long tagCountOf(JsonNode rows, String tag) {
		for (JsonNode row : rows) {
			if (row.at("/tag/name").asString().equals(tag)) {
				return row.get("entryCount").asLong();
			}
		}
		return 0;
	}

	private static boolean tagHiddenFlagOf(JsonNode rows, String tag) {
		for (JsonNode row : rows) {
			if (row.at("/tag/name").asString().equals(tag)) {
				return row.at("/tag/hidden").asBoolean();
			}
		}
		return false;
	}

	/**
	 * The Studios and Networks page (plan.md Feature 17): the Genres page's rules for studios and networks. Normal mode
	 * lists only what visible live entries carry, with visible counts and no {@code hidden} property; full mode lists
	 * every live carried one with its flag; a wrong method on a browse path answers like an unknown path.
	 */
	@Test
	void theStudiosAndNetworksPageListsAndCountsOnlyWhatNormalModeCanSee() throws Exception {
		for (String kind : List.of("studios", "networks")) {
			String path = "/api/" + kind + "/browse";
			MockHttpServletResponse normalPage = api.get(normal, path + "?sort=entries");
			assertNoTrace(kind + " browse", normalPage);
			JsonNode rows = read(normalPage);
			assertThat(rows.toString()).doesNotContain(SECRET).doesNotContain("only-trashed").doesNotContain("hidden");

			JsonNode fullRows = read(api.get(full, path + "?sort=entries"));
			assertThat(fullRows.toString()).doesNotContain("only-trashed");
			String one = kind.equals("studios") ? "studio" : "network";
			assertThat(labelCountOf(fullRows, SECRET + " " + one)).isEqualTo(1);
			assertThat(labelCountOf(fullRows, SECRET + " only-hidden-" + one)).isEqualTo(one.equals("studio") ? 2 : 1);
			assertThat(labelHiddenFlagOf(fullRows, SECRET + " " + one)).isTrue();
			assertThat(labelHiddenFlagOf(fullRows, SECRET + " only-hidden-" + one)).isFalse();

			for (HttpMethod method : List.of(HttpMethod.PATCH, HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE)) {
				for (String body : Arrays.asList(null, "{\"hidden\":true}")) {
					assertThat(EntryApi.whole(api.send(normal, method, path, body))).as(method + " " + path)
						.isEqualTo(EntryApi.whole(api.send(normal, method, "/api/" + kind + "/" + UUID.randomUUID(),
								body)));
				}
			}
		}
		assertThat(labelCountOf(read(api.get(normal, "/api/studios/browse")), "Regency Enterprises")).isEqualTo(1);
		assertThat(labelCountOf(read(api.get(normal, "/api/networks/browse")), "HBO")).isEqualTo(1);
	}

	private static long labelCountOf(JsonNode rows, String name) {
		for (JsonNode row : rows) {
			if (row.at("/label/name").asString().equals(name)) {
				return row.get("entryCount").asLong();
			}
		}
		return 0;
	}

	private static boolean labelHiddenFlagOf(JsonNode rows, String name) {
		for (JsonNode row : rows) {
			if (row.at("/label/name").asString().equals(name)) {
				return row.at("/label/hidden").asBoolean();
			}
		}
		return false;
	}

	private static long countOf(JsonNode rows, String genre) {
		for (JsonNode row : rows) {
			if (row.at("/genre/name").asString().equals(genre)) {
				return row.get("entryCount").asLong();
			}
		}
		return 0;
	}

	private static boolean hiddenFlagOf(JsonNode rows, String genre) {
		for (JsonNode row : rows) {
			if (row.at("/genre/name").asString().equals(genre)) {
				return row.at("/genre/hidden").asBoolean();
			}
		}
		return false;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Every write endpoint (POST / PUT / PATCH / DELETE) must name the test that covers it in normal mode with hidden
	// data seeded. A new endpoint fails this test until it is listed, so the leak test can't be forgotten.
	// -----------------------------------------------------------------------------------------------------------------

	private static final String ME = "com.pmdb.HiddenModeLeakTest#";

	/**
	 * "METHOD pattern" of a write endpoint → "fully.qualified.TestClass#testMethod" that covers it in normal mode
	 * (several separated by commas when one endpoint has several parts, e.g. the entry update's removeCast, R60). A
	 * build profile with endpoints of its own adds them through {@link TestSupplement#WRITE_ENDPOINT_TESTS}.
	 */
	static final Map<String, String> WRITE_ENDPOINT_TESTS = TestSupplement.merged(Map.ofEntries(
			Map.entry("POST /api/entries", ME + "writeResponsesInNormalModeHaveNoHiddenProperty," + ME
					+ "residualRisk6LinkingAComposerOnlyHiddenEntriesUseGivesItsSpelling," + ME
					+ "residualRisk6LinkingADirectorOrCreatorOnlyHiddenEntriesNameGivesItsSpelling," + ME
					+ "residualRisk6LinkingAStudioOrNetworkOnlyHiddenOrTrashedEntriesCarryGivesItsSpelling,"
					+ "com.pmdb.controller.TmdbStudioNetworkTest#inNormalModeHiddenOnesAreLeftOutAndLinkedSilentlyByTheirId,"
					+ "com.pmdb.controller.TmdbStudioNetworkTest#residualRisk6ATmdbStudioOrNetworkOnlyHiddenOrTrashedEntriesCarryKeepsItsSpelling,"
					+ ME + "everyWriteOnACollectionNormalModeCannotSeeIsA404,"
					+ "com.pmdb.controller.TmdbKeywordsTest#inNormalModeAddTagsNeverLinksTouchesOrRevealsAHiddenTag"),
			Map.entry("PATCH /api/entries/{id}", ME + "everyOperationOnAHiddenEntryIsA404LikeANonexistentOne," + ME
					+ "normalModeCanNotHideAnEntryOrForceIt," + ME
					+ "theComparisonScreensSaveNeverTouchesOrRevealsAHiddenActorsRole," + ME
					+ "residualRisk6LinkingAComposerOnlyHiddenEntriesUseGivesItsSpelling," + ME
					+ "residualRisk6LinkingADirectorOrCreatorOnlyHiddenEntriesNameGivesItsSpelling," + ME
					+ "hiddenStudiosAndNetworksNeverAppearAndNormalModeEditsKeepTheirLinks,"
					+ "com.pmdb.controller.TmdbStudioNetworkTest#inNormalModeHiddenOnesAreLeftOutAndLinkedSilentlyByTheirId,"
					+ "com.pmdb.controller.TmdbKeywordsTest#inNormalModeAddTagsNeverLinksTouchesOrRevealsAHiddenTag"),
			Map.entry("DELETE /api/entries/{id}", ME + "everyOperationOnAHiddenEntryIsA404LikeANonexistentOne"),
			Map.entry("POST /api/trash/{id}/restore", ME + "everyOperationOnAHiddenEntryIsA404LikeANonexistentOne"),
			Map.entry("DELETE /api/trash/{id}", ME + "everyOperationOnAHiddenEntryIsA404LikeANonexistentOne," + ME
					+ "aNormalModePermanentDeleteDeletesAHiddenCollectionItEmptiesUnnoticed," + ME
					+ "aNormalModePermanentDeleteRebuildsTheHiddenEntriesRankingUnnoticed"),
			Map.entry("DELETE /api/trash", ME + "theTrashOnlyContainsVisibleEntriesAndEmptyingItKeepsHiddenOnes," + ME
					+ "aNormalModePermanentDeleteDeletesAHiddenCollectionItEmptiesUnnoticed," + ME
					+ "aNormalModePermanentDeleteRebuildsTheHiddenEntriesRankingUnnoticed"),
			Map.entry("POST /api/entries/search", ME + "theSearchInNormalModeReturnsNoTraceOfHiddenData"),
			Map.entry("PATCH /api/entries/{id}/fields", ME + "everyOperationOnAHiddenEntryIsA404LikeANonexistentOne," + ME
					+ "theComparisonScreensSaveNeverTouchesOrRevealsAHiddenActorsRole," + ME
					+ "normalModeCanNotHideAnEntryOrForceIt"),
			Map.entry("POST /api/saved-searches", ME + "savedSearchesMadeInFullModeNeverShowUpInNormalMode"),
			Map.entry("DELETE /api/saved-searches/{id}", ME + "savedSearchesMadeInFullModeNeverShowUpInNormalMode"),
			Map.entry("POST /api/import/preview",
					"com.pmdb.controller.ExportImportTest#normalModeImportAndPreviewNeverRevealHiddenEntries"),
			Map.entry("POST /api/import",
					"com.pmdb.controller.ExportImportTest#normalModeImportAndPreviewNeverRevealHiddenEntries,"
							+ "com.pmdb.controller.ExportImportTest#studiosAndNetworksAreLinkedLikeGenresAndNeverToAHiddenOneInNormalMode,"
							+ "com.pmdb.controller.ExportImportTest#residualRisks4And6AnImportedStudioOrNetworkLinksAHiddenOneByIdAndGivesTheSpellingOfOneOnlyHiddenEntriesCarry,"
							+ "com.pmdb.controller.RankingExportImportTest#aNormalModeRoundTripReplaysOnlyTheRoundsOfVisibleEntries"),
			Map.entry("POST /api/entries/{id}/watch-events",
					"com.pmdb.controller.WatchEventTest#aHiddenMoviesWatchLogIsA404InNormalModeLikeANonexistentOne"),
			Map.entry("PUT /api/entries/{id}/watch-events/{eventId}",
					"com.pmdb.controller.WatchEventTest#aHiddenMoviesWatchLogIsA404InNormalModeLikeANonexistentOne"),
			Map.entry("DELETE /api/entries/{id}/watch-events/{eventId}",
					"com.pmdb.controller.WatchEventTest#aHiddenMoviesWatchLogIsA404InNormalModeLikeANonexistentOne"),
			Map.entry("POST /api/entries/{id}/watchthroughs",
					"com.pmdb.controller.WatchthroughTest#hiddenSeriesAreA404InNormalModeAndNeverInContinueWatching"),
			Map.entry("PUT /api/entries/{id}/watchthroughs/{wid}/progress",
					"com.pmdb.controller.WatchthroughTest#hiddenSeriesAreA404InNormalModeAndNeverInContinueWatching"),
			Map.entry("POST /api/entries/{id}/watchthroughs/{wid}/finish",
					"com.pmdb.controller.WatchthroughTest#hiddenSeriesAreA404InNormalModeAndNeverInContinueWatching"),
			Map.entry("POST /api/entries/{id}/watchthroughs/{wid}/abandon",
					"com.pmdb.controller.WatchthroughTest#hiddenSeriesAreA404InNormalModeAndNeverInContinueWatching"),
			Map.entry("DELETE /api/entries/{id}/watchthroughs/{wid}",
					"com.pmdb.controller.WatchthroughTest#hiddenSeriesAreA404InNormalModeAndNeverInContinueWatching"),
			// step 13: roles and actors
			Map.entry("POST /api/entries/{id}/cast", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404," + ME
					+ "addingAPairByHandTwiceNeverRevealsAHiddenActorsRole"),
			Map.entry("PATCH /api/entries/{id}/cast/{roleId}", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404"),
			Map.entry("DELETE /api/entries/{id}/cast/{roleId}", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404"),
			Map.entry("PUT /api/people/{id}/picture", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404"),
			Map.entry("DELETE /api/people/{id}/picture", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404"),
			// step 25: the actor picture's unknown mark
			Map.entry("PUT /api/people/{id}/picture-unknown", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404"),
			Map.entry("DELETE /api/people/{id}/picture-unknown", ME + "everyOperationOnAnActorNormalModeCannotSeeIsA404"),
			// step 23.4: the entry ranking
			Map.entry("POST /api/ranking/rounds", ME + "theRankingInNormalModeNeverPicksCountsOrAcceptsAHiddenEntry," + ME
					+ "residualRisk8AFullModeRoundMovesTheScoreOfAVisibleEntry,"
					+ "com.pmdb.controller.RankingApiTest#everyRefusedRoundGetsTheSameAnswerAndChangesNothing,"
					+ "com.pmdb.controller.RankingApiTest#aRoundWhoseEntryLeftThePoolSinceThePickIsRefused"),
			// step 28.2: collections and their child links (28.3a: hidden and normal collections kept apart)
			Map.entry("POST /api/collections", ME + "theCollectionsListAndPagesShowOnlyWhatNormalModeCanSee," + ME
					+ "aHiddenAndANormalCollectionCanNeverBeLinked"),
			Map.entry("PATCH /api/collections/{id}", ME + "theCollectionsListAndPagesShowOnlyWhatNormalModeCanSee," + ME
					+ "aHiddenAndANormalCollectionCanNeverBeLinked"),
			Map.entry("PUT /api/collections/{id}/children/{childId}", ME
					+ "theCollectionsListAndPagesShowOnlyWhatNormalModeCanSee," + ME
					+ "aHiddenAndANormalCollectionCanNeverBeLinked"),
			Map.entry("DELETE /api/collections/{id}/children/{childId}", ME
					+ "theCollectionsListAndPagesShowOnlyWhatNormalModeCanSee"),
			// step 28.3: delete and the member entries
			Map.entry("DELETE /api/collections/{id}", ME + "everyWriteOnACollectionNormalModeCannotSeeIsA404"),
			Map.entry("PUT /api/collections/{id}/entries/{entryId}", ME
					+ "everyWriteOnACollectionNormalModeCannotSeeIsA404"),
			Map.entry("DELETE /api/collections/{id}/entries/{entryId}", ME
					+ "everyWriteOnACollectionNormalModeCannotSeeIsA404"),
			Map.entry("POST /api/collections/{id}/entries", ME + "everyWriteOnACollectionNormalModeCannotSeeIsA404"),
			// step 30: the shorts of an entry
			Map.entry("POST /api/entries/{id}/shorts",
					"com.pmdb.controller.ShortApiTest#aHiddenEntrysShortsAreA404InNormalModeLikeANonexistentOne"),
			Map.entry("PUT /api/entries/{id}/shorts/order",
					"com.pmdb.controller.ShortApiTest#aHiddenEntrysShortsAreA404InNormalModeLikeANonexistentOne"),
			Map.entry("DELETE /api/entries/{id}/shorts/{shortId}",
					"com.pmdb.controller.ShortApiTest#aHiddenEntrysShortsAreA404InNormalModeLikeANonexistentOne")),
			TestSupplement.WRITE_ENDPOINT_TESTS);

	@Test
	void everyWriteEndpointHasANormalModeLeakTest() throws Exception {
		Set<String> found = new TreeSet<>();
		for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
			for (String pattern : info.getDirectPaths().isEmpty() ? info.getPatternValues() : info.getDirectPaths()) {
				if (!pattern.startsWith("/api/") || pattern.startsWith("/api/auth/")) {
					continue;
				}
				for (RequestMethod method : info.getMethodsCondition().getMethods()) {
					if (method != RequestMethod.GET) {
						found.add(method + " " + pattern);
					}
				}
			}
		}
		assertThat(found).as("write endpoints without an entry in WRITE_ENDPOINT_TESTS (add the normal-mode leak test "
				+ "that covers them and list it)")
			.isSubsetOf(WRITE_ENDPOINT_TESTS.keySet());
		assertThat(WRITE_ENDPOINT_TESTS.keySet()).as("listed endpoints that no longer exist").isSubsetOf(found);
		for (Map.Entry<String, String> e : WRITE_ENDPOINT_TESTS.entrySet()) {
			for (String test : e.getValue().split(",")) {
				String[] parts = test.split("#");
				Class<?> type = Class.forName(parts[0]);
				boolean exists = Arrays.stream(type.getDeclaredMethods())
					.anyMatch(m -> m.getName().equals(parts[1]) && m.isAnnotationPresent(Test.class));
				assertThat(exists).as(e.getKey() + " names the test " + test + ", which doesn't exist").isTrue();
			}
		}
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Full-only endpoints (@FullAccessOnly, docs/architecture.md → "Normal and full build"): for a normal session and
	// without a session they don't exist. Every one of them, with any method and any body, answers exactly like an
	// unknown path: same status, headers and body. A new one fails until it is listed here, so it is a decision.
	// -----------------------------------------------------------------------------------------------------------------

	/** "METHOD pattern" of every endpoint only a full session can use. */
	static final Set<String> FULL_ONLY_ENDPOINTS = Set.of("PATCH /api/tags/{id}", "DELETE /api/tags/{id}", "PATCH /api/genres/{id}",
			"PATCH /api/people/{id}", "PATCH /api/studios/{id}", "PATCH /api/networks/{id}");

	@Autowired
	FullAccessHandlerMapping fullOnlyMappings;

	@Test
	void everyFullOnlyEndpointAnswersOtherSessionsLikeAnUnknownPath() throws Exception {
		Set<String> found = new TreeSet<>();
		for (RequestMappingInfo info : fullOnlyMappings.getHandlerMethods().keySet()) {
			for (String pattern : info.getPatternValues()) {
				info.getMethodsCondition().getMethods().forEach(m -> found.add(m + " " + pattern));
			}
		}
		assertThat(found).as("full-only endpoints (list a new one in FULL_ONLY_ENDPOINTS)")
			.containsExactlyInAnyOrderElementsOf(FULL_ONLY_ENDPOINTS);
		UUID crime = jdbc.queryForObject("select id from tag where name = 'crime'", UUID.class);
		List<HttpMethod> methods = List.of(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.POST, HttpMethod.PUT,
				HttpMethod.PATCH, HttpMethod.DELETE, HttpMethod.OPTIONS);
		for (String endpoint : found) {
			String pattern = endpoint.substring(endpoint.indexOf(' ') + 1);
			for (UUID id : List.of(crime, hiddenTag, hiddenGenre, hiddenActor, onlyOnHiddenActor, hiddenStudio,
					hiddenNetwork, UUID.randomUUID())) {
				String url = pattern.replace("{id}", id.toString());
				String unknown = "/api/zz-unknown/" + id;
				for (HttpMethod method : methods) {
					for (String body : Arrays.asList(null, "{\"hidden\":true}", "{\"hidden\":\"x\"}", "{\"hidden\":")) {
						for (Cookie session : Arrays.asList(normal, null)) {
							assertThat(EntryApi.whole(api.send(session, method, url, body)))
								.as(method + " " + url + " " + body + (session == null ? " without a session" : ""))
								.isEqualTo(EntryApi.whole(api.send(session, method, unknown, body)));
						}
					}
				}
			}
		}
		// nothing changed, and a full session does reach them
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from genre where hidden", Integer.class)).isEqualTo(1);
		assertThat(patchLabel(full, "tags", crime, "{}").getStatus()).isEqualTo(200);
		assertThat(patchLabel(full, "genres", hiddenGenre, "{}").getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from person where hidden", Integer.class)).isEqualTo(1);
		assertThat(patchLabel(full, "people", hiddenActor, "{}").getStatus()).isEqualTo(200);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "the hidden property is left out of DTOs (separate DTO mapping, not just a null value)"
	// (also EntryDtoTest.normalDtoTypesHaveNoHiddenPropertyAtAll, FieldControllerTest)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void writeResponsesInNormalModeHaveNoHiddenProperty() throws Exception {
		assertNoTrace("create", api.create(normal, movie("New").with("hidden", true)));
		assertNoTrace("update", api.update(normal, visibleMovie, body().known("title", "Heat 2").with("hidden", true)));
		UUID trashed = api.createId(normal, movie("Bye"));
		api.delete(normal, "/api/entries/" + trashed);
		assertNoTrace("restore", api.post(normal, "/api/trash/" + trashed + "/restore"));
		// watch tracking writes (the watch DTOs have no hidden property either)
		assertNoTrace("log a viewing", api.post(normal, "/api/entries/" + visibleMovie + "/watch-events"));
		assertNoTrace("watch events", api.get(normal, "/api/entries/" + visibleMovie + "/watch-events"));
		UUID visibleSeries = api.createId(normal, series("Lost"));
		assertNoTrace("start a watchthrough", api.post(normal, "/api/entries/" + visibleSeries + "/watchthroughs"));
		assertNoTrace("watchthroughs", api.get(normal, "/api/entries/" + visibleSeries + "/watchthroughs"));
		assertNoTrace("continue watching", api.get(normal, "/api/continue-watching"));
		assertThat(jdbc.queryForObject("select count(*) from entry where hidden and title not like ?", Integer.class,
				SECRET + "%")).as("nothing became hidden").isZero();
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isEqualTo(1);
	}

	/**
	 * Requests carry {@code hidden} as a raw value that only full mode reads: in normal mode any value, even a malformed
	 * one, is ignored exactly like an unknown property (a 400 would reveal that the property exists). (The label
	 * endpoints, whose only property is {@code hidden}, don't exist in normal mode at all; see above.)
	 */
	@Test
	void anyHiddenValueInNormalModeRequestsIsIgnoredLikeAnUnknownProperty() throws Exception {
		for (String value : List.of("true", "\"garbage\"", "42", "{\"a\":1}", "null")) {
			MockHttpServletResponse entry = mvc
				.perform(patch("/api/entries/" + visibleMovie).cookie(normal)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"hidden\":" + value + "}"))
				.andReturn()
				.getResponse();
			assertThat(entry.getStatus()).as(value).isEqualTo(200);
			assertNoTrace("entry patch " + value, entry);
		}
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select hidden from entry where id = ?", Boolean.class, visibleMovie)).isFalse();
	}

	@Test
	void fullModeResponsesDoCarryTheHiddenProperty() throws Exception {
		assertThat(read(api.entry(full, hiddenMovie)).get("hidden").asBoolean()).isTrue();
		assertThat(read(api.get(full, "/api/entries")).get("total").asLong()).isEqualTo(3);
		assertThat(api.get(full, "/api/tags").getContentAsString()).contains(SECRET);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "the hide toggle, filter and icon are not rendered in the UI, and are not even in the code the browser
	// loads" (frontend: the build check scripts/check-build.mjs and the specs of both builds; serving:
	// FrontendServingTest). Backend part: the hidden list filter doesn't exist in normal mode; any value is ignored like
	// an unknown parameter.
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theHiddenListFilterIsIgnoredInNormalMode() throws Exception {
		List<String> plain = EntryApi.whole(api.get(normal, "/api/entries"));
		for (String value : List.of("true", "false", "yes", "garbage", "")) {
			MockHttpServletResponse r = api.get(normal, "/api/entries?hidden=" + value);
			assertThat(r.getStatus()).isEqualTo(200);
			assertThat(EntryApi.whole(r)).as(value).isEqualTo(plain);
		}
		assertThat(EntryControllerTestAccess.titles(read(api.get(full, "/api/entries?hidden=true"))))
			.allMatch(t -> t.startsWith(SECRET));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The API surface (step 12.6, docs/architecture.md → "Normal and full build"): every parameter, property, field and
	// filter that only means something in full mode answers a normal session exactly like a name that doesn't exist:
	// same status, headers and body (a field key the client sent is echoed as the client sent it, like any key).
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void fullOnlyNamesAnswerNormalModeExactlyLikeUnknownNames() throws Exception {
		record Pair(String what, MockHttpServletResponse fullOnly, MockHttpServletResponse unknown) {
		}
		List<Pair> pairs = new ArrayList<>();
		for (String value : List.of("true", "false", "x", "")) {
			pairs.add(new Pair("list ?hidden=" + value, api.get(normal, "/api/entries?hidden=" + value),
					api.get(normal, "/api/entries?zzunknown=" + value)));
			// next to a parameter that does fail: the error names only that one
			pairs.add(new Pair("list ?hidden=" + value + " with a bad size",
					api.get(normal, "/api/entries?size=abc&hidden=" + value),
					api.get(normal, "/api/entries?size=abc&zzunknown=" + value)));
		}
		pairs.add(new Pair("tasks ?field=", api.get(normal, "/api/tasks?field=hidden"),
				api.get(normal, "/api/tasks?field=zzunknown")));
		for (String name : List.of("filter", "sort")) {
			String body = name.equals("filter") ? "{\"filter\":{\"field\":\"%s\",\"cmp\":\"EQ\",\"value\":true}}"
					: "{\"sort\":[{\"field\":\"%s\",\"dir\":\"ASC\"}]}";
			pairs.add(new Pair("search " + name,
					api.send(normal, HttpMethod.POST, "/api/entries/search", body.formatted("hidden")),
					api.send(normal, HttpMethod.POST, "/api/entries/search", body.formatted("zzunknown"))));
		}
		String saved = "{\"name\":\"s\",\"filter\":{\"field\":\"%s\",\"cmp\":\"EQ\",\"value\":true}}";
		pairs.add(new Pair("saved search", api.send(normal, HttpMethod.POST, "/api/saved-searches", saved.formatted("hidden")),
				api.send(normal, HttpMethod.POST, "/api/saved-searches", saved.formatted("zzunknown"))));
		// a create that fails anyway: hidden (even malformed) is not one of the reasons
		String invalid = "{\"type\":\"MOVIE\",\"%s\":\"x\"}";
		pairs.add(new Pair("invalid create", api.send(normal, HttpMethod.POST, "/api/entries", invalid.formatted("hidden")),
				api.send(normal, HttpMethod.POST, "/api/entries", invalid.formatted("zzunknown"))));
		String file = "{\"version\":1,\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Ronin 3\",\"%s\":\"x\","
				+ "\"tags\":[{\"name\":\"t\",\"%s\":\"x\"}]}]}";
		pairs.add(new Pair("import preview",
				api.send(normal, HttpMethod.POST, "/api/import/preview", file.formatted("hidden", "hidden")),
				api.send(normal, HttpMethod.POST, "/api/import/preview", file.formatted("zzunknown", "zzunknown"))));
		for (Pair p : pairs) {
			assertThat(EntryApi.whole(p.fullOnly())).as(p.what()).isEqualTo(EntryApi.whole(p.unknown()));
		}
		assertThat(pairs.stream().map(p -> p.fullOnly().getStatus())).as("the calls really ran")
			.contains(200, 400);
		// a field key in unknownFields comes back as the client sent it, with the same message
		String marker = "{\"unknownFields\":[\"%s\"]}";
		MockHttpServletResponse withHidden = api.send(normal, HttpMethod.PATCH, "/api/entries/" + visibleMovie,
				marker.formatted("hidden"));
		MockHttpServletResponse withUnknown = api.send(normal, HttpMethod.PATCH, "/api/entries/" + visibleMovie,
				marker.formatted("zzunknown"));
		assertThat(withHidden.getStatus()).isEqualTo(400).isEqualTo(withUnknown.getStatus());
		assertThat(withHidden.getContentAsString().replace("hidden", "zzunknown"))
			.isEqualTo(withUnknown.getContentAsString());
		assertThat(jdbc.queryForObject("select count(*) from entry where hidden", Integer.class)).isEqualTo(3);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "a hidden entry returns 404, never 403"
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void everyOperationOnAHiddenEntryIsA404LikeANonexistentOne() throws Exception {
		UUID none = UUID.randomUUID();
		record Call(String name, MockHttpServletResponse hidden, MockHttpServletResponse missing) {
		}
		List<Call> calls = List.of(
				new Call("get", api.entry(normal, hiddenMovie), api.entry(normal, none)),
				new Call("update", api.update(normal, hiddenMovie, body().known("title", "x")),
						api.update(normal, none, body().known("title", "x"))),
				new Call("complete a task", completeTask(normal, hiddenMovie), completeTask(normal, none)),
				new Call("delete", api.delete(normal, "/api/entries/" + hiddenMovie),
						api.delete(normal, "/api/entries/" + none)),
				new Call("restore", api.post(normal, "/api/trash/" + hiddenTrashed + "/restore"),
						api.post(normal, "/api/trash/" + none + "/restore")),
				new Call("delete permanently", api.delete(normal, "/api/trash/" + hiddenTrashed),
						api.delete(normal, "/api/trash/" + none)));
		for (Call c : calls) {
			assertThat(c.hidden().getStatus()).as(c.name()).isEqualTo(404).isEqualTo(c.missing().getStatus());
			assertThat(c.hidden().getContentAsString()).as(c.name()).isEqualTo(c.missing().getContentAsString());
			assertThat(c.hidden().getHeaderNames()).as(c.name())
				.containsExactlyInAnyOrderElementsOf(c.missing().getHeaderNames());
		}
		// nothing changed
		assertThat(jdbc.queryForObject("select count(*) from entry where title like ?", Integer.class, SECRET + "%"))
			.isEqualTo(3);
		assertThat(jdbc.queryForObject("select deleted_at from entry where id = ?", Object.class, hiddenMovie)).isNull();
	}

	private MockHttpServletResponse completeTask(Cookie session, UUID id) throws Exception {
		return api.send(session, HttpMethod.PATCH, "/api/entries/" + id + "/fields",
				body().known("description", "x").json());
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Tasks (plan.md: "Hidden filtering applies to tasks automatically"; the verification list: "this includes tasks")
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void tasksInNormalModeShowNoTraceOfHiddenData() throws Exception {
		// every entry gets a task: the hidden ones and the visible one miss their description
		for (UUID id : List.of(visibleMovie, hiddenMovie, hiddenSeries)) {
			assertThat(api.update(full, id, body().missing("description")).getStatus()).isEqualTo(200);
		}
		for (String q : List.of("", "?field=description", "?field=status", "?page=1&size=1", "?field=hidden")) {
			assertNoTrace("tasks" + q, api.get(normal, "/api/tasks" + q));
		}
		var inbox = read(api.get(normal, "/api/tasks"));
		assertThat(inbox.get("total").asLong()).isEqualTo(1);
		assertThat(inbox.get("fields").toString()).isEqualTo("[{\"key\":\"description\",\"count\":1}]");
		assertThat(read(api.get(normal, "/api/tasks?page=1&size=1")).get("items")).isEmpty();
		// the top bar's badge (step 17) is this total from a one-item page: a hidden entry with open tasks is not counted
		assertThat(read(api.get(normal, "/api/tasks?size=1")).get("total").asLong()).isEqualTo(1);
		assertThat(read(api.get(full, "/api/tasks?size=1")).get("total").asLong()).isEqualTo(3);
		// "hidden" as a field filter is rejected exactly like a field that doesn't exist
		assertThat(api.get(normal, "/api/tasks?field=hidden").getContentAsString())
			.isEqualTo(api.get(normal, "/api/tasks?field=nope").getContentAsString());
		// full mode sees all three (the trashed one never)
		assertThat(read(api.get(full, "/api/tasks")).get("total").asLong()).isEqualTo(3);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "totals and pagination counts exclude hidden entries"
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void totalsAndPagesCountOnlyVisibleEntries() throws Exception {
		assertThat(read(api.get(normal, "/api/entries")).get("total").asLong()).isEqualTo(1);
		assertThat(read(api.get(normal, "/api/entries?filter=WATCHED")).get("total").asLong()).isEqualTo(1);
		assertThat(read(api.get(normal, "/api/entries?filter=WATCHLIST")).get("total").asLong()).isZero();
		assertThat(read(api.get(normal, "/api/entries?type=SERIES")).get("total").asLong()).isZero();
		assertThat(read(api.get(normal, "/api/trash")).get("total").asLong()).isEqualTo(1);
		// page 2 of size 1 is empty: no gap where a hidden entry would be
		assertThat(read(api.get(normal, "/api/entries?size=1&page=1")).get("items")).isEmpty();
		assertThat(read(api.get(full, "/api/entries")).get("total").asLong()).isEqualTo(3);
		assertThat(read(api.get(full, "/api/trash")).get("total").asLong()).isEqualTo(2);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "tag and genre autocomplete only offer values that are visible themselves and used by visible entries"
	// (more cases in LabelTest.autocompleteOffersOnlyVisibleTagsUsedByVisibleEntries)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void autocompleteOffersOnlyVisibleLabelsOfVisibleEntries() throws Exception {
		assertThat(read(api.get(normal, "/api/tags")).toString()).contains("crime").doesNotContain(SECRET);
		assertThat(read(api.get(normal, "/api/genres")).toString()).contains("Drama").doesNotContain(SECRET);
		assertThat(read(api.get(normal, "/api/tags?q=" + SECRET))).isEmpty();
		// step 21: studios and networks like genres
		assertThat(read(api.get(normal, "/api/studios")).findValuesAsString("name")).containsExactly("Regency Enterprises");
		assertThat(read(api.get(normal, "/api/networks")).findValuesAsString("name")).containsExactly("HBO");
		assertThat(read(api.get(normal, "/api/studios?q=" + SECRET))).isEmpty();
		assertThat(read(api.get(full, "/api/studios?q=" + SECRET))).hasSize(3);
	}

	/**
	 * Step 21 (plan.md Feature 12 → "Hidden mode"): hidden studios and networks never appear in an entry, a normal-mode
	 * edit keeps their links, and a name like a hidden one creates a separate visible label (like genres).
	 */
	@Test
	void hiddenStudiosAndNetworksNeverAppearAndNormalModeEditsKeepTheirLinks() throws Exception {
		JsonNode movie = read(api.entry(normal, visibleMovie));
		assertNoTrace("movie", api.entry(normal, visibleMovie));
		assertThat(movie.get("studios").findValuesAsString("name")).containsExactly("Regency Enterprises");
		assertThat(movie.get("networks").findValuesAsString("name")).containsExactly("HBO");
		UUID visibleSeries = api.createId(normal, series("The Wire"));
		jdbc.update("update entry_network set entry_id = ? where entry_id = ?", visibleSeries, visibleMovie);
		assertNoTrace("series", api.entry(normal, visibleSeries));
		assertThat(read(api.entry(normal, visibleSeries)).get("networks").findValuesAsString("name")).containsExactly("HBO");
		// an entry whose only studio is hidden has no studio in normal mode
		jdbc.update("delete from entry_studio where entry_id = ? and studio_id <> ?", visibleMovie, hiddenStudio);
		assertThat(read(api.entry(normal, visibleMovie)).get("fieldStates").get("studio").asString()).isEqualTo("MISSING");
		assertThat(read(api.entry(full, visibleMovie)).get("fieldStates").get("studio").asString()).isEqualTo("KNOWN");

		MockHttpServletResponse r = api.update(normal, visibleMovie, body().known("studio", List.of("Warner Bros.")));
		assertThat(r.getStatus()).isEqualTo(200);
		assertNoTrace("update", r);
		assertThat(read(r).get("studios").findValuesAsString("name")).containsExactly("Warner Bros.");
		r = api.update(normal, visibleSeries, body().known("network", List.of()));
		assertThat(read(r).get("networks")).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from entry_studio where entry_id = ? and studio_id = ?",
				Integer.class, visibleMovie, hiddenStudio)).as("the hidden link stays").isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_network where entry_id = ? and network_id = ?",
				Integer.class, visibleSeries, hiddenNetwork)).isEqualTo(1);

		// a name like the hidden studio's: a separate visible studio, no error
		r = api.create(normal, movie("Typed studio").known("studio", List.of(SECRET.toUpperCase() + " STUDIO")));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(jdbc.queryForObject("select count(*) from studio where lower(name) = ?", Integer.class,
				SECRET + " studio")).isEqualTo(2);
		// full mode sees both of the movie's studios, the hidden one with its flag
		assertThat(read(api.entry(full, visibleMovie)).get("studios").findValuesAsString("hidden")).contains("true");
	}

	/** Step 21: residual risk 6 for studios and networks, exactly like genres. */
	@Test
	void residualRisk6LinkingAStudioOrNetworkOnlyHiddenOrTrashedEntriesCarryGivesItsSpelling() throws Exception {
		MockHttpServletResponse r = api.create(normal, series("Typed labels")
			.known("studio", List.of((SECRET + " only-trashed-studio").toUpperCase()))
			.known("network", List.of((SECRET + " only-hidden-network").toUpperCase())));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(read(r).get("studios").findValuesAsString("name")).containsExactly(SECRET + " only-trashed-studio");
		assertThat(read(r).get("networks").findValuesAsString("name")).containsExactly(SECRET + " only-hidden-network");
		assertThat(jdbc.queryForObject("select count(*) from studio where lower(name) = ?", Integer.class,
				SECRET + " only-trashed-studio")).isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "hidden genres and tags never appear in entries, lists, search results or the preview; creating a tag
	// with the same name as a hidden one succeeds normally" (search: theSearchInNormalMode..., preview: TmdbApiTest; more in LabelTest)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void hiddenLabelsNeverAppearAndTheirNamesCanBeReused() throws Exception {
		assertNoTrace("entry", api.entry(normal, visibleMovie));
		assertThat(read(api.entry(normal, visibleMovie)).get("tags").toString()).contains("crime");
		MockHttpServletResponse r = api.create(normal, movie("Ronin 2").known("tag", List.of(SECRET + " tag"))
			.known("genre", List.of(SECRET + " genre")));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(jdbc.queryForObject("select count(*) from tag where name = ?", Integer.class, SECRET + " tag"))
			.isEqualTo(2);
		// a normal-mode edit keeps the hidden links
		api.update(normal, visibleMovie, body().known("tag", List.of("other")).known("genre", List.of("Drama")));
		assertThat(jdbc.queryForObject("select count(*) from entry_tag where entry_id = ? and tag_id = ?",
				Integer.class, visibleMovie, hiddenTag)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry_genre where entry_id = ? and genre_id = ?",
				Integer.class, visibleMovie, hiddenGenre)).isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Not a checklist item but its documented exception: plan.md Feature 3, residual risk 6 (review R34, accepted by
	// the user 2026-11-20). Names link ignoring case, and an existing label keeps its spelling, also when only hidden or
	// trashed entries use it (autocomplete never offers it). Normal mode then gets that spelling back instead of its
	// own. Import: ExportImportTest, TMDB genres: TmdbGenreLinkingTest.
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void residualRisk6LinkingANameOnlyHiddenOrTrashedEntriesUseGivesItsExistingSpelling() throws Exception {
		// the seed's visible-flagged tag that only the hidden movie carries
		String tag = SECRET + " only-hidden-entry";
		assertThat(read(api.get(normal, "/api/tags?q=" + SECRET))).as("not offered").isEmpty();
		MockHttpServletResponse r = api.create(normal, movie("Typed tag").known("tag", List.of(tag.toUpperCase())));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(read(r).get("tags").findValuesAsString("name")).as("the existing spelling, not the typed one")
			.containsExactly(tag);

		// a visible-flagged genre only a hidden entry in the trash carries
		String genre = SECRET + " only-trashed-entry";
		UUID trashed = api.createId(full, movie(SECRET + " trashed 2").with("hidden", true).known("genre", List.of(genre)));
		assertThat(api.delete(full, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		r = api.create(normal, movie("Typed genre").known("genre", List.of(genre.toUpperCase())));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(read(r).get("genres").findValuesAsString("name")).containsExactly(genre);

		// control: a name nobody uses keeps the typed spelling
		r = api.create(normal, movie("Typed new").known("tag", List.of("Brand-New TAG")));
		assertThat(read(r).get("tags").findValuesAsString("name")).containsExactly("Brand-New TAG");

		// still one label each: the name was linked, nothing new was created
		assertThat(jdbc.queryForObject("select count(*) from tag where lower(name) = ?", Integer.class, tag))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from genre where lower(name) = ?", Integer.class, genre))
			.isEqualTo(1);
	}

	/**
	 * Step 15: the composer's version of residual risk 6 (plan.md → Feature 3). Names are unique ignoring case and
	 * composers have no hidden flag, so a typed name (or a TMDB person id) of a composer only a hidden entry names links
	 * that row, and the entry shows its existing spelling; never a second row, never an error.
	 */
	@Test
	void residualRisk6LinkingAComposerOnlyHiddenEntriesUseGivesItsSpelling() throws Exception {
		String composer = SECRET + " composer";
		assertThat(read(api.get(normal, "/api/composers?q=" + SECRET))).as("not offered").isEmpty();
		MockHttpServletResponse r = api.create(normal, movie("Typed composer").known("composer", composer.toUpperCase()));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(read(r).get("composer").asString()).as("the existing spelling, not the typed one").isEqualTo(composer);
		// the update links it the same way
		UUID other = api.createId(normal, movie("Other"));
		r = api.update(normal, other, EntryApi.body().known("composer", "  " + composer.toUpperCase() + " "));
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(read(r).get("composer").asString()).isEqualTo(composer);
		assertThat(jdbc.queryForObject("select count(*) from composer where lower(name) = ?", Integer.class, composer))
			.isEqualTo(1);
		// control: a new name keeps the typed spelling
		r = api.update(normal, other, EntryApi.body().known("composer", "Brand-New COMPOSER"));
		assertThat(read(r).get("composer").asString()).isEqualTo("Brand-New COMPOSER");
	}

	/**
	 * Step 20: residual risk 6 for directors and creators (plan.md → Feature 3, Feature 11). Names are unique ignoring
	 * case and filmmakers have no hidden flag, so a typed name of a filmmaker only a hidden entry names links that row,
	 * and the entry shows its existing spelling; never a second row, never an error.
	 */
	@Test
	void residualRisk6LinkingADirectorOrCreatorOnlyHiddenEntriesNameGivesItsSpelling() throws Exception {
		String director = SECRET + " director";
		String creator = SECRET + " creator";
		assertThat(read(api.get(normal, "/api/filmmakers?q=" + SECRET))).as("not offered").isEmpty();
		MockHttpServletResponse r = api.create(normal,
				movie("Typed director").known("director", List.of(director.toUpperCase(), "Someone New")));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(read(r).get("directors").toString()).as("the existing spelling, not the typed one")
			.isEqualTo("[\"" + director + "\",\"Someone New\"]");
		// a creator only the hidden series names is the same row for a movie's director, and the update links it too
		UUID other = api.createId(normal, series("Other"));
		r = api.update(normal, other, EntryApi.body().known("creator", List.of("  " + creator.toUpperCase() + " ")));
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(read(r).get("creators").toString()).isEqualTo("[\"" + creator + "\"]");
		assertThat(jdbc.queryForObject("select count(*) from filmmaker where lower(name) in (?, ?)", Integer.class,
				director, creator))
			.isEqualTo(2);
		// control: a new name keeps the typed spelling
		r = api.update(normal, other, EntryApi.body().known("creator", List.of("Brand-New CREATOR")));
		assertThat(read(r).get("creators").toString()).isEqualTo("[\"Brand-New CREATOR\"]");

		// TMDB ids (tmdbDirectorIds / tmdbCreatorIds) link by TMDB person id the same way: Kubrick (240, Dr.
		// Strangelove 935) and Craig Mazin (35796, The Last of Us 100088) as only the hidden entries name them
		jdbc.update("insert into filmmaker (id, name, tmdb_person_id) values (?, ?, 240)", UUID.randomUUID(),
				SECRET + " kubrick");
		jdbc.update("insert into entry_director select ?, id, 1 from filmmaker where tmdb_person_id = 240", hiddenMovie);
		jdbc.update("insert into filmmaker (id, name, tmdb_person_id) values (?, ?, 35796)", UUID.randomUUID(),
				SECRET + " mazin");
		jdbc.update("insert into entry_creator select ?, id, 1 from filmmaker where tmdb_person_id = 35796", hiddenSeries);
		JsonNode strangelove = api.createFromPreview(normal, "MOVIE", 935, Map.of());
		assertThat(strangelove.get("directors").toString()).isEqualTo("[\"" + SECRET + " kubrick\"]");
		JsonNode lastOfUs = api.createFromPreview(normal, "SERIES", 100088, Map.of());
		assertThat(lastOfUs.get("creators").toString()).isEqualTo("[\"Neil Druckmann\",\"" + SECRET + " mazin\"]");
		UUID show = UUID.fromString(lastOfUs.get("id").asString());
		r = api.update(normal, show, EntryApi.body().with("tmdbCreatorIds", List.of(35796)));
		assertThat(read(r).get("creators").toString()).isEqualTo("[\"" + SECRET + " mazin\"]");
		assertThat(jdbc.queryForObject("select count(*) from filmmaker where tmdb_person_id in (240, 35796)",
				Integer.class))
			.isEqualTo(2);
	}

	/**
	 * Step 20: a director or creator only hidden or trashed entries name doesn't exist in normal mode: not in the
	 * suggestions (search: see the step 20 search test below).
	 */
	@Test
	void filmmakersOnlyHiddenOrTrashedEntriesNameNeverShowInNormalMode() throws Exception {
		assertThat(read(api.get(normal, "/api/filmmakers")).findValuesAsString("name")).containsExactly("Michael Mann");
		assertThat(read(api.get(normal, "/api/filmmakers?q=director"))).isEmpty();
		assertThat(read(api.get(normal, "/api/filmmakers?q=creator"))).isEmpty();
		assertThat(read(api.get(full, "/api/filmmakers")).findValuesAsString("name")).containsExactly("Michael Mann",
				"Trash-only director", SECRET + " creator", SECRET + " director");
		// the visible movie shows its director; the hidden ones are only in full mode
		assertThat(read(api.entry(normal, visibleMovie)).get("directors").toString()).isEqualTo("[\"Michael Mann\"]");
		assertThat(read(api.entry(full, hiddenSeries)).get("creators").toString()).isEqualTo("[\"" + SECRET
				+ " creator\"]");
	}

	/**
	 * Step 20: a search condition on a director or creator only hidden or trashed entries name matches nothing in normal
	 * mode, exactly like a name nobody has; full mode finds the hidden entry.
	 */
	@Test
	void aSearchForAFilmmakerOnlyHiddenOrTrashedEntriesNameFindsNothingInNormalMode() throws Exception {
		for (String[] c : new String[][] { { "director", SECRET + " director" }, { "creator", SECRET + " creator" },
				{ "director", "Trash-only director" } }) {
			MockHttpServletResponse r = search(normal, cond(c[0], "IN", "[\"" + c[1] + "\"]"));
			assertNoTrace(c[0] + " IN " + c[1], r);
			assertThat(r.getContentAsString()).as(c[0] + " IN " + c[1])
				.isEqualTo(search(normal, cond(c[0], "IN", "[\"nonexistent\"]")).getContentAsString());
		}
		assertThat(EntryControllerTestAccess.titles(read(search(normal, cond("director", "HAS_VALUE", null)))))
			.containsExactly("Heat");
		assertThat(read(search(normal, cond("creator", "HAS_VALUE", null))).get("total").asInt()).isZero();
		assertNoTrace("creator IS_MISSING", search(normal, cond("creator", "IS_MISSING", null)));
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("director", "IN", "[\"" + SECRET
				+ " DIRECTOR\"]"))))).containsExactly(SECRET + " movie");
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("creator", "HAS_VALUE", null)))))
			.containsExactly(SECRET + " series");
	}

	/**
	 * Step 15: a composer only hidden or trashed entries name doesn't exist in normal mode: not in the suggestions, and a
	 * search condition on it matches nothing, exactly like a name no composer has.
	 */
	@Test
	void composersOnlyHiddenOrTrashedEntriesNameNeverShowInNormalMode() throws Exception {
		assertThat(read(api.get(normal, "/api/composers")).findValuesAsString("name")).containsExactly("Elliot Goldenthal");
		assertThat(read(api.get(normal, "/api/composers?q=composer"))).isEmpty();
		assertThat(read(api.get(full, "/api/composers")).findValuesAsString("name")).containsExactly("Elliot Goldenthal",
				"Trash-only composer", SECRET + " composer");
		for (String value : List.of("\"" + SECRET + " composer\"", "\"Trash-only composer\"")) {
			for (String cmp : List.of("EQ", "NEQ", "IN")) {
				String v = cmp.equals("IN") ? "[" + value + "]" : value;
				String none = cmp.equals("IN") ? "[\"nonexistent\"]" : "\"nonexistent\"";
				MockHttpServletResponse r = search(normal, cond("composer", cmp, v));
				assertNoTrace("composer " + cmp + " " + value, r);
				assertThat(r.getContentAsString()).as("composer " + cmp + " " + value)
					.isEqualTo(search(normal, cond("composer", cmp, none)).getContentAsString());
			}
		}
		assertThat(EntryControllerTestAccess.titles(read(search(normal, cond("composer", "HAS_VALUE", null)))))
			.containsExactly("Heat");
		MockHttpServletResponse sorted = api.send(normal, HttpMethod.POST, "/api/entries/search",
				"{\"sort\":[{\"field\":\"composer\",\"dir\":\"DESC\"}]}");
		assertThat(sorted.getStatus()).isEqualTo(200);
		assertNoTrace("sort by composer", sorted);
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("composer", "EQ", "\"" + SECRET
				+ " COMPOSER\""))))).containsExactly(SECRET + " movie");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// "Integration test: every GET or search endpoint, called in normal mode with hidden rows seeded, must return none
	// of them" and "hidden genres and tags never appear in ... search results": the search is a POST, so the generic
	// GET test above doesn't reach it. More cases in SearchServiceTest and SearchControllerTest.
	// -----------------------------------------------------------------------------------------------------------------

	private MockHttpServletResponse search(Cookie session, String filter) throws Exception {
		return api.send(session, HttpMethod.POST, "/api/entries/search",
				filter == null ? "{}" : "{\"filter\":" + filter + "}");
	}

	private static String cond(String field, String cmp, String value) {
		return "{\"field\":\"" + field + "\",\"cmp\":\"" + cmp + "\"" + (value == null ? "" : ",\"value\":" + value)
				+ "}";
	}

	/**
	 * Step 21: a hidden studio or network, or one only hidden or trashed entries carry, matches nothing in normal mode,
	 * exactly like a name no studio has (plan.md Feature 12 → "Search").
	 */
	@Test
	void aSearchForAStudioOrNetworkNormalModeCannotSeeMatchesNothing() throws Exception {
		for (String[] field : new String[][] { { "studio", SECRET + " studio" }, { "studio", SECRET + " only-hidden-studio" },
				{ "studio", SECRET + " only-trashed-studio" }, { "network", SECRET + " network" },
				{ "network", SECRET + " only-hidden-network" } }) {
			String value = "\"" + field[1] + "\"";
			for (String cmp : List.of("EQ", "NEQ", "IN")) {
				String v = cmp.equals("IN") ? "[" + value + "]" : value;
				String none = cmp.equals("IN") ? "[\"nonexistent\"]" : "\"nonexistent\"";
				MockHttpServletResponse r = search(normal, cond(field[0], cmp, v));
				assertThat(r.getStatus()).isEqualTo(200);
				assertNoTrace(field[0] + " " + cmp + " " + field[1], r);
				assertThat(r.getContentAsString()).as(field[0] + " " + cmp + " " + field[1])
					.isEqualTo(search(normal, cond(field[0], cmp, none)).getContentAsString());
			}
		}
		assertThat(EntryControllerTestAccess.titles(read(search(normal, cond("studio", "HAS_VALUE", null)))))
			.containsExactly("Heat");
		assertNoTrace("studio IS_MISSING", search(normal, cond("studio", "IS_MISSING", null)));
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("studio", "EQ", "\"" + SECRET
				+ " STUDIO\""))))).containsExactly("Heat");
	}

	@Test
	void theSearchInNormalModeReturnsNoTraceOfHiddenData() throws Exception {
		String secretTag = "\"" + SECRET + " tag\"";
		String secretGenre = "\"" + SECRET + " genre\"";
		List<String> filters = new ArrayList<>(Arrays.asList(null, cond("title", "CONTAINS", "\"" + SECRET + "\""),
				cond("title", "CONTAINS", "\"e\""), cond("tag", "EQ", secretTag),
				cond("tag", "IN", "[" + secretTag + ",\"" + SECRET + " only-hidden-entry\"]"),
				cond("tag", "NEQ", secretTag), cond("tag", "HAS_VALUE", null), cond("tag", "IS_MISSING", null),
				cond("genre", "EQ", secretGenre), cond("genre", "IN", "[" + secretGenre + ",\"Drama\"]"),
				cond("genre", "HAS_VALUE", null), cond("tmdbId", "EQ", "4242"), cond("lastWatched", "HAS_VALUE", null),
				cond("seasonCount", "HAS_VALUE", null), cond("totalEpisodes", "GTE", "1"),
				cond("watchthroughStatus", "EQ", "\"IN_PROGRESS\""), cond("type", "EQ", "\"SERIES\""),
				cond("status", "EQ", "\"WATCHED\""), cond("releaseDate", "IS_UNKNOWN", null),
				"{\"op\":\"OR\",\"children\":[" + cond("tag", "EQ", secretTag) + "," + cond("genre", "EQ", secretGenre)
						+ "," + cond("title", "CONTAINS", "\"" + SECRET + "\"") + "]}"));
		for (String filter : filters) {
			MockHttpServletResponse r = search(normal, filter);
			assertThat(r.getStatus()).as(filter + ": " + r.getContentAsString()).isEqualTo(200);
			assertNoTrace("search " + filter, r);
			var page = read(r);
			assertThat(EntryControllerTestAccess.titles(page)).as(filter).isSubsetOf("Heat");
			assertThat(page.get("total").asLong()).as("total of " + filter).isEqualTo(page.get("items").size());
		}
		// everything visible and live: one entry, counted once
		assertThat(read(search(normal, null)).get("total").asLong()).isEqualTo(1);
		// step 13, D2: an actor normal mode can't see matches nothing, exactly like a name no actor has
		String secretActor = "\"" + SECRET + " actor\"";
		for (String value : List.of(secretActor, "\"" + SECRET + " only-hidden-actor\"", "\"" + SECRET
				+ " only-trashed-actor\"")) {
			for (String cmp : List.of("EQ", "NEQ", "IN")) {
				String v = cmp.equals("IN") ? "[" + value + "]" : value;
				String none = cmp.equals("IN") ? "[\"nonexistent\"]" : "\"nonexistent\"";
				MockHttpServletResponse r = search(normal, cond("actor", cmp, v));
				assertNoTrace("actor " + cmp + " " + value, r);
				assertThat(r.getContentAsString()).as("actor " + cmp + " " + value)
					.isEqualTo(search(normal, cond("actor", cmp, none)).getContentAsString());
			}
		}
		assertThat(read(search(normal, cond("actor", "HAS_VALUE", null))).get("total").asLong())
			.as("the visible movie's only actor is hidden").isZero();
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("actor", "EQ", secretActor)))))
			.containsExactly("Heat");
		// a hidden tag's or genre's name matches nothing, exactly like a name that doesn't exist
		for (String field : List.of("tag", "genre")) {
			String name = field.equals("tag") ? secretTag : secretGenre;
			for (String cmp : List.of("EQ", "NEQ", "IN")) {
				String value = cmp.equals("IN") ? "[" + name + "]" : name;
				String none = cmp.equals("IN") ? "[\"nonexistent\"]" : "\"nonexistent\"";
				assertThat(search(normal, cond(field, cmp, value)).getContentAsString()).as(field + " " + cmp)
					.isEqualTo(search(normal, cond(field, cmp, none)).getContentAsString());
			}
		}
		// the hidden field is unknown, with the error of a field that doesn't exist
		for (String cmp : List.of("EQ", "NEQ", "HAS_VALUE")) {
			MockHttpServletResponse r = search(normal, cond("hidden", cmp, "true"));
			assertThat(r.getStatus()).isEqualTo(400);
			assertNoTrace("hidden " + cmp, r);
			assertThat(r.getContentAsString())
				.isEqualTo(search(normal, cond("nonexistent", cmp, "true")).getContentAsString());
		}
		MockHttpServletResponse sort = api.send(normal, HttpMethod.POST,
				"/api/entries/search", "{\"sort\":[{\"field\":\"hidden\",\"dir\":\"DESC\"}]}");
		assertThat(sort.getStatus()).isEqualTo(400);
		assertNoTrace("sort by hidden", sort);
		// full mode finds the hidden data (never the trash)
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("tag", "EQ", secretTag)))))
			.containsExactly("Heat");
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("title", "CONTAINS", "\"" + SECRET + "\"")))))
			.containsExactlyInAnyOrder(SECRET + " movie", SECRET + " series");
		assertThat(EntryControllerTestAccess.titles(read(search(full, cond("hidden", "EQ", "true")))))
			.containsExactlyInAnyOrder(SECRET + " movie", SECRET + " series");
	}


	// -----------------------------------------------------------------------------------------------------------------
	// Saved searches (step 9.1) belong to the mode that created them: one made in full mode (here on the hidden field and
	// naming a hidden tag) is never listed, deleted or counted in normal mode. More in SavedSearchTest.
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void savedSearchesMadeInFullModeNeverShowUpInNormalMode() throws Exception {
		String onHidden = "{\"name\":\"" + SECRET + " saved\",\"filter\":{\"op\":\"OR\",\"children\":["
				+ cond("hidden", "EQ", "true") + "," + cond("tag", "EQ", "\"" + SECRET + " tag\"") + "]}}";
		MockHttpServletResponse made = api.send(full, HttpMethod.POST, "/api/saved-searches",
				onHidden);
		assertThat(made.getStatus()).isEqualTo(201);
		UUID fullOnly = UUID.fromString(read(made).get("id").asString());
		assertThat(api.send(normal, HttpMethod.POST, "/api/saved-searches",
				"{\"name\":\"plain\"}").getStatus()).isEqualTo(201);

		MockHttpServletResponse list = api.get(normal, "/api/saved-searches");
		assertNoTrace("saved searches", list);
		assertThat(read(list)).hasSize(1);
		assertThat(read(api.get(full, "/api/saved-searches"))).hasSize(2);

		// the same bare 404 as for an id that never existed, and nothing is deleted
		MockHttpServletResponse other = api.delete(normal, "/api/saved-searches/" + fullOnly);
		assertThat(other.getStatus()).isEqualTo(404);
		assertThat(other.getContentAsString()).isEqualTo(api.delete(normal, "/api/saved-searches/" + UUID.randomUUID())
			.getContentAsString());
		assertThat(read(api.get(full, "/api/saved-searches"))).hasSize(2);

		// normal mode can't save one that uses the hidden field, with the error of a field that doesn't exist
		MockHttpServletResponse refused = api.send(normal, HttpMethod.POST,
				"/api/saved-searches", onHidden);
		assertThat(refused.getStatus()).isEqualTo(400);
		assertThat(refused.getContentAsString()).contains("filter.children[0].field");
	}
	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "the duplicate check (title similarity and TMDB id) only sees visible entries, and creating a duplicate
	// of a hidden entry succeeds normally (there is no unique constraint that could fail)". More in DuplicateCheckTest.
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theDuplicateCheckOnlySeesVisibleEntries() throws Exception {
		for (String q : List.of("title=" + SECRET + " movie", "title=" + SECRET, "type=MOVIE&tmdbId=4242",
				"type=SERIES&title=" + SECRET + " series", "title=" + SECRET + " trashed&type=MOVIE&tmdbId=4242")) {
			MockHttpServletResponse r = api.get(normal, "/api/entries/similar?" + q);
			assertThat(r.getStatus()).as(q).isEqualTo(200);
			assertNoTrace(q, r);
			assertThat(r.getContentAsString()).as(q).isEqualTo("[]");
		}
		// the visible entry is found, in the normal shape
		MockHttpServletResponse heat = api.get(normal, "/api/entries/similar?title=Heat&type=MOVIE&tmdbId=949");
		assertNoTrace("similar Heat", heat);
		assertThat(read(heat)).singleElement().satisfies(n -> assertThat(n.get("sameTmdbId").asBoolean()).isTrue());
		// full mode sees the hidden ones
		assertThat(read(api.get(full, "/api/entries/similar?type=MOVIE&tmdbId=4242"))).hasSize(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "TMDB titles flagged adult don't exist" (step 10; fixtures derived from the recordings, see
	// TmdbWireMockConfiguration). More in TmdbAdultTest.
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void tmdbAdultTitlesDoNotExistInNormalMode() throws Exception {
		// full mode adds the adult title once hidden (as pre-ticked) and once visible (unticked)
		assertThat(read(api.get(full, "/api/tmdb/preview?type=MOVIE&tmdbId=990100")).get("hidden").asBoolean())
			.isTrue();
		api.createId(full, movie(SECRET + " adult").with("hidden", true).known("tmdbId", 990100));
		UUID visibleAdult = api.createId(full, movie("Unticked").known("tmdbId", 990100));
		UUID visibleUnknown = api.createId(full, movie("Unknown to TMDB").known("tmdbId", 1));

		for (String type : List.of("MOVIE", "SERIES")) {
			MockHttpServletResponse search = api.get(normal, "/api/tmdb/search?type=" + type + "&query=fake adult");
			assertNoTrace("search " + type, search);
			assertThat(search.getContentAsString()).as(type).doesNotContain("Fake Adult");
		}
		for (String preview : List.of("type=MOVIE&tmdbId=990100", "type=SERIES&tmdbId=990110")) {
			assertSameAnswer(api.get(normal, "/api/tmdb/preview?" + preview),
					api.get(normal, "/api/tmdb/preview?" + preview.replaceAll("tmdbId=\\d+", "tmdbId=1")));
		}
		assertSameAnswer(api.get(normal, "/api/entries/" + visibleAdult + "/tmdb-diff"),
				api.get(normal, "/api/entries/" + visibleUnknown + "/tmdb-diff"));
		assertSameAnswer(api.create(normal, movie("x").known("tmdbId", 990100).with("tmdbGenreIds", List.of(80))),
				api.create(normal, movie("x").known("tmdbId", 1).with("tmdbGenreIds", List.of(80))));
		// a softcore title is previewed, without the full-mode pre-tick
		assertNoTrace("softcore preview", api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=990101"));
		// the hidden one is a hidden entry like any other
		assertNoTrace("similar", api.get(normal, "/api/entries/similar?type=MOVIE&tmdbId=990100"));
		assertNoTrace("list", api.get(normal, "/api/entries"));
	}

	/** Status, every header and the body: the normal-mode answer for an adult title is the one for an unknown id. */
	private static void assertSameAnswer(MockHttpServletResponse adult, MockHttpServletResponse unknown)
			throws Exception {
		assertThat(unknown.getStatus()).isIn(400, 404);
		assertThat(EntryApi.whole(adult)).isEqualTo(EntryApi.whole(unknown));
	}

	@Test
	void creatingADuplicateOfAHiddenEntrySucceedsNormally() throws Exception {
		MockHttpServletResponse r = api.create(normal, movie(SECRET + " movie").known("tmdbId", 4242));
		assertThat(r.getStatus()).isEqualTo(201);
		assertThat(jdbc.queryForObject("select count(*) from entry where tmdb_id = 4242", Integer.class)).isEqualTo(2);
		assertThat(read(api.get(normal, "/api/entries")).get("total").asLong()).isEqualTo(2);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "the trash and JSON export only contain visible entries" (export: step 8; more in TrashTest)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theTrashOnlyContainsVisibleEntriesAndEmptyingItKeepsHiddenOnes() throws Exception {
		MockHttpServletResponse trash = api.get(normal, "/api/trash");
		assertNoTrace("trash", trash);
		assertThat(EntryControllerTestAccess.titles(read(trash))).containsExactly("Ronin");
		assertThat(api.delete(normal, "/api/trash").getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from entry where id = ?", Integer.class, hiddenTrashed))
			.isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist: "/api/fields leaves out the hidden field" (also FieldControllerTest)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void fieldsLeaveOutTheHiddenField() throws Exception {
		assertNoTrace("fields", api.get(normal, "/api/fields"));
		assertThat(api.get(full, "/api/fields").getContentAsString()).contains("\"key\":\"hidden\"");
	}

	/** Computed values of hidden entries (watch data, seasons) are never reachable either. */
	@Test
	void computedDataOfHiddenEntriesStaysHidden() throws Exception {
		assertThat(read(api.entry(full, hiddenSeries)).at("/seasonCount").asInt()).isEqualTo(1);
		assertThat(api.entry(normal, hiddenSeries).getStatus()).isEqualTo(404);
		assertNoTrace("list", api.get(normal, "/api/entries?type=SERIES"));
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Checklist (step 13, Feature 5): "a hidden actor, and an actor that only hidden or trashed entries have a role of,
	// don't exist: they are not in any entry's cast, not in the TMDB preview's or comparison screen's cast (left out
	// before the first 20 are taken), ...; every endpoint that takes a person id answers their id with the bare 404 of
	// an unknown id"; "person DTOs have no hidden property". More in CastTest and CastServiceTest.
	// -----------------------------------------------------------------------------------------------------------------

	/** TMDB's profile photo paths of Al Pacino (hidden actor here) and Henry Rollins in the Heat (949) fixture. */
	private static final String PACINO_PROFILE = "/m8HAAjq1T75JypKk0v1FFQn4ysZ.jpg";

	private static final String ROLLINS_PROFILE = "/2E0cZdoJsdt1Lv4waG3s6fsfJeU.jpg";

	@Test
	void actorsNormalModeCannotSeeAreInNoCastPreviewOrComparisonScreen() throws Exception {
		MockHttpServletResponse heat = api.get(normal, "/api/entries/" + visibleMovie + "/cast");
		assertNoTrace("cast of the visible movie", heat);
		assertThat(read(heat)).as("the hidden actor's role is not listed").isEmpty();
		assertThat(api.get(full, "/api/entries/" + visibleMovie + "/cast").getContentAsString()).contains(SECRET)
			.contains("\"hidden\":true");

		// the TMDB preview and the comparison screen leave out TMDB's Al Pacino (his actor is hidden); still 20
		for (String url : List.of("/api/tmdb/preview?type=MOVIE&tmdbId=949", "/api/entries/" + visibleMovie + "/tmdb-diff")) {
			var normalCast = read(api.get(normal, url)).get("cast");
			assertThat(normalCast).as(url).hasSize(20);
			assertThat(normalCast.findValuesAsString("name")).as(url).doesNotContain("Al Pacino").contains("Henry Rollins");
			assertThat(normalCast.toString()).as(url).doesNotContain(PACINO_CHARACTER);
			// step 18 (U9): the cast carries TMDB's photo path, never the hidden actor's
			assertThat(normalCast.findValuesAsString("profilePath")).as(url)
				.doesNotContain(PACINO_PROFILE)
				.contains(ROLLINS_PROFILE);
			assertThat(normalCast.toString()).as(url).doesNotContain(PACINO_PROFILE);
			var fullCast = read(api.get(full, url)).get("cast");
			assertThat(fullCast.get(0).get("name").asString()).as(url).isEqualTo("Al Pacino");
			assertThat(fullCast.get(0).get("profilePath").asString()).as(url).isEqualTo(PACINO_PROFILE);
		}
		assertThat(api.get(normal, "/api/entries/" + visibleMovie + "/tmdb-diff").getContentAsString())
			.as("no role is attached in normal mode (the hidden actor's role is the entry's only one)")
			.doesNotContain("attachedRoleIds");
		assertThat(api.get(full, "/api/entries/" + visibleMovie + "/tmdb-diff").getContentAsString())
			.contains(PACINO_CHARACTER);
		// a visible-flagged actor only a hidden entry uses is still offered by the preview (TMDB data; nothing local)
		assertThat(read(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=949")).get("cast").get(0).get("name")
			.asString()).isEqualTo("Robert De Niro");
	}

	/**
	 * Decision D1: the person page lists only the live entries the session can see, never a count of others; an actor
	 * normal mode can't see is the bare 404 of an unknown id (the GET discovery above calls the seeded ones too).
	 */
	@Test
	void thePersonPageListsOnlyVisibleEntries() throws Exception {
		UUID actor = person(5576, "Val Kilmer", false, null);
		role(visibleMovie, actor, "Chris");
		role(hiddenMovie, actor, SECRET + " role of a visible actor");
		role(visibleTrashed, actor, SECRET + " trashed role");
		MockHttpServletResponse page = api.get(normal, "/api/people/" + actor + "/entries");
		assertNoTrace("person page", page);
		var json = read(page);
		assertThat(json.at("/person/name").asString()).isEqualTo("Val Kilmer");
		assertThat(json.get("entries")).singleElement()
			.satisfies(e -> assertThat(e.at("/entry/title").asString()).isEqualTo("Heat"));
		assertThat(read(api.get(full, "/api/people/" + actor + "/entries")).get("entries")).hasSize(2);
		for (UUID unseen : List.of(hiddenActor, onlyOnHiddenActor, onlyInTrashActor)) {
			assertThat(EntryApi.whole(api.get(normal, "/api/people/" + unseen + "/entries")))
				.isEqualTo(EntryApi.whole(api.get(normal, "/api/people/" + UUID.randomUUID() + "/entries")));
		}
	}

	/**
	 * Step 22 (Feature 13 → Hidden mode): the Actors page never lists a hidden actor or one only hidden or trashed
	 * entries use, never counts a hidden or trashed entry or names one as {@code latest}, counts only listed actors in
	 * {@code total}, has no {@code hasHiddenEntries} or {@code hidden} property, and ignores {@code hidden=true} (the GET
	 * discovery above calls it with the SAMPLE_QUERY parameters too).
	 */
	@Test
	void theActorsPageListsAndCountsOnlyWhatNormalModeCanSee() throws Exception {
		UUID actor = person(5576, "Val Kilmer", false, null);
		role(visibleMovie, actor, "Chris");
		role(visibleMovie, actor, "Chris again");
		role(hiddenMovie, actor, SECRET + " role of a visible actor");
		role(hiddenSeries, actor, SECRET + " series role of a visible actor");
		role(visibleTrashed, actor, SECRET + " trashed role");
		// the hidden movie is the actor's newest entry in full mode
		jdbc.update("update entry set release_date = date '2024-01-01' where id = ?", hiddenMovie);
		jdbc.update("update entry set release_date = date '1995-12-15' where id = ?", visibleMovie);

		List<String> plain = null;
		for (String query : List.of("", "?sort=entries", "?noPicture=true", "?q=" + SECRET, "?q=kilmer", "?hidden=true",
				"?hidden=true&noPicture=true", "?hidden=x")) {
			MockHttpServletResponse r = api.get(normal, "/api/people/browse" + query);
			assertNoTrace("actors page " + query, r);
			assertThat(r.getStatus()).as(query).isEqualTo(200);
			var page = read(r);
			if (query.contains(SECRET)) {
				assertThat(page.get("items")).as(query).isEmpty();
				assertThat(page.get("total").asInt()).as(query).isZero();
				continue;
			}
			assertThat(page.get("total").asInt()).as(query).isEqualTo(1);
			var item = page.get("items").get(0);
			assertThat(item.at("/person/id").asString()).isEqualTo(actor.toString());
			assertThat(item.get("entryCount").asInt()).as(query).isEqualTo(1);
			assertThat(item.at("/latest/id").asString()).as(query).isEqualTo(visibleMovie.toString());
			assertThat(item.has("hasHiddenEntries")).isFalse();
			assertThat(item.get("person").has("hidden")).isFalse();
			if (query.isEmpty()) {
				plain = EntryApi.whole(r);
			}
			else if (query.startsWith("?hidden")) {
				assertThat(EntryApi.whole(r)).as("hidden=… changes nothing in normal mode: " + query).isEqualTo(plain);
			}
		}

		// full mode: the hidden actor and the one only on hidden entries too, the hidden entries counted and marked
		var everything = read(api.get(full, "/api/people/browse"));
		assertThat(everything.get("total").asInt()).isEqualTo(3);
		assertThat(everything.toString()).doesNotContain("only-trashed-actor");
		for (var item : everything.get("items")) {
			if (item.at("/person/id").asString().equals(actor.toString())) {
				assertThat(item.get("entryCount").asInt()).isEqualTo(3);
				assertThat(item.at("/latest/id").asString()).isEqualTo(hiddenMovie.toString());
				assertThat(item.get("hasHiddenEntries").asBoolean()).isTrue();
			}
		}
		assertThat(read(api.get(full, "/api/people/browse?hidden=true")).get("total").asInt()).isEqualTo(3);
	}

	/**
	 * Review R114 (Feature 13 → Hidden mode): a hidden entry acts on the Actors page even where its count isn't shown,
	 * so the order of {@code sort=entries} and the page an actor lands on come from visible entries only. Val Kilmer
	 * has 1 visible and 2 hidden entries, Tom Sizemore 2 visible ones: normal mode puts Sizemore first, full mode Kilmer.
	 */
	@Test
	void theActorsPageOrdersAndPagesByVisibleEntriesOnly() throws Exception {
		UUID kilmer = person(5576, "Val Kilmer", false, null);
		role(visibleMovie, kilmer, "Chris");
		role(hiddenMovie, kilmer, SECRET + " role of a visible actor");
		role(hiddenSeries, kilmer, SECRET + " series role of a visible actor");
		UUID sizemore = person(3197, "Tom Sizemore", false, null);
		role(visibleMovie, sizemore, "Michael");
		role(api.createId(normal, movie("Strange Days")), sizemore, "Max");

		var sorted = read(api.get(normal, "/api/people/browse?sort=entries"));
		assertThat(sorted.get("total").asInt()).isEqualTo(2);
		assertThat(sorted.get("items").get(0).at("/person/name").asString()).isEqualTo("Tom Sizemore");
		assertThat(sorted.get("items").get(1).at("/person/name").asString()).isEqualTo("Val Kilmer");
		List<UUID> onPage = List.of(sizemore, kilmer);
		for (int page = 0; page < onPage.size(); page++) {
			MockHttpServletResponse r = api.get(normal, "/api/people/browse?sort=entries&size=1&page=" + page);
			assertNoTrace("actors page " + page, r);
			var json = read(r);
			assertThat(json.get("total").asInt()).as("page " + page).isEqualTo(2);
			assertThat(json.get("items")).as("page " + page).hasSize(1);
			assertThat(json.get("items").get(0).at("/person/id").asString()).as("page " + page)
				.isEqualTo(onPage.get(page).toString());
		}

		// full mode counts the hidden entries, so the order turns round
		var everything = read(api.get(full, "/api/people/browse?sort=entries"));
		assertThat(everything.get("items").get(0).at("/person/id").asString()).isEqualTo(kilmer.toString());
		assertThat(everything.get("items").get(1).at("/person/id").asString()).isEqualTo(sizemore.toString());
	}

	/**
	 * Step 25 (Feature 16 → Hidden mode): the actor picture tasks never list or count a hidden actor, or one only hidden
	 * or trashed entries use (all three seeded without a picture), have no {@code hidden} property in normal mode, and
	 * count only the listed actors in {@code total} (the Tasks badge). Full mode lists the hidden actor with
	 * {@code hidden} and the one only hidden entries use, never the one only trashed entries use.
	 */
	@Test
	void theActorPictureTasksListAndCountOnlyWhatNormalModeCanSee() throws Exception {
		jdbc.update("update person set picture_url = null where id = ?", onlyOnHiddenActor);
		UUID actor = person(5576, "Val Kilmer", false, null);
		role(visibleMovie, actor, "Chris");
		role(hiddenMovie, actor, SECRET + " role of a visible actor");
		role(visibleTrashed, actor, SECRET + " trashed role");

		for (String query : List.of("", "?size=1", "?page=0&size=200", "?hidden=true")) {
			MockHttpServletResponse r = api.get(normal, "/api/people/picture-tasks" + query);
			assertNoTrace("picture tasks " + query, r);
			assertThat(r.getStatus()).as(query).isEqualTo(200);
			var page = read(r);
			assertThat(page.get("total").asInt()).as(query).isEqualTo(1);
			var item = page.get("items").get(0);
			assertThat(item.at("/person/id").asString()).isEqualTo(actor.toString());
			assertThat(item.get("entryCount").asInt()).as("the hidden and the trashed entry don't count").isEqualTo(1);
			assertThat(item.get("person").has("hidden")).isFalse();
		}
		assertThat(read(api.get(normal, "/api/people/picture-tasks?page=1&size=1")).get("items")).isEmpty();

		// a full-mode mark on a hidden actor changes nothing normal mode sees
		var before = EntryApi.whole(api.get(normal, "/api/people/picture-tasks"));
		assertThat(api.send(full, HttpMethod.PUT, "/api/people/" + hiddenActor + "/picture-unknown", null).getStatus())
			.isEqualTo(204);
		assertThat(EntryApi.whole(api.get(normal, "/api/people/picture-tasks"))).isEqualTo(before);
		assertThat(api.delete(full, "/api/people/" + hiddenActor + "/picture-unknown").getStatus()).isEqualTo(204);

		// full mode: the hidden actor (marked hidden) and the one only on the hidden movie too, never the trashed one
		var everything = read(api.get(full, "/api/people/picture-tasks"));
		assertThat(everything.get("total").asInt()).isEqualTo(3);
		assertThat(everything.toString()).doesNotContain("only-trashed-actor");
		for (var item : everything.get("items")) {
			String id = item.at("/person/id").asString();
			assertThat(item.at("/person/hidden").asBoolean()).as(id).isEqualTo(id.equals(hiddenActor.toString()));
			if (id.equals(actor.toString())) {
				assertThat(item.get("entryCount").asInt()).isEqualTo(2);
			}
		}
	}

	@Test
	void everyOperationOnAnActorNormalModeCannotSeeIsA404() throws Exception {
		UUID none = UUID.randomUUID();
		String picture = "{\"pictureUrl\":\"https://example.org/new.jpg\"}";
		record Call(String name, MockHttpServletResponse unseen, MockHttpServletResponse missing) {
		}
		List<Call> calls = new ArrayList<>();
		for (String[] role : new String[][] { { visibleMovie.toString(), hiddenActorRole.toString() },
				{ hiddenMovie.toString(), onlyOnHiddenRole.toString() } }) {
			String url = "/api/entries/" + role[0] + "/cast/";
			calls.add(new Call("edit role " + role[1],
					api.send(normal, HttpMethod.PATCH, url + role[1], "{\"character\":\"x\"}"),
					api.send(normal, HttpMethod.PATCH, url + none, "{\"character\":\"x\"}")));
			calls.add(new Call("remove role " + role[1], api.delete(normal, url + role[1]), api.delete(normal, url + none)));
		}
		for (UUID person : List.of(hiddenActor, onlyOnHiddenActor, onlyInTrashActor)) {
			calls.add(new Call("set picture " + person,
					api.send(normal, HttpMethod.PUT, "/api/people/" + person + "/picture", picture),
					api.send(normal, HttpMethod.PUT, "/api/people/" + none + "/picture", picture)));
			calls.add(new Call("remove picture " + person, api.delete(normal, "/api/people/" + person + "/picture"),
					api.delete(normal, "/api/people/" + none + "/picture")));
			// step 25: "Leave empty" and clearing the mark
			calls.add(new Call("mark picture unknown " + person,
					api.send(normal, HttpMethod.PUT, "/api/people/" + person + "/picture-unknown", null),
					api.send(normal, HttpMethod.PUT, "/api/people/" + none + "/picture-unknown", null)));
			calls.add(new Call("clear picture unknown " + person,
					api.delete(normal, "/api/people/" + person + "/picture-unknown"),
					api.delete(normal, "/api/people/" + none + "/picture-unknown")));
		}
		// D4: adding a role to a hidden entry, or by hand with an actor normal mode can't see
		String byName = "{\"person\":{\"name\":\"Someone\"}}";
		calls.add(new Call("add to a hidden entry",
				api.send(normal, HttpMethod.POST, "/api/entries/" + hiddenMovie + "/cast", byName),
				api.send(normal, HttpMethod.POST, "/api/entries/" + none + "/cast", byName)));
		for (Call c : calls) {
			assertThat(c.unseen().getStatus()).as(c.name()).isEqualTo(404);
			assertThat(EntryApi.whole(c.unseen())).as(c.name()).isEqualTo(EntryApi.whole(c.missing()));
		}
		for (UUID person : List.of(hiddenActor, onlyOnHiddenActor, onlyInTrashActor)) {
			MockHttpServletResponse unseen = api.send(normal, HttpMethod.POST, "/api/entries/" + visibleMovie + "/cast",
					"{\"person\":{\"id\":\"" + person + "\"}}");
			assertThat(unseen.getStatus()).isEqualTo(400);
			assertThat(EntryApi.whole(unseen)).as("add " + person)
				.isEqualTo(EntryApi.whole(api.send(normal, HttpMethod.POST, "/api/entries/" + visibleMovie + "/cast",
						"{\"person\":{\"id\":\"" + none + "\"}}")));
		}
		// nothing changed
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isEqualTo(3);
		assertThat(jdbc.queryForObject("select count(*) from entry_cast where character_name = 'x'", Integer.class))
			.isZero();
		assertThat(jdbc.queryForObject("select picture_url from person where id = ?", String.class, onlyOnHiddenActor))
			.contains(SECRET);
		assertThat(jdbc.queryForObject("select count(*) from person where picture_unknown", Integer.class))
			.as("no mark set").isZero();
		// a normal-mode write response never carries hidden
		UUID visibleActor = person(null, "Visible actor", false, null);
		UUID visibleRole = role(visibleMovie, visibleActor, "Plain");
		assertNoTrace("edit a visible role", api.send(normal, HttpMethod.PATCH,
				"/api/entries/" + visibleMovie + "/cast/" + visibleRole, "{\"voice\":true}"));
		assertNoTrace("set a picture",
				api.send(normal, HttpMethod.PUT, "/api/people/" + visibleActor + "/picture", picture));
	}

	/**
	 * R60: the comparison screen's save ({@code PATCH /api/entries/{id}} and {@code /fields} with {@code removeCast}
	 * and {@code addCast}) never touches a hidden actor's role in normal mode and never says it exists: a
	 * {@code removeCast} id of a hidden actor's role (or of a hidden entry's role) changes nothing and answers like an
	 * unknown id; an {@code addCast} pair a hidden actor already has on the entry is skipped silently like any
	 * attached pair (no "already exists"); the comparison screen marks no hidden actor's role as attached.
	 */
	@Test
	void theComparisonScreensSaveNeverTouchesOrRevealsAHiddenActorsRole() throws Exception {
		// the hidden actor (TMDB's Al Pacino) also has TMDB's own character on the visible movie
		UUID hanna = role(visibleMovie, hiddenActor, PACINO_CHARACTER);
		int before = jdbc.queryForObject("select count(*) from entry_cast", Integer.class);

		for (String path : List.of("", "/fields")) {
			String url = "/api/entries/" + visibleMovie + path;
			MockHttpServletResponse removeHidden = api.send(normal, HttpMethod.PATCH, url,
					body().with("removeCast", List.of(hiddenActorRole.toString(), hanna.toString(),
							onlyOnHiddenRole.toString())).json());
			MockHttpServletResponse removeUnknown = api.send(normal, HttpMethod.PATCH, url,
					body().with("removeCast", List.of(UUID.randomUUID().toString())).json());
			assertThat(removeHidden.getStatus()).as(path + removeHidden.getContentAsString()).isEqualTo(200);
			assertThat(removeUnknown.getStatus()).isEqualTo(200);
			assertNoTrace("removeCast " + path, removeHidden);
			assertThat(read(removeHidden).toString().replaceAll("\"updatedAt\":\"[^\"]*\"", ""))
				.as("like an unknown id")
				.isEqualTo(read(removeUnknown).toString().replaceAll("\"updatedAt\":\"[^\"]*\"", ""));

			MockHttpServletResponse duplicate = api.send(normal, HttpMethod.PATCH, url, body().with("addCast",
					List.of(Map.of("tmdbPersonId", 1158, "tmdbCharacter", PACINO_CHARACTER, "character",
							" lt. VINCENT  hanna"))).json());
			assertThat(duplicate.getStatus()).as(duplicate.getContentAsString()).isEqualTo(200);
			assertNoTrace("addCast of a pair the hidden actor has " + path, duplicate);
		}
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).as("nothing removed or added")
			.isEqualTo(before);
		assertThat(read(api.get(normal, "/api/entries/" + visibleMovie + "/cast"))).isEmpty();

		// only full mode sees the hidden actor's role as attached
		assertThat(api.get(normal, "/api/entries/" + visibleMovie + "/tmdb-diff").getContentAsString())
			.doesNotContain("attachedRoleIds")
			.doesNotContain(hanna.toString())
			.doesNotContain(hiddenActorRole.toString());
		assertThat(read(api.get(full, "/api/entries/" + visibleMovie + "/tmdb-diff")).get("cast").get(0).get("roles")
			.get(0)
			.get("attachedRoleIds")
			.toString()).isEqualTo("[\"" + hanna + "\"]");
		// full mode removes it
		assertThat(api.update(full, visibleMovie, body().with("removeCast", List.of(hanna.toString()))).getStatus())
			.isEqualTo(200);
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isEqualTo(before - 1);
	}

	/**
	 * D4's duplicate skip (the user's follow-up of 2026-11-22): adding an actor by hand whose actor + character pair the
	 * entry already has answers 201 with that role and adds nothing. The pair a hidden actor has on the entry (same
	 * character text) never blocks a visible actor's role and is never returned: a person id normal mode can use is
	 * never a hidden actor's, and the role answered is read through the session's filter.
	 */
	@Test
	void addingAPairByHandTwiceNeverRevealsAHiddenActorsRole() throws Exception {
		role(visibleMovie, hiddenActor, PACINO_CHARACTER);
		UUID visibleActor = person(null, "Visible actor", false, null);
		role(visibleMovie, visibleActor, "Plain");
		int before = jdbc.queryForObject("select count(*) from entry_cast", Integer.class);
		String url = "/api/entries/" + visibleMovie + "/cast";
		String pick = "{\"person\":{\"id\":\"" + visibleActor + "\"},\"character\":\"%s\"}";

		MockHttpServletResponse added = api.send(normal, HttpMethod.POST, url, pick.formatted(PACINO_CHARACTER));
		assertThat(added.getStatus()).as("the hidden actor's pair is another actor's").isEqualTo(201);
		assertNoTrace("add the pair a hidden actor has", added);
		MockHttpServletResponse again = api.send(normal, HttpMethod.POST, url, pick.formatted(" lt. VINCENT  hanna"));
		assertThat(again.getStatus()).isEqualTo(201);
		assertNoTrace("add it again", again);
		assertThat(EntryApi.whole(again)).as("the role it already has").isEqualTo(EntryApi.whole(added));
		MockHttpServletResponse plain = api.send(normal, HttpMethod.POST, url, pick.formatted("PLAIN"));
		assertThat(plain.getStatus()).isEqualTo(201);
		assertNoTrace("add a seeded visible pair", plain);
		assertThat(read(plain).at("/person/id").asString()).isEqualTo(visibleActor.toString());
		assertThat(read(plain).get("character").asString()).isEqualTo("Plain");
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).as("one role added")
			.isEqualTo(before + 1);
		assertThat(read(api.get(normal, url))).hasSize(2);
	}

	/**
	 * Residual risk 4 (plan.md Feature 3, approved 2026-11-21): a normal-mode {@code addCast} naming the TMDB role of an
	 * actor that is hidden (the preview never offers it; a hand-made request) links the hidden actor's row, never a
	 * visible duplicate, and the role is never shown: the entry comes back without the role it asked for.
	 */
	@Test
	void residualRisk4AttachingAHiddenActorsTmdbRoleLinksItSilentlyAndNeverShowsIt() throws Exception {
		MockHttpServletResponse created = api.create(normal, movie("Heat again").known("tmdbId", 949)
			.with("addCast", List.of(Map.of("tmdbPersonId", 1158, "tmdbCharacter", PACINO_CHARACTER, "character", "Hanna"))));
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		assertNoTrace("create", created);
		UUID id = UUID.fromString(read(created).get("id").asString());
		assertThat(read(api.get(normal, "/api/entries/" + id + "/cast"))).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from person where tmdb_person_id = 1158", Integer.class))
			.isEqualTo(1);
		assertThat(jdbc.queryForObject("select person_id from entry_cast where entry_id = ?", UUID.class, id))
			.isEqualTo(hiddenActor);
	}

	/**
	 * Residual risk 7 (plan.md Feature 3, accepted by the user 2026-11-21): attaching the TMDB role of a visible-flagged
	 * actor that only hidden or trashed entries use links that actor, which from then on is visible, with its existing
	 * name and the picture full mode gave it. One shared picture per actor for both modes.
	 */
	@Test
	void residualRisk7LinkingAnActorOnlyHiddenOrTrashedEntriesUseGivesItsPicture() throws Exception {
		MockHttpServletResponse created = api.create(normal, movie("Heat again").known("tmdbId", 949)
			.with("addCast", List.of(Map.of("tmdbPersonId", 380, "tmdbCharacter", DE_NIRO_CHARACTER, "character", "McCauley"))));
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		UUID id = UUID.fromString(read(created).get("id").asString());
		var role = read(api.get(normal, "/api/entries/" + id + "/cast")).get(0);
		assertThat(role.at("/person/id").asString()).isEqualTo(onlyOnHiddenActor.toString());
		assertThat(role.at("/person/name").asString()).as("the existing name, not TMDB's").isEqualTo(
				SECRET + " only-hidden-actor");
		assertThat(role.at("/person/pictureUrl").asString()).isEqualTo("https://example.org/" + SECRET + ".jpg");
		assertThat(role.at("/person").has("hidden")).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from person where tmdb_person_id = 380", Integer.class))
			.isEqualTo(1);
		// the hidden entry's role stays hidden
		assertThat(read(api.get(normal, "/api/entries/" + id + "/cast"))).hasSize(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Entry ranking (step 23.4, plan.md → Feature 14 "Endpoints and hidden mode"; ranking-spec.md 15.3). The seed's
	// hidden movie (a watch event) and hidden series (a watchthrough) are eligible in full mode only.
	// -----------------------------------------------------------------------------------------------------------------

	/** The visible movie plus four more visible movies, each with a watch event: normal mode's 5 eligible entries. */
	private List<UUID> fiveVisibleEligible() throws Exception {
		List<UUID> ids = new ArrayList<>(List.of(visibleMovie));
		for (int i = 1; i <= 4; i++) {
			ids.add(api.createId(normal, movie("Ranked " + i)));
		}
		for (UUID id : ids) {
			jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, '2000-01-01')",
					UUID.randomUUID(), id);
		}
		return ids;
	}

	private MockHttpServletResponse submitRound(Cookie session, String token, List<UUID> best) throws Exception {
		StringBuilder json = new StringBuilder("{\"token\":\"" + token + "\",\"places\":[");
		for (int i = 0; i < best.size(); i++) {
			json.append(i == 0 ? "" : ",").append("{\"entry\":\"").append(best.get(i)).append("\",\"place\":")
				.append(i + 1).append('}');
		}
		return api.send(session, HttpMethod.POST, "/api/ranking/rounds", json.append("]}").toString());
	}

	private static List<UUID> roundIds(JsonNode round) {
		List<UUID> ids = new ArrayList<>();
		round.get("entries").forEach(e -> ids.add(UUID.fromString(e.get("id").asString())));
		return ids;
	}

	@Test
	void theRankingInNormalModeNeverPicksCountsOrAcceptsAHiddenEntry() throws Exception {
		List<UUID> visible = fiveVisibleEligible();
		// the visible entries are settled, the hidden ones have no round: no login rounds in normal mode (spec 15.3)
		jdbc.update("update entry set rank_rounds = 6, rank_rd = 80 where not hidden");
		MockHttpServletResponse status = api.get(normal, "/api/ranking/status");
		assertNoTrace("status", status);
		assertThat(read(status).toString()).isEqualTo("{\"needsRounds\":false,\"canRank\":true,\"unranked\":0}");
		assertThat(read(api.get(full, "/api/ranking/status")).toString())
			.isEqualTo("{\"needsRounds\":true,\"canRank\":true,\"unranked\":2}");

		// never picked or sent, not even when asked for
		for (UUID include : List.of(hiddenMovie, hiddenSeries, hiddenTrashed, visibleTrashed)) {
			for (int i = 0; i < 10; i++) {
				MockHttpServletResponse r = api.get(normal, "/api/ranking/round?include=" + include);
				assertNoTrace("round include " + include, r);
				assertThat(roundIds(read(r))).containsExactlyInAnyOrderElementsOf(visible);
			}
		}

		// a full session's round with the hidden movie, and the normal session's own round with a hidden entry swapped
		// in, are refused exactly like garbage
		MockHttpServletResponse garbage = submitRound(normal, "garbage", visible);
		assertNoTrace("garbage", garbage);
		JsonNode fullRound = read(api.get(full, "/api/ranking/round?include=" + hiddenMovie));
		List<UUID> fullIds = roundIds(fullRound);
		assertThat(fullIds).contains(hiddenMovie);
		assertThat(EntryApi.whole(submitRound(normal, fullRound.get("token").asString(), fullIds)))
			.isEqualTo(EntryApi.whole(garbage));
		String token = read(api.get(normal, "/api/ranking/round")).get("token").asString();
		List<UUID> swapped = new ArrayList<>(visible);
		swapped.set(4, hiddenMovie);
		assertThat(EntryApi.whole(submitRound(normal, token, swapped))).isEqualTo(EntryApi.whole(garbage));
		assertThat(jdbc.queryForObject("select count(*) from round_entry", Integer.class)).isZero();
		// the normal session's own round is accepted, and the answer is the same empty 204 a full session gets
		MockHttpServletResponse stored = submitRound(normal, token, visible);
		assertThat(stored.getStatus()).isEqualTo(204);
		assertNoTrace("stored", stored);
		assertThat(jdbc.queryForObject("select count(*) from round_entry r join entry e on e.id = r.entry_id"
				+ " where e.hidden", Integer.class)).isZero();
	}

	/**
	 * Residual risk 8 (plan.md Feature 3, accepted by the user 2026-11-26; ranking-spec.md 15.4): one shared rating for
	 * both modes, so a round done in full mode that contains visible entries moves their normal-mode score. Nothing
	 * identifies the hidden entry; normal mode's scores are still computed against the entries it sees. Step 23.5: the
	 * scores are read where a client reads them, from the normal session's search (sorted by score) and entry pages.
	 */
	/** The percentile a shown score comes from: the default score curve (median 6.0, spread 1.0) undone by bisection. */
	private static double percentileOfScore(double score) {
		double low = 0;
		double high = 1;
		for (int i = 0; i < 200; i++) {
			double mid = (low + high) / 2;
			if (com.pmdb.service.ScoreCurve.score(mid, 6.0, 1.0) < score) {
				low = mid;
			}
			else {
				high = mid;
			}
		}
		return (low + high) / 2;
	}

	@Test
	void residualRisk8AFullModeRoundMovesTheScoreOfAVisibleEntry() throws Exception {
		List<UUID> visible = fiveVisibleEligible();
		for (int i = 0; i < visible.size(); i++) {
			jdbc.update("update entry set rank_rating = ?, rank_rd = 100, rank_rounds = 6 where id = ?", 1900 - 200 * i,
					visible.get(i));
		}
		Map<UUID, JsonNode> before = normalScores();
		assertThat(before.keySet()).containsExactlyInAnyOrderElementsOf(visible);

		// a full-mode round: the hidden movie best, then the others; at least three visible entries are in it
		JsonNode round = read(api.get(full, "/api/ranking/round?include=" + hiddenMovie));
		List<UUID> ids = roundIds(round);
		List<UUID> best = new ArrayList<>(List.of(hiddenMovie));
		ids.stream().filter(id -> !id.equals(hiddenMovie)).forEach(best::add);
		assertThat(submitRound(full, round.get("token").asString(), best).getStatus()).isEqualTo(204);

		Map<UUID, JsonNode> after = normalScores();
		assertThat(after.keySet()).as("normal mode still compares only against what it sees")
			.containsExactlyInAnyOrderElementsOf(visible);
		List<UUID> movedVisible = ids.stream().filter(visible::contains).toList();
		assertThat(movedVisible).hasSizeGreaterThanOrEqualTo(3);
		assertThat(movedVisible).anyMatch(id -> !after.get(id).equals(before.get(id)));
		// they are compared only with each other, never with the hidden movie: their percentiles (the scores taken back
		// through the default score curve, plan.md → Feature 14 "Score") still average 0.5
		assertThat(after.values()
			.stream()
			.mapToDouble(s -> percentileOfScore(s.get("score").asDouble()))
			.average()
			.orElseThrow()).isCloseTo(0.5, org.assertj.core.data.Offset.offset(1e-9));
		for (UUID id : visible) {
			MockHttpServletResponse page = api.entry(normal, id);
			assertNoTrace("entry " + id, page);
			JsonNode entry = read(page);
			for (String property : List.of("score", "certainty", "scoreRange")) {
				assertThat(entry.get(property)).as(property).isEqualTo(after.get(id).get(property));
			}
		}
		// and nothing of the round or the hidden movie shows in normal mode
		assertNoTrace("status", api.get(normal, "/api/ranking/status"));
		assertNoTrace("round", api.get(normal, "/api/ranking/round"));
	}

	/**
	 * Step 23.6 (plan.md → Feature 14 "Export, import and demo"; checklist: "the JSON export only contains visible
	 * entries"): normal mode exports only whole rounds of entries it exports, so a round with a hidden entry (also one
	 * mixed with visible entries) or a trashed one is absent like one that never happened; full mode exports it.
	 * Step 32: a round is never exported in part, and normal mode exports only rounds of 5, so a shortened round (4
	 * visible entries, which may once have had a hidden fifth) is absent too; full mode exports the shortened rounds,
	 * the one with a hidden entry included.
	 */
	@Test
	void theNormalModeExportHasNoRoundWithAHiddenEntry() throws Exception {
		List<UUID> visible = fiveVisibleEligible();
		UUID visibleRound = UUID.randomUUID();
		UUID mixedRound = UUID.randomUUID();
		UUID trashedRound = UUID.randomUUID();
		UUID shortVisibleRound = UUID.randomUUID();
		UUID shortMixedRound = UUID.randomUUID();
		List<List<UUID>> rounds = List.of(visible,
				List.of(visible.get(0), visible.get(1), visible.get(2), visible.get(3), hiddenMovie),
				List.of(visible.get(0), visible.get(1), visible.get(2), hiddenSeries, visibleTrashed),
				visible.subList(1, 5), List.of(visible.get(0), hiddenMovie, visible.get(4)));
		List<UUID> roundIds = List.of(visibleRound, mixedRound, trashedRound, shortVisibleRound, shortMixedRound);
		for (int r = 0; r < rounds.size(); r++) {
			for (int i = 0; i < rounds.get(r).size(); i++) {
				jdbc.update("insert into round_entry (round_id, entry_id, place, submitted_at) values (?, ?, ?, now())",
						roundIds.get(r), rounds.get(r).get(i), i + 1);
			}
		}
		MockHttpServletResponse export = api.get(normal, "/api/export");
		assertNoTrace("export", export);
		assertThat(export.getContentAsString()).doesNotContain(hiddenMovie.toString(), hiddenSeries.toString(),
				mixedRound.toString(), trashedRound.toString(), visibleTrashed.toString(), shortVisibleRound.toString(),
				shortMixedRound.toString());
		assertThat(read(export).get("rounds").findValuesAsString("id")).containsExactly(visibleRound.toString());
		read(export).get("rounds").forEach(round -> assertThat(round.get("places")).hasSize(5));
		assertThat(read(api.get(full, "/api/export")).get("rounds").findValuesAsString("id"))
			.containsExactlyInAnyOrder(visibleRound.toString(), mixedRound.toString(), shortVisibleRound.toString(),
					shortMixedRound.toString());
	}

	/**
	 * Step 32 (plan.md → Feature 14 "Permanent delete and the rounds"): a normal-mode permanent delete (one entry, then
	 * Empty trash) rebuilds the whole ranking, the hidden entries' ratings included, from the rounds left: the deleted
	 * entries' rows leave rounds that mix them with a hidden entry, those rounds are renumbered, and every entry's round
	 * count is its rows. The answers are the plain 204s, and nothing in normal mode shows a trace of the hidden entry or
	 * of the rounds it is in.
	 */
	@Test
	void aNormalModePermanentDeleteRebuildsTheHiddenEntriesRankingUnnoticed() throws Exception {
		List<UUID> visible = fiveVisibleEligible();
		UUID shared = UUID.randomUUID();
		UUID hiddenOnly = UUID.randomUUID();
		List<UUID> first = List.of(visibleTrashed, hiddenMovie, visible.get(0), visible.get(1), visible.get(2));
		List<UUID> second = List.of(hiddenMovie, visible.get(1), visible.get(2), visible.get(3), visible.get(4));
		for (int i = 0; i < 5; i++) {
			jdbc.update("insert into round_entry (round_id, entry_id, place, submitted_at) values (?, ?, ?,"
					+ " '2026-11-01T10:00:00Z')", shared, first.get(i), i + 1);
			jdbc.update("insert into round_entry (round_id, entry_id, place, submitted_at) values (?, ?, ?,"
					+ " '2026-11-01T10:01:00Z')", hiddenOnly, second.get(i), i + 1);
		}
		jdbc.update("update entry set rank_rating = 1234.5, rank_rd = 321, rank_rounds = 9");

		MockHttpServletResponse deleted = api.delete(normal, "/api/trash/" + visibleTrashed);
		assertThat(deleted.getStatus()).isEqualTo(204);
		assertThat(deleted.getContentAsString()).isEmpty();
		assertThat(jdbc.queryForList("select place from round_entry where round_id = ? order by place", Integer.class,
				shared)).containsExactly(1, 2, 3, 4);
		assertThat(jdbc.queryForObject("select place from round_entry where round_id = ? and entry_id = ?",
				Integer.class, shared, hiddenMovie)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select rank_rounds from entry where id = ?", Integer.class, hiddenMovie))
			.isEqualTo(2);
		assertThat(jdbc.queryForObject("select rank_rating from entry where id = ?", Double.class, hiddenMovie))
			.as("rebuilt, not the old value")
			.isNotEqualTo(1234.5)
			.isGreaterThan(1500);
		assertEveryRoundCountIsItsRows();

		// Empty trash in normal mode: a visible entry of the hidden entry's other round goes, the hidden one in the trash
		// stays, and the rebuild runs again
		assertThat(api.delete(normal, "/api/entries/" + visible.get(4)).getStatus()).isEqualTo(204);
		MockHttpServletResponse emptied = api.delete(normal, "/api/trash");
		assertThat(emptied.getStatus()).isEqualTo(204);
		assertThat(emptied.getContentAsString()).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from entry where id = ?", Integer.class, hiddenTrashed))
			.isEqualTo(1);
		assertThat(jdbc.queryForList("select place from round_entry where round_id = ? order by place", Integer.class,
				hiddenOnly)).containsExactly(1, 2, 3, 4);
		assertThat(jdbc.queryForObject("select rank_rounds from entry where id = ?", Integer.class, hiddenMovie))
			.isEqualTo(2);
		assertEveryRoundCountIsItsRows();

		for (String url : List.of("/api/export", "/api/ranking/status", "/api/ranking/round", "/api/entries?size=50",
				"/api/trash")) {
			MockHttpServletResponse r = api.get(normal, url);
			assertNoTrace(url, r);
			assertThat(r.getContentAsString()).as(url).doesNotContain(shared.toString(), hiddenOnly.toString());
		}
		assertThat(read(api.get(normal, "/api/export")).get("rounds")).as("both rounds name the hidden movie").isEmpty();
	}

	/** Every entry's {@code rank_rounds} is the number of stored rows naming it (0 and the starting values if none). */
	private void assertEveryRoundCountIsItsRows() {
		assertThat(jdbc.queryForObject("select count(*) from entry e where e.rank_rounds <>"
				+ " (select count(*) from round_entry r where r.entry_id = e.id)", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from entry where rank_rounds = 0"
				+ " and (rank_rating <> 1500 or rank_rd <> 500)", Integer.class)).isZero();
	}

	/**
	 * Step 28 (plan.md → Feature 20 "Export and import"; checklist: "the JSON export only contains visible entries"):
	 * normal mode exports only the collections that exist for it (normal ones with a live visible entry within), with
	 * their parents and live visible members; no hidden collection, no link to one and no hidden member, not even the
	 * visible movie's memberships in hidden collections. A collection whose only entry is in the trash is in neither
	 * export. Full mode exports the hidden tree with its link and members.
	 */
	@Test
	void theNormalModeExportHasNoHiddenCollectionLinkOrMember() throws Exception {
		MockHttpServletResponse r = api.get(normal, "/api/export");
		assertNoTrace("export", r);
		String json = r.getContentAsString();
		for (UUID absent : absentCollections()) {
			assertThat(json).doesNotContain(absent.toString());
		}
		assertThat(json).doesNotContain(hiddenMovie.toString(), hiddenSeries.toString(), visibleTrashed.toString());
		JsonNode exported = read(r).get("collections");
		assertThat(exported.findValuesAsString("id")).containsExactly(phase.toString(), saga.toString(),
				shared.toString());
		for (JsonNode c : exported) {
			assertThat(c.has("hidden")).isFalse();
			assertThat(c.get("entries").toString()).isEqualTo("[\"" + visibleMovie + "\"]");
			String parents = c.get("id").asString().equals(saga.toString()) ? "null" : "[\"" + saga + "\"]";
			assertThat(String.valueOf(c.get("parents"))).as(c.get("name").asString()).isEqualTo(parents);
		}

		JsonNode fullCollections = read(api.get(full, "/api/export")).get("collections");
		assertThat(fullCollections.findValuesAsString("id")).containsExactlyInAnyOrder(phase.toString(),
				saga.toString(), shared.toString(), hiddenTop.toString(), hiddenChild.toString(), hiddenLeaf.toString());
		for (JsonNode c : fullCollections) {
			if (c.get("id").asString().equals(hiddenTop.toString())) {
				assertThat(c.get("hidden").asBoolean()).isTrue();
				assertThat(c.get("entries").toString()).contains(visibleMovie.toString(), hiddenMovie.toString());
			}
			if (c.get("id").asString().equals(hiddenChild.toString())) {
				assertThat(c.get("parents").toString()).isEqualTo("[\"" + hiddenTop + "\"]");
			}
		}
	}

	/**
	 * Normal mode's score, certainty and likely range per entry that has a score, from its search sorted by score (best
	 * first; every entry without a score comes after the scored ones).
	 */
	private Map<UUID, JsonNode> normalScores() throws Exception {
		MockHttpServletResponse r = api.send(normal, HttpMethod.POST, "/api/entries/search",
				"{\"sort\":[{\"field\":\"score\",\"dir\":\"DESC\"}],\"size\":200}");
		assertNoTrace("search by score", r);
		Map<UUID, JsonNode> scores = new java.util.LinkedHashMap<>();
		boolean scoredPart = true;
		for (JsonNode item : read(r).get("items")) {
			if (!item.has("score")) {
				scoredPart = false;
				continue;
			}
			assertThat(scoredPart).as("scored entries come first").isTrue();
			tools.jackson.databind.node.ObjectNode score = tools.jackson.databind.node.JsonNodeFactory.instance
				.objectNode();
			for (String property : List.of("score", "certainty", "scoreRange")) {
				score.set(property, item.get(property));
			}
			scores.put(UUID.fromString(item.get("id").asString()), score);
		}
		return scores;
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Step 28: collections (plan.md → Feature 20, "Hidden mode")
	// -----------------------------------------------------------------------------------------------------------------

	/**
	 * Normal mode lists and shows only the collections that exist for it (not hidden, with a live visible member,
	 * recursively), with their parents, children, entries and counts, exactly as full mode sees a normal collection
	 * (hidden and normal collections are kept apart, so a normal one has no hidden content); every collection it can't
	 * see answers like an unknown id on every collection endpoint, in a path or in a body; a normal-mode {@code hidden}
	 * is ignored.
	 */
	@Test
	void theCollectionsListAndPagesShowOnlyWhatNormalModeCanSee() throws Exception {
		assertNoTrace("collections", api.get(normal, "/api/collections"));
		assertThat(collections.names(normal)).containsExactly("Phase One", "Saga", "Shared");
		JsonNode sagaView = collections.listed(normal, saga);
		assertThat(sagaView.get("memberCount").asInt()).isEqualTo(3);
		assertThat(sagaView.get("childCount").asInt()).isEqualTo(2);
		assertThat(sagaView.get("entryCount").asInt()).isEqualTo(1);
		JsonNode sharedView = collections.listed(normal, shared);
		assertThat(CollectionApi.ids(sharedView.get("parentIds"))).containsExactly(saga.toString());
		assertThat(sharedView.get("topLevel").asBoolean()).isFalse();

		// full mode sees every collection with a live member (not the one whose only entry is in the trash), and a
		// normal collection exactly as normal mode does
		assertThat(collections.names(full)).containsExactlyInAnyOrder("Phase One", "Saga", "Shared", SECRET + " top",
				SECRET + " child", SECRET + " leaf");
		for (UUID id : List.of(saga, phase, shared)) {
			JsonNode inFull = collections.listed(full, id);
			JsonNode inNormal = collections.listed(normal, id);
			for (String property : List.of("memberCount", "childCount", "entryCount", "topLevel", "parentIds",
					"cover")) {
				assertThat(inFull.get(property)).as(property).isEqualTo(inNormal.get(property));
			}
		}

		// the pages
		MockHttpServletResponse sagaPage = collections.get(normal, saga);
		assertNoTrace("saga page", sagaPage);
		JsonNode page = read(sagaPage);
		assertThat(page.get("children").findValuesAsString("name")).containsExactly("Phase One", "Shared");
		assertThat(CollectionApi.ids(page.get("entryIds"))).containsExactly(visibleMovie.toString());
		assertThat(page.get("parents")).isEmpty();
		MockHttpServletResponse sharedPage = collections.get(normal, shared);
		assertNoTrace("shared page", sharedPage);
		assertThat(read(sharedPage).get("parents").findValuesAsString("name")).containsExactly("Saga");

		// every collection normal mode can't see is an unknown id, in a path and in a body
		UUID unknown = UUID.randomUUID();
		for (UUID absent : absentCollections()) {
			String what = "collection " + absent;
			assertThat(EntryApi.whole(collections.get(normal, absent))).as(what)
				.isEqualTo(EntryApi.whole(collections.get(normal, unknown)));
			assertThat(EntryApi.whole(collections.update(normal, absent, CollectionApi.body().with("name", "x"))))
				.as(what)
				.isEqualTo(EntryApi.whole(collections.update(normal, unknown, CollectionApi.body().with("name", "x"))));
			assertThat(EntryApi.whole(collections.addChild(normal, saga, absent))).as(what)
				.isEqualTo(EntryApi.whole(collections.addChild(normal, saga, unknown)));
			assertThat(EntryApi.whole(collections.addChild(normal, absent, phase))).as(what)
				.isEqualTo(EntryApi.whole(collections.addChild(normal, unknown, phase)));
			assertThat(EntryApi.whole(collections.removeChild(normal, saga, absent))).as(what)
				.isEqualTo(EntryApi.whole(collections.removeChild(normal, saga, unknown)));
			assertThat(EntryApi.whole(collections.removeChild(normal, absent, phase))).as(what)
				.isEqualTo(EntryApi.whole(collections.removeChild(normal, unknown, phase)));
			assertThat(EntryApi.whole(collections.create(normal, CollectionApi.named("New", visibleMovie).parents(absent))))
				.as(what)
				.isEqualTo(EntryApi
					.whole(collections.create(normal, CollectionApi.named("New", visibleMovie).parents(unknown))));
			assertThat(EntryApi.whole(collections.create(normal, CollectionApi.named("New").children(absent)))).as(what)
				.isEqualTo(EntryApi.whole(collections.create(normal, CollectionApi.named("New").children(unknown))));
			assertThat(EntryApi.whole(collections.update(normal, phase, CollectionApi.body().parents(absent))))
				.as(what)
				.isEqualTo(EntryApi.whole(collections.update(normal, phase, CollectionApi.body().parents(unknown))));
		}
		for (UUID entry : List.of(hiddenMovie, hiddenSeries, hiddenTrashed)) {
			assertThat(EntryApi.whole(collections.create(normal, CollectionApi.named("New", entry))))
				.isEqualTo(EntryApi.whole(collections.create(normal, CollectionApi.named("New", unknown))));
		}
		// none of that changed anything full mode sees
		assertThat(collections.listed(full, saga).get("childCount").asInt()).isEqualTo(2);
		assertThat(collections.listed(full, hiddenTop).get("childCount").asInt()).isEqualTo(1);
		assertThat(collections.names(full)).hasSize(6);

		// a normal-mode hidden is ignored, whatever its value, on create and on edit
		for (Object value : List.of(true, "x")) {
			MockHttpServletResponse created = collections.create(normal,
					CollectionApi.named("Made in normal mode " + value, visibleMovie).with("hidden", value));
			assertThat(created.getStatus()).isEqualTo(201);
			assertNoTrace("create", created);
			UUID id = UUID.fromString(read(created).get("id").asString());
			assertThat(collections.listed(full, id).get("hidden").asBoolean()).isFalse();
			MockHttpServletResponse edited = collections.update(normal, id, CollectionApi.body().with("hidden", value));
			assertThat(edited.getStatus()).isEqualTo(200);
			assertNoTrace("edit", edited);
			assertThat(collections.listed(full, id).get("hidden").asBoolean()).isFalse();
		}
	}

	/**
	 * Step 28.3a (replaces the residual-risk-10 test; residual risk 10 is closed): a hidden and a normal collection can
	 * never be linked, in any direction and by any write, and a normal collection holds no hidden entry; so every path
	 * from a normal collection runs through normal ones, and a normal-mode loop refusal never involves a hidden
	 * collection.
	 */
	@Test
	void aHiddenAndANormalCollectionCanNeverBeLinked() throws Exception {
		String mixed = "can't be linked: one is hidden and the other is not";
		for (MockHttpServletResponse r : List.of(collections.addChild(full, saga, hiddenTop),
				collections.addChild(full, hiddenTop, saga), collections.addChild(full, phase, hiddenLeaf))) {
			assertThat(r.getStatus()).isEqualTo(400);
			assertThat(read(r).at("/errors/child").asString()).isEqualTo(mixed);
		}
		assertThat(read(collections.update(full, phase, CollectionApi.body().parents(saga, hiddenTop))).get("errors")
			.get("parentIds[1]")
			.asString()).isEqualTo(mixed);
		assertThat(read(collections.update(full, hiddenChild, CollectionApi.body().parents(hiddenTop, saga))).get("errors")
			.get("parentIds[1]")
			.asString()).isEqualTo(mixed);
		assertThat(read(collections.create(full, CollectionApi.named("Normal", visibleMovie).parents(hiddenTop)))
			.get("errors")
			.get("parentIds[0]")
			.asString()).isEqualTo(mixed);
		assertThat(read(collections.create(full,
				CollectionApi.named("Hidden", visibleMovie).children(saga).with("hidden", true))).get("errors")
			.get("childIds[0]")
			.asString()).isEqualTo(mixed);
		// the database refuses it on its own too
		assertThat(jdbc.queryForObject("select count(*) from collection_child l join collection p on p.id = l.parent_id"
				+ " join collection c on c.id = l.child_id where p.hidden <> c.hidden", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from collection_reach r join collection a on a.id = r.ancestor_id"
				+ " join collection d on d.id = r.descendant_id where not a.hidden and d.hidden", Integer.class)).isZero();

		// a loop refused in normal mode runs through normal collections only, which normal mode sees in full
		MockHttpServletResponse loop = collections.addChild(normal, phase, saga);
		assertThat(loop.getStatus()).isEqualTo(400);
		assertNoTrace("loop", loop);
		assertThat(read(loop).at("/errors/child").asString()).isEqualTo("would put the collection inside itself");
		assertThat(collections.names(full)).hasSize(6);
	}

	/**
	 * Step 28.3: a collection's entry list ({@code GET /api/collections/{id}/entries}) in normal mode has only its live
	 * visible direct entries, with the type filter and a total that match the collection's {@code entryCount}; the list
	 * of a collection normal mode can't see answers like an unknown one. The service never puts a hidden entry into a
	 * normal collection (step 28.3a), so the hidden rows are written straight into the table here: should one ever get
	 * there, the reads still filter it.
	 */
	@Test
	void theCollectionEntriesListShowsOnlyVisibleLiveMembers() throws Exception {
		UUID visibleSeries = api.createId(normal, series("Visible series"));
		assertThat(collections.addEntry(normal, saga, visibleSeries).getStatus()).isEqualTo(204);
		for (UUID entry : List.of(hiddenMovie, hiddenSeries, hiddenTrashed, visibleTrashed)) {
			jdbc.update("insert into collection_entry (collection_id, entry_id) values (?, ?)", saga, entry);
		}

		for (String query : List.of("", "type=MOVIE", "type=SERIES", "size=1", "page=1&size=1")) {
			assertNoTrace("saga entries " + query, collections.entries(normal, saga, query));
		}
		JsonNode page = read(collections.entries(normal, saga, ""));
		assertThat(page.get("total").asLong()).isEqualTo(2);
		assertThat(collections.entryTitles(normal, saga, "")).containsExactly("Heat", "Visible series");
		assertThat(collections.entryTitles(normal, saga, "type=MOVIE")).containsExactly("Heat");
		assertThat(collections.entryTitles(normal, saga, "type=SERIES")).containsExactly("Visible series");
		assertThat(read(collections.entries(normal, saga, "type=SERIES")).get("total").asLong()).isEqualTo(1);
		assertThat(collections.listed(normal, saga).get("entryCount").asInt()).isEqualTo(2);
		assertNoTrace("saga page", collections.get(normal, saga));

		// a hidden collection's list holds normal and hidden entries in full mode, never the trashed ones
		assertThat(collections.entryTitles(full, hiddenTop, "")).containsExactly("Heat", SECRET + " movie");

		UUID unknown = UUID.randomUUID();
		for (UUID absent : absentCollections()) {
			assertThat(EntryApi.whole(collections.entries(normal, absent, "type=MOVIE"))).as("collection " + absent)
				.isEqualTo(EntryApi.whole(collections.entries(normal, unknown, "type=MOVIE")));
		}
	}

	/**
	 * Step 28.3: an entry's Collections tab ({@code GET /api/entries/{id}/collections}) lists only the collections that
	 * exist for normal mode; an entry in only collections normal mode can't see answers exactly like one in none, and a
	 * hidden entry like an unknown one.
	 */
	@Test
	void theCollectionsTabLooksTheSameForNoCollectionsAndOnlyHiddenOnes() throws Exception {
		UUID lonely = api.createId(normal, movie("Lonely"));
		UUID kept = api.createId(normal, movie("Kept"));
		// a normal entry may be in hidden collections
		for (UUID holder : List.of(hiddenTop, hiddenChild, hiddenLeaf)) {
			assertThat(collections.addEntry(full, holder, kept).getStatus()).isEqualTo(204);
		}
		assertThat(collections.namesOfEntry(full, kept)).hasSize(3);

		MockHttpServletResponse none = collections.ofEntry(normal, lonely);
		MockHttpServletResponse onlyHidden = collections.ofEntry(normal, kept);
		assertThat(none.getStatus()).isEqualTo(200);
		assertThat(EntryApi.whole(onlyHidden)).isEqualTo(EntryApi.whole(none));
		assertThat(none.getContentAsString()).isEqualTo("[]");

		MockHttpServletResponse heatTab = collections.ofEntry(normal, visibleMovie);
		assertNoTrace("Heat's collections", heatTab);
		assertThat(read(heatTab).findValuesAsString("name")).containsExactly("Phase One", "Saga", "Shared");
		assertThat(collections.namesOfEntry(full, visibleMovie)).hasSize(5);

		UUID unknown = UUID.randomUUID();
		for (UUID entry : List.of(hiddenMovie, hiddenSeries, hiddenTrashed, visibleTrashed)) {
			assertThat(EntryApi.whole(collections.ofEntry(normal, entry))).as("entry " + entry)
				.isEqualTo(EntryApi.whole(collections.ofEntry(normal, unknown)));
		}
	}

	/**
	 * Step 28.3: every member write, the delete and the entry list on a collection normal mode can't see answer like an
	 * unknown collection; a hidden or trashed entry in a member write is an unknown entry (in a path the bare 404, in a
	 * body {@code entryIds[n]}), an absent collection in {@code collectionIds} of the entry create is
	 * {@code collectionIds[n]} like an unknown one; a normal-mode {@code hidden} on such a create is ignored. None of it
	 * changes anything.
	 */
	@Test
	void everyWriteOnACollectionNormalModeCannotSeeIsA404() throws Exception {
		Set<String> before = hiddenCollectionRows();
		UUID unknown = UUID.randomUUID();
		for (UUID absent : absentCollections()) {
			String what = "collection " + absent;
			assertThat(EntryApi.whole(collections.delete(normal, absent))).as(what)
				.isEqualTo(EntryApi.whole(collections.delete(normal, unknown)));
			assertThat(EntryApi.whole(collections.addEntry(normal, absent, visibleMovie))).as(what)
				.isEqualTo(EntryApi.whole(collections.addEntry(normal, unknown, visibleMovie)));
			assertThat(EntryApi.whole(collections.removeEntry(normal, absent, visibleMovie))).as(what)
				.isEqualTo(EntryApi.whole(collections.removeEntry(normal, unknown, visibleMovie)));
			assertThat(EntryApi.whole(collections.addEntries(normal, absent, List.of(visibleMovie)))).as(what)
				.isEqualTo(EntryApi.whole(collections.addEntries(normal, unknown, List.of(visibleMovie))));
			assertThat(EntryApi.whole(api.create(normal, movie("New").with("collectionIds", List.of(absent)))))
				.as(what)
				.isEqualTo(EntryApi.whole(api.create(normal, movie("New").with("collectionIds", List.of(unknown)))));
		}
		for (UUID entry : List.of(hiddenMovie, hiddenSeries, hiddenTrashed)) {
			String what = "entry " + entry;
			assertThat(EntryApi.whole(collections.addEntry(normal, saga, entry))).as(what)
				.isEqualTo(EntryApi.whole(collections.addEntry(normal, saga, unknown)));
			assertThat(EntryApi.whole(collections.removeEntry(normal, saga, entry))).as(what)
				.isEqualTo(EntryApi.whole(collections.removeEntry(normal, saga, unknown)));
			assertThat(EntryApi.whole(collections.addEntries(normal, saga, List.of(visibleMovie, entry)))).as(what)
				.isEqualTo(EntryApi.whole(collections.addEntries(normal, saga, List.of(visibleMovie, unknown))));
		}
		assertThat(hiddenCollectionRows()).isEqualTo(before);
		assertThat(collections.names(full)).hasSize(6);
		assertThat(collections.listed(full, saga).get("entryCount").asInt()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from entry where title = 'New'", Integer.class)).isZero();

		// a normal-mode hidden on a create with collectionIds is ignored: the entry joins Saga, visible
		MockHttpServletResponse created = api.create(normal,
				movie("Joined").with("hidden", true).with("collectionIds", List.of(saga)));
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		assertNoTrace("create with collectionIds", created);
		assertThat(collections.entryTitles(normal, saga, "")).containsExactly("Heat", "Joined");
		assertThat(hiddenCollectionRows()).isEqualTo(before);
	}

	/**
	 * Step 28.3a (the user's rule 3): an empty collection is deleted whichever mode emptied it, so a normal-mode
	 * permanent delete (or Empty trash) of a normal entry that was the only content of a hidden collection deletes that
	 * collection, and the hidden parent it filled alone, while a hidden collection that keeps something stays. Normal
	 * mode can't notice: its answers are the same as for an entry in no hidden collection.
	 */
	@Test
	void aNormalModePermanentDeleteDeletesAHiddenCollectionItEmptiesUnnoticed() throws Exception {
		UUID doomed = api.createId(normal, movie("Doomed"));
		UUID twin = api.createId(normal, movie("Twin"));
		UUID inEmpty = api.createId(normal, movie("In empty"));
		UUID holder = collections.createId(full, CollectionApi.named(SECRET + " holder", doomed).with("hidden", true));
		UUID outer = collections.createId(full, CollectionApi.named(SECRET + " outer").children(holder)
			.with("hidden", true));
		UUID keeps = collections.createId(full,
				CollectionApi.named(SECRET + " keeps", doomed, hiddenMovie).with("hidden", true));
		UUID emptied = collections.createId(full, CollectionApi.named(SECRET + " emptied", inEmpty).with("hidden", true));
		for (UUID entry : List.of(doomed, twin, inEmpty)) {
			assertThat(api.delete(normal, "/api/entries/" + entry).getStatus()).isEqualTo(204);
		}
		String listBefore = EntryApi.whole(api.get(normal, "/api/collections")).toString();

		// the same answers for an entry in hidden collections and one in none
		MockHttpServletResponse deleted = api.delete(normal, "/api/trash/" + doomed);
		assertThat(EntryApi.whole(deleted)).isEqualTo(EntryApi.whole(api.delete(normal, "/api/trash/" + twin)));
		assertThat(EntryApi.whole(api.get(normal, "/api/collections")).toString()).isEqualTo(listBefore);
		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?)", Integer.class, holder, outer))
			.isZero();
		assertThat(collections.entryTitles(full, keeps, "")).containsExactly(SECRET + " movie");

		// Empty trash too
		assertThat(api.delete(normal, "/api/trash").getStatus()).isEqualTo(204);
		assertThat(EntryApi.whole(api.get(normal, "/api/collections")).toString()).isEqualTo(listBefore);
		assertThat(jdbc.queryForObject("select count(*) from collection where id = ?", Integer.class, emptied)).isZero();
		assertThat(collections.names(full)).containsExactlyInAnyOrder("Phase One", "Saga", "Shared", SECRET + " top",
				SECRET + " child", SECRET + " leaf", SECRET + " keeps");
	}

	/**
	 * Step 28.3a: hiding an entry that is in normal collections is full mode's 409 (or its {@code forceHidden});
	 * normal mode can't hide, so its {@code hidden} and {@code forceHidden} change nothing and never answer 409, on the
	 * entry edit and on the task answer.
	 */
	@Test
	void normalModeCanNotHideAnEntryOrForceIt() throws Exception {
		Set<String> before = hiddenCollectionRows();
		String body = EntryApi.body().with("hidden", true).json();
		for (String url : List.of("/api/entries/" + visibleMovie, "/api/entries/" + visibleMovie + "?forceHidden=true",
				"/api/entries/" + visibleMovie + "/fields")) {
			MockHttpServletResponse r = api.send(normal, HttpMethod.PATCH, url, body);
			assertThat(r.getStatus()).as(url).isEqualTo(200);
			assertNoTrace(url, r);
		}
		// a malformed forceHidden answers exactly like a parameter that doesn't exist (step 28.14; the edit's own
		// updatedAt aside)
		String edit = EntryApi.body().with("title", "Heat").json();
		java.util.function.Function<String, String> sent = url -> {
			try {
				return EntryApi.whole(api.send(normal, HttpMethod.PATCH, url, edit))
					.toString()
					.replaceAll("\"updatedAt\":\"[^\"]*\"", "");
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		};
		assertThat(sent.apply("/api/entries/" + visibleMovie + "?forceHidden=x"))
			.isEqualTo(sent.apply("/api/entries/" + visibleMovie + "?noSuchParameter=x"))
			.contains("status 200");
		assertThat(EntryApi.ok(api.entry(full, visibleMovie)).get("hidden").asBoolean()).isFalse();
		assertThat(collections.namesOfEntry(normal, visibleMovie)).containsExactly("Phase One", "Saga", "Shared");
		assertThat(hiddenCollectionRows()).isEqualTo(before);

		// full mode gets the 409 for the same request
		MockHttpServletResponse refused = api.send(full, HttpMethod.PATCH, "/api/entries/" + visibleMovie, body);
		assertThat(refused.getStatus()).isEqualTo(409);
		assertThat(read(refused).get("collections").findValuesAsString("name")).containsExactly("Phase One", "Saga",
				"Shared");
	}

	/**
	 * The rows of collection links and memberships that touch something normal mode can't see (a hidden entry, or a
	 * collection it can't see): normal-mode edits must leave them alone.
	 */
	private Set<String> hiddenCollectionRows() {
		List<UUID> absent = absentCollections();
		Set<String> rows = new TreeSet<>();
		jdbc.query("select ce.collection_id, ce.entry_id from collection_entry ce join entry e on e.id = ce.entry_id"
				+ " where e.hidden", rs -> {
					rows.add("member " + rs.getString(1) + " " + rs.getString(2));
				});
		jdbc.query("select parent_id, child_id from collection_child", rs -> {
			UUID parent = UUID.fromString(rs.getString(1));
			UUID child = UUID.fromString(rs.getString(2));
			if (absent.contains(parent) || absent.contains(child)) {
				rows.add("link " + parent + " " + child);
			}
		});
		return rows;
	}

	/** Small bridge to the helper in another package. */
	static final class EntryControllerTestAccess {

		static List<String> titles(JsonNode page) {
			List<String> result = new ArrayList<>();
			page.get("items").forEach(i -> result.add(i.get("title").asString()));
			return result;
		}

	}

}
