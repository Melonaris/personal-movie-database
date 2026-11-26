package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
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
 * The cast API end to end (plan.md → Feature 5, step 13): picking roles in the add flow and on the comparison screen,
 * the entry page's roles, editing and removing them, pictures, and hiding an actor in full mode. The hidden-mode
 * checklist cases are in HiddenModeLeakTest, the service rules in CastServiceTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class CastTest {

	/** Dr. Strangelove (935): Peter Sellers' (12446) three characters on TMDB. */
	static final String MANDRAKE = "Group Capt. Lionel Mandrake";

	static final String MUFFLEY = "President Merkin Muffley";

	static final String STRANGELOVE = "Dr. Strangelove";

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	WireMockServer tmdb;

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

	/** One addCast item: TMDB's actor and TMDB's character (review R60), plus the user's character and voice. */
	private static Map<String, Object> pick(int tmdbPersonId, String tmdbCharacter, String character, boolean voice) {
		Map<String, Object> pick = new LinkedHashMap<>();
		pick.put("tmdbPersonId", tmdbPersonId);
		pick.put("tmdbCharacter", tmdbCharacter);
		pick.put("character", character);
		pick.put("voice", voice);
		return pick;
	}

	/** A pick of one of Peter Sellers' TMDB roles on Dr. Strangelove. */
	private static Map<String, Object> sellers(String tmdbCharacter, String character, boolean voice) {
		return pick(12446, tmdbCharacter, character, voice);
	}

	private JsonNode cast(Cookie session, UUID entry) throws Exception {
		return ok(api.get(session, "/api/entries/" + entry + "/cast"));
	}

	private java.time.Instant updatedAt(UUID entry) {
		return jdbc.queryForObject("select updated_at from entry where id = ?", java.sql.Timestamp.class, entry)
			.toInstant();
	}

	/**
	 * plan.md "As built": only an update with addCast or removeCast changes the entry's updatedAt, the role calls never
	 * do.
	 */
	@Test
	void onlyAddCastTouchesTheEntry() throws Exception {
		UUID id = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, "Mandrake", false)))).get("id").asString());
		java.time.Instant before = updatedAt(id);

		Thread.sleep(20);
		assertThat(api.update(normal, id, body().with("addCast", List.of(sellers(MUFFLEY, null, false)))).getStatus())
			.isEqualTo(200);
		java.time.Instant afterAdd = updatedAt(id);
		assertThat(afterAdd).as("a pick that is attached").isAfter(before);

		Thread.sleep(20);
		assertThat(api.update(normal, id, body().with("addCast", List.of(sellers(MUFFLEY, null, false)))).getStatus())
			.isEqualTo(200);
		java.time.Instant afterSkipped = updatedAt(id);
		assertThat(afterSkipped).as("also when every pick is skipped as already attached").isAfter(afterAdd);

		Thread.sleep(20);
		assertThat(api.update(normal, id, body().with("removeCast", List.of(UUID.randomUUID().toString())))
			.getStatus()).isEqualTo(200);
		java.time.Instant afterRemove = updatedAt(id);
		assertThat(afterRemove).as("removeCast too, also when nothing was removed").isAfter(afterSkipped);
		afterSkipped = afterRemove;

		Thread.sleep(20);
		String url = "/api/entries/" + id + "/cast";
		MockHttpServletResponse byHand = api.send(normal, HttpMethod.POST, url,
				"{\"person\":{\"name\":\"Aunt Mary\"},\"character\":\"Herself\"}");
		assertThat(byHand.getStatus()).isEqualTo(201);
		String role = read(byHand).get("id").asString();
		assertThat(api.send(normal, HttpMethod.PATCH, url + "/" + role, "{\"voice\":true}").getStatus()).isEqualTo(200);
		assertThat(api.delete(normal, url + "/" + role).getStatus()).isEqualTo(204);
		assertThat(updatedAt(id)).as("POST, PATCH and DELETE of roles").isEqualTo(afterSkipped);
	}

	@Test
	void theAddFlowAttachesTheTickedRolesOnlyAndTheEntryPageListsThem() throws Exception {
		JsonNode preview = ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=935"));
		JsonNode sellers = preview.get("cast").get(0);
		assertThat(sellers.get("name").asString()).isEqualTo("Peter Sellers");
		assertThat(sellers.get("order").asInt()).isZero();
		assertThat(sellers.get("roles").findValuesAsString("character")).containsExactly(MANDRAKE, MUFFLEY, STRANGELOVE);
		assertThat(sellers.get("roles").get(0).get("voice").asBoolean()).isFalse();
		// since step 18 (U9) the picking list carries the photo path (theCastCarriesTmdbsProfilePath...)

		// two roles of one actor ticked, one with the voice flag changed and its character edited
		JsonNode created = api.createFromPreview(normal, "MOVIE", 935, Map.of("addCast",
				List.of(sellers(MANDRAKE, "Group Capt. Lionel Mandrake", false), sellers(STRANGELOVE, " Dr. S ", true))));
		UUID id = UUID.fromString(created.get("id").asString());
		assertThat(created.has("cast")).as("the entry response is unchanged").isFalse();

		JsonNode roles = cast(normal, id);
		assertThat(roles).hasSize(2);
		assertThat(roles.findValuesAsString("character")).containsExactly("Dr. S", "Group Capt. Lionel Mandrake");
		assertThat(roles.get(0).get("voice").asBoolean()).isTrue();
		assertThat(roles.get(0).get("order").asInt()).isZero();
		assertThat(roles.get(0).has("episodeCount")).isFalse();
		JsonNode person = roles.get(0).get("person");
		assertThat(person.get("name").asString()).isEqualTo("Peter Sellers");
		assertThat(person.get("tmdbPersonId").asInt()).isEqualTo(12446);
		assertThat(person.get("tmdbProfilePath").asString()).startsWith("/");
		assertThat(person.get("pictureUrl").asString()).isEqualTo("https://image.tmdb.org/t/p/w185" + person.get("tmdbProfilePath").asString());
		assertThat(person.has("hidden")).isFalse();
		assertThat(roles.get(1).at("/person/id")).isEqualTo(person.get("id"));
		// full mode's actor carries its flag
		assertThat(cast(full, id).get(0).at("/person/hidden").asBoolean()).isFalse();
	}

	@Test
	void anAnimatedSeriesKeepsVoiceRolesAndEpisodeCounts() throws Exception {
		JsonNode preview = ok(api.get(normal, "/api/tmdb/preview?type=SERIES&tmdbId=61617"));
		JsonNode wirt = preview.get("cast").get(0).get("roles").get(0);
		assertThat(wirt.get("character").asString()).isEqualTo("Wirt");
		assertThat(wirt.get("voice").asBoolean()).isTrue();
		assertThat(wirt.get("episodeCount").asInt()).isEqualTo(10);
		JsonNode created = api.createFromPreview(normal, "SERIES", 61617,
				Map.of("addCast", List.of(pick(109, "Wirt", "Wirt", true))));
		JsonNode role = cast(normal, UUID.fromString(created.get("id").asString())).get(0);
		assertThat(role.get("episodeCount").asInt()).isEqualTo(10);
		assertThat(role.get("voice").asBoolean()).isTrue();
		assertThat(role.at("/person/name").asString()).isEqualTo("Elijah Wood");
	}

	@Test
	void theComparisonScreenShowsAttachedRolesAndAttachesMoreWithTheSameSave() throws Exception {
		UUID id = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, MANDRAKE, false)))).get("id").asString());
		JsonNode diff = ok(api.get(normal, "/api/entries/" + id + "/tmdb-diff"));
		assertThat(diff.get("differing")).isEmpty();
		assertThat(diff.get("cast")).as("the Cast section also when no field differs").hasSize(20);
		assertThat(sellersOnTheDiff(id).get(0).get("attachedRoleIds")).hasSize(1);
		assertThat(diff.get("current").has("cast")).isFalse();
		assertThat(diff.get("tmdb").has("cast")).isFalse();

		MockHttpServletResponse updated = api.update(normal, id,
				body().with("addCast", List.of(sellers(MUFFLEY, MUFFLEY, false), sellers(MANDRAKE, " group capt. LIONEL mandrake ", true))));
		assertThat(updated.getStatus()).as(updated.getContentAsString()).isEqualTo(200);
		assertThat(cast(normal, id).findValuesAsString("character")).containsExactlyInAnyOrder(MANDRAKE, MUFFLEY);
		assertThat(sellersOnTheDiff(id).findValues("attachedRoleIds")).hasSize(2);
		// the task endpoint takes the same request
		MockHttpServletResponse task = api.send(normal, HttpMethod.PATCH, "/api/entries/" + id + "/fields",
				body().with("addCast", List.of(sellers(STRANGELOVE, null, false))).json());
		assertThat(task.getStatus()).as(task.getContentAsString()).isEqualTo(200);
		assertThat(cast(normal, id)).hasSize(3);
	}

	/** The cast member with this TMDB person id in a preview's or comparison screen's cast. */
	private static JsonNode member(JsonNode cast, int tmdbPersonId) {
		for (JsonNode m : cast) {
			if (m.get("tmdbPersonId").asInt() == tmdbPersonId) {
				return m;
			}
		}
		throw new AssertionError("no " + tmdbPersonId + " in " + cast);
	}

	/**
	 * Step 18 (decision U9): the preview's and the comparison screen's cast carry TMDB's profile photo path, in both
	 * modes; none for a cast member TMDB flags adult (D3). The adult flag is set on George C. Scott in a copy of Dr.
	 * Strangelove served under a made-up id for this test only (no recorded title has an adult cast member in its
	 * first 20).
	 */
	@Test
	void theCastCarriesTmdbsProfilePathButNotForAnAdultFlaggedMember() throws Exception {
		String sellersPhoto = "/sCVIv2DGoC9U16anTjLwMxKBPZ.jpg";
		String scottPhoto = "/iZON8v2ExgNzY943W0UDWXeRZrz.jpg";
		UUID id = api.createId(normal, movie("Dr. Strangelove").known("tmdbId", 935));
		for (Cookie session : List.of(normal, full)) {
			for (String url : List.of("/api/tmdb/preview?type=MOVIE&tmdbId=935", "/api/entries/" + id + "/tmdb-diff")) {
				JsonNode cast = ok(api.get(session, url)).get("cast");
				assertThat(member(cast, 12446).get("profilePath").asString()).as(url).isEqualTo(sellersPhoto);
				assertThat(member(cast, 862).get("profilePath").asString()).as(url).isEqualTo(scottPhoto);
			}
		}

		JsonMapper json = JsonMapper.builder().build();
		ObjectNode adultCast;
		try (var in = getClass().getResourceAsStream("/wiremock/tmdb/__files/recorded/movie-935.json")) {
			adultCast = (ObjectNode) json.readTree(new String(in.readAllBytes(), StandardCharsets.UTF_8));
		}
		adultCast.put("id", 990210);
		((ObjectNode) adultCast.get("credits").get("cast").get(1)).put("adult", true);
		StubMapping stub = tmdb.stubFor(get(urlPathEqualTo("/3/movie/990210")).atPriority(1)
			.willReturn(okJson(json.writeValueAsString(adultCast))));
		try {
			UUID adultId = api.createId(normal, movie("Dr. Strangelove (adult cast member)").known("tmdbId", 990210));
			for (Cookie session : List.of(normal, full)) {
				for (String url : List.of("/api/tmdb/preview?type=MOVIE&tmdbId=990210",
						"/api/entries/" + adultId + "/tmdb-diff")) {
					JsonNode cast = ok(api.get(session, url)).get("cast");
					assertThat(member(cast, 12446).get("profilePath").asString()).as(url).isEqualTo(sellersPhoto);
					assertThat(member(cast, 862).has("profilePath")).as(url).isFalse();
					assertThat(cast.toString()).as(url).doesNotContain(scottPhoto);
				}
			}
		}
		finally {
			tmdb.removeStub(stub);
		}
	}

	/** The TMDB roles of Peter Sellers on the comparison screen of the entry. */
	private JsonNode sellersOnTheDiff(UUID id) throws Exception {
		JsonNode cast = ok(api.get(normal, "/api/entries/" + id + "/tmdb-diff")).get("cast");
		for (JsonNode m : cast) {
			if (m.get("tmdbPersonId").asInt() == 12446) {
				return m.get("roles");
			}
		}
		throw new AssertionError("no Peter Sellers in " + cast);
	}

	/**
	 * R60 (the user's design): a TMDB role counts as attached when the entry has a role of the same actor with the same
	 * character ignoring case and extra spaces; the comparison screen gets the ids of those roles, unticking sends them
	 * as removeCast in the same save, and a pair the entry already has is never added twice.
	 */
	@Test
	void aRoleOfTheSameActorAndCharacterIsAttachedAndUntickingRemovesIt() throws Exception {
		UUID id = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935, Map.of("addCast",
				List.of(sellers("Group Capt. Lionel Mandrake", "  group capt.   LIONEL mandrake ", false))))
			.get("id")
			.asString());
		String mandrake = cast(normal, id).get(0).get("id").asString();
		JsonNode roles = sellersOnTheDiff(id);
		assertThat(roles.findValuesAsString("character")).containsExactly("Group Capt. Lionel Mandrake",
				"President Merkin Muffley", "Dr. Strangelove");
		assertThat(roles.get(0).get("attachedRoleIds").toString()).isEqualTo("[\"" + mandrake + "\"]");
		assertThat(roles.get(1).has("attachedRoleIds")).isFalse();
		assertThat(roles.get(0).has("tmdbRoleKey")).as("no role keys any more").isFalse();
		assertThat(ok(api.get(normal, "/api/tmdb/preview?type=MOVIE&tmdbId=935")).get("cast").get(0).get("roles")
			.get(0)
			.has("attachedRoleIds")).as("the preview has no entry").isFalse();

		// the same pair again (other spaces and case) is skipped silently; another one is added
		MockHttpServletResponse again = api.update(normal, id, body().with("addCast",
				List.of(sellers("Group Capt. Lionel Mandrake", "GROUP CAPT. LIONEL MANDRAKE", true),
						sellers("President Merkin Muffley", "President Merkin Muffley", false))));
		assertThat(again.getStatus()).as(again.getContentAsString()).isEqualTo(200);
		assertThat(cast(normal, id).findValuesAsString("character")).containsExactlyInAnyOrder(
				"group capt.   LIONEL mandrake", "President Merkin Muffley");

		// unticking Mandrake removes its role in the same save that ticks Dr. Strangelove
		MockHttpServletResponse changed = api.update(normal, id, body().with("removeCast", List.of(mandrake))
			.with("addCast", List.of(sellers("Dr. Strangelove", "Dr. Strangelove", false))));
		assertThat(changed.getStatus()).as(changed.getContentAsString()).isEqualTo(200);
		assertThat(cast(normal, id).findValuesAsString("character")).containsExactlyInAnyOrder(
				"President Merkin Muffley", "Dr. Strangelove");
		roles = sellersOnTheDiff(id);
		assertThat(roles.get(0).has("attachedRoleIds")).isFalse();
		assertThat(roles.get(1).get("attachedRoleIds")).hasSize(1);
		assertThat(roles.get(2).get("attachedRoleIds")).hasSize(1);

		// a character renamed on the entry page is not recognised (accepted): TMDB's role shows unticked
		String muffley = roles.get(1).get("attachedRoleIds").get(0).asString();
		ok(api.send(normal, HttpMethod.PATCH, "/api/entries/" + id + "/cast/" + muffley, "{\"character\":\"Merkin\"}"));
		assertThat(sellersOnTheDiff(id).get(1).has("attachedRoleIds")).isFalse();

		// an id that is no role of this entry (unknown, or already removed) changes nothing
		MockHttpServletResponse unknown = api.update(normal, id,
				body().with("removeCast", List.of(UUID.randomUUID().toString(), mandrake)));
		assertThat(unknown.getStatus()).as(unknown.getContentAsString()).isEqualTo(200);
		assertThat(cast(normal, id)).hasSize(2);
		// a malformed id is a 400 like any mistyped value
		MockHttpServletResponse malformed = api.update(normal, id, body().with("removeCast", List.of("nope")));
		assertThat(malformed.getStatus()).isEqualTo(400);
		assertThat(read(malformed).get("errors").has("removeCast")).as(malformed.getContentAsString()).isTrue();
	}

	@Test
	void addCastErrorsAreKeyedAndNothingIsSaved() throws Exception {
		record Case(String body, String key) {
		}
		for (Case c : List.of(
				new Case(movie("No TMDB").with("addCast", List.of(sellers(MANDRAKE, null, false))).json(), "addCast"),
				new Case(movie("Unknown").known("tmdbId", 1).with("addCast", List.of(sellers(MANDRAKE, null, false))).json(),
						"tmdbId"),
				new Case(movie("Not his role").known("tmdbId", 935)
					.with("addCast", List.of(sellers(MANDRAKE, null, false), sellers("Not a role", null, false)))
					.json(), "addCast[1].tmdbCharacter"),
				new Case(movie("Another title's actor").known("tmdbId", 935)
					.with("addCast", List.of(pick(1158, "Lt. Vincent Hanna", null, false)))
					.json(), "addCast[0].tmdbPersonId"),
				new Case(movie("No actor").known("tmdbId", 935).with("addCast", List.of(Map.of("tmdbCharacter", "x")))
					.json(), "addCast[0].tmdbPersonId"),
				new Case(movie("Long TMDB character").known("tmdbId", 935)
					.with("addCast", List.of(sellers("x".repeat(201), null, false)))
					.json(), "addCast[0].tmdbCharacter"),
				new Case(movie("Long").known("tmdbId", 935)
					.with("addCast", List.of(sellers(MANDRAKE, "x".repeat(201), false)))
					.json(), "addCast[0].character"))) {
			MockHttpServletResponse r = api.send(normal, HttpMethod.POST, "/api/entries", c.body());
			assertThat(r.getStatus()).as(c.key()).isEqualTo(400);
			assertThat(read(r).get("errors").has(c.key())).as(c.key() + ": " + r.getContentAsString()).isTrue();
		}
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isZero();
	}

	@Test
	void rolesAreEditedAndRemovedOnTheEntryPage() throws Exception {
		UUID id = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, "Mandrake", false)))).get("id").asString());
		String role = cast(normal, id).get(0).get("id").asString();
		String url = "/api/entries/" + id + "/cast/" + role;

		JsonNode voice = ok(api.send(normal, HttpMethod.PATCH, url, "{\"voice\":true}"));
		assertThat(voice.get("character").asString()).isEqualTo("Mandrake");
		assertThat(voice.get("voice").asBoolean()).isTrue();
		JsonNode cleared = ok(api.send(normal, HttpMethod.PATCH, url, "{\"character\":null}"));
		assertThat(cleared.has("character")).isFalse();
		assertThat(cleared.get("voice").asBoolean()).isTrue();
		MockHttpServletResponse tooLong = api.send(normal, HttpMethod.PATCH, url,
				"{\"character\":\"" + "x".repeat(201) + "\"}");
		assertThat(tooLong.getStatus()).isEqualTo(400);
		assertThat(read(tooLong).get("errors").has("character")).isTrue();
		// another entry's role, a nonexistent one, a malformed id
		UUID other = api.createId(normal, movie("Other"));
		assertThat(api.send(normal, HttpMethod.PATCH, "/api/entries/" + other + "/cast/" + role, "{}").getStatus())
			.isEqualTo(404);
		assertThat(api.delete(normal, "/api/entries/" + id + "/cast/" + UUID.randomUUID()).getStatus()).isEqualTo(404);

		assertThat(api.delete(normal, url).getStatus()).isEqualTo(204);
		assertThat(cast(normal, id)).isEmpty();
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).as("the actor stays").isEqualTo(1);
		assertThat(api.get(normal, "/api/entries/" + UUID.randomUUID() + "/cast").getStatus()).isEqualTo(404);
	}

	@Test
	void picturesAreSetChangedAndRemovedByUrl() throws Exception {
		UUID id = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, null, false)))).get("id").asString());
		String person = cast(normal, id).get(0).at("/person/id").asString();
		String url = "/api/people/" + person + "/picture";

		JsonNode set = ok(api.send(normal, HttpMethod.PUT, url, "{\"pictureUrl\":\"https://example.org/a.jpg\"}"));
		assertThat(set.get("pictureUrl").asString()).isEqualTo("https://example.org/a.jpg");
		assertThat(set.has("hidden")).isFalse();
		ok(api.send(normal, HttpMethod.PUT, url, "{\"pictureUrl\":\"http://example.org/b.png\"}"));
		assertThat(cast(normal, id).get(0).at("/person/pictureUrl").asString()).isEqualTo("http://example.org/b.png");

		// Bean Validation and the service give the same answer
		String message = "{\"errors\":{\"pictureUrl\":\"must be an http or https URL of at most 2000 characters\"}}";
		for (String bad : List.of("{\"pictureUrl\":\"javascript:alert(1)\"}", "{}", "{\"pictureUrl\":\"\"}",
				"{\"pictureUrl\":\"https://user:pw@example.org/a.jpg\"}",
				"{\"pictureUrl\":\"https://example.org/" + "a".repeat(1981) + "\"}")) {
			MockHttpServletResponse r = api.send(normal, HttpMethod.PUT, url, bad);
			assertThat(r.getStatus()).as(bad.length() > 100 ? "long" : bad).isEqualTo(400);
			assertThat(r.getContentAsString()).as(bad.length() > 100 ? "long" : bad).isEqualTo(message);
		}
		assertThat(api.delete(normal, url).getStatus()).isEqualTo(204);
		assertThat(cast(normal, id).get(0).get("person").has("pictureUrl")).isFalse();
		assertThat(api.send(normal, HttpMethod.PUT, "/api/people/" + UUID.randomUUID() + "/picture",
				"{\"pictureUrl\":\"https://example.org/a.jpg\"}").getStatus()).isEqualTo(404);
	}

	/** Decision D4: an actor by hand, existing (by id) or new (by name), also on an entry without a TMDB id. */
	@Test
	void anActorIsAddedByHand() throws Exception {
		UUID home = api.createId(normal, movie("Home video"));
		String url = "/api/entries/" + home + "/cast";
		MockHttpServletResponse created = api.send(normal, HttpMethod.POST, url,
				"{\"person\":{\"name\":\" Aunt Mary \"},\"character\":\"Herself\",\"voice\":true}");
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		JsonNode role = read(created);
		assertThat(role.at("/person/name").asString()).isEqualTo("Aunt Mary");
		assertThat(role.get("character").asString()).isEqualTo("Herself");
		assertThat(role.get("voice").asBoolean()).isTrue();
		assertThat(role.has("order")).isFalse();
		String aunt = role.at("/person/id").asString();
		UUID other = api.createId(normal, movie("Other"));
		assertThat(api.send(normal, HttpMethod.POST, "/api/entries/" + other + "/cast",
				"{\"person\":{\"id\":\"" + aunt + "\"}}").getStatus()).isEqualTo(201);
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(1);
		assertThat(cast(normal, other).get(0).at("/person/id").asString()).isEqualTo(aunt);

		for (String[] bad : new String[][] { { "{}", "person" }, { "{\"person\":{}}", "person" },
				{ "{\"person\":{\"id\":\"" + aunt + "\",\"name\":\"x\"}}", "person" },
				{ "{\"person\":{\"id\":\"" + UUID.randomUUID() + "\"}}", "person.id" },
				{ "{\"person\":{\"name\":\"" + "x".repeat(301) + "\"}}", "person.name" },
				{ "{\"person\":{\"name\":\"x\"},\"character\":\"" + "x".repeat(201) + "\"}", "character" } }) {
			MockHttpServletResponse r = api.send(normal, HttpMethod.POST, url, bad[0]);
			assertThat(r.getStatus()).as(bad[0].length() > 80 ? bad[1] : bad[0]).isEqualTo(400);
			assertThat(read(r).get("errors").has(bad[1])).as(bad[1] + ": " + r.getContentAsString()).isTrue();
		}
		assertThat(api.send(normal, HttpMethod.POST, "/api/entries/" + UUID.randomUUID() + "/cast",
				"{\"person\":{\"name\":\"x\"}}").getStatus()).isEqualTo(404);
	}

	/**
	 * Decision D4, the user's follow-up of 2026-11-22: an existing actor + character pair the entry already has is not
	 * added again. The server skips it silently and answers 201 with the role the entry already has (the frontend shows
	 * a dialog first and doesn't send it). Characters compare like {@code CharacterNames} (case, extra spaces; no
	 * character only equals no character). A new actor by name is never a duplicate.
	 */
	@Test
	void aPairTheEntryAlreadyHasIsNotAddedAgainByHand() throws Exception {
		UUID home = api.createId(normal, movie("Home video"));
		String url = "/api/entries/" + home + "/cast";
		JsonNode first = read(api.send(normal, HttpMethod.POST, url,
				"{\"person\":{\"name\":\"Aunt Mary\"},\"character\":\"Lady  Macbeth\"}"));
		String aunt = first.at("/person/id").asString();
		JsonNode bare = read(api.send(normal, HttpMethod.POST, url, "{\"person\":{\"id\":\"" + aunt + "\"}}"));
		int roles = 2;

		for (String[] duplicate : new String[][] { { " lady macbeth ", first.get("id").asString() },
				{ "LADY\tMACBETH", first.get("id").asString() }, { "   ", bare.get("id").asString() },
				{ null, bare.get("id").asString() } }) {
			String character = duplicate[0] == null ? "" : ",\"character\":\"" + duplicate[0].replace("\t", "\\t") + "\"";
			MockHttpServletResponse again = api.send(normal, HttpMethod.POST, url,
					"{\"person\":{\"id\":\"" + aunt + "\"}" + character + ",\"voice\":true}");
			assertThat(again.getStatus()).as(again.getContentAsString()).isEqualTo(201);
			JsonNode role = read(again);
			assertThat(role.get("id").asString()).as("the role the entry has: " + duplicate[0]).isEqualTo(duplicate[1]);
			assertThat(role.get("voice").asBoolean()).as("unchanged").isFalse();
			assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isEqualTo(roles);
		}
		assertThat(read(api.send(normal, HttpMethod.POST, url,
				"{\"person\":{\"id\":\"" + aunt + "\"},\"character\":\"Lady Macduff\"}")).get("id").asString())
			.as("another character").isNotIn(first.get("id").asString(), bare.get("id").asString());
		assertThat(api.send(normal, HttpMethod.POST, url, "{\"person\":{\"name\":\"Aunt Mary\"},\"character\":\"Lady Macbeth\"}")
			.getStatus()).as("a new actor by name").isEqualTo(201);
		UUID other = api.createId(normal, movie("Other"));
		assertThat(api.send(normal, HttpMethod.POST, "/api/entries/" + other + "/cast",
				"{\"person\":{\"id\":\"" + aunt + "\"},\"character\":\"Lady Macbeth\"}").getStatus())
			.as("another entry").isEqualTo(201);
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isEqualTo(roles + 3);
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(2);
	}

	/** Decision D2: the search-only field actor, and the actor suggestions. */
	@Test
	void theSearchFindsEntriesByActorAndSuggestsActors() throws Exception {
		UUID strangelove = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, "Mandrake", false)))).get("id").asString());
		UUID other = api.createId(normal, movie("Other"));
		JsonNode fields = ok(api.get(normal, "/api/fields"));
		JsonNode actor = null;
		for (JsonNode f : fields) {
			if (f.get("key").asString().equals("actor")) {
				actor = f;
			}
		}
		assertThat(actor).isNotNull();
		assertThat(actor.get("readOnly").asBoolean()).isTrue();
		assertThat(actor.get("sortable").asBoolean()).isFalse();
		assertThat(actor.get("operators").toString()).contains("EQ", "NEQ", "IN", "HAS_VALUE", "IS_MISSING");
		assertThat(ok(api.entry(normal, strangelove)).get("fieldStates").has("actor")).as("no field state").isFalse();

		for (String[] c : new String[][] { { "EQ", "\"peter SELLERS\"", strangelove.toString() },
				{ "IN", "[\"Peter Sellers\",\"Nobody\"]", strangelove.toString() },
				{ "NEQ", "\"Peter Sellers\"", other.toString() }, { "HAS_VALUE", null, strangelove.toString() },
				{ "IS_MISSING", null, other.toString() } }) {
			String cond = "{\"field\":\"actor\",\"cmp\":\"" + c[0] + "\"" + (c[1] == null ? "" : ",\"value\":" + c[1]) + "}";
			JsonNode page = ok(api.send(normal, HttpMethod.POST, "/api/entries/search", "{\"filter\":" + cond + "}"));
			List<String> ids = new java.util.ArrayList<>();
			page.get("items").forEach(i -> ids.add(i.get("id").asString()));
			assertThat(ids).as(c[0]).containsExactly(c[2]);
		}
		// not sortable
		assertThat(api.send(normal, HttpMethod.POST, "/api/entries/search", "{\"sort\":[{\"field\":\"actor\"}]}")
			.getStatus()).isEqualTo(400);

		JsonNode suggestions = ok(api.get(normal, "/api/people?q=sell"));
		assertThat(suggestions.findValuesAsString("name")).containsExactly("Peter Sellers");
		assertThat(suggestions.get(0).has("hidden")).isFalse();
		assertThat(ok(api.get(normal, "/api/people?q=nobody"))).isEmpty();
	}

	/** Decision D1: the person page, newest release first, entries without a date last. */
	@Test
	void thePersonPageListsTheActorsEntriesWithItsRoles() throws Exception {
		UUID strangelove = UUID.fromString(api.createFromPreview(normal, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, "Mandrake", false), sellers(MUFFLEY, "Muffley", false))))
			.get("id")
			.asString());
		String person = cast(normal, strangelove).get(0).at("/person/id").asString();
		UUID older = api.createId(normal, movie("Older").known("releaseDate", "1950-01-01"));
		UUID undated = api.createId(normal, movie("Undated"));
		for (UUID entry : List.of(older, undated)) {
			jdbc.update("insert into entry_cast (id, entry_id, person_id, character_name) values (?, ?, ?, 'Cameo')",
					UUID.randomUUID(), entry, UUID.fromString(person));
		}
		JsonNode page = ok(api.get(normal, "/api/people/" + person + "/entries"));
		assertThat(page.at("/person/name").asString()).isEqualTo("Peter Sellers");
		assertThat(page.get("person").has("hidden")).isFalse();
		List<String> titles = new java.util.ArrayList<>();
		page.get("entries").forEach(e -> titles.add(e.at("/entry/title").asString()));
		assertThat(titles).hasSize(3).endsWith("Older", "Undated");
		assertThat(titles.getFirst()).startsWith("Dr. Strangelove");
		assertThat(page.get("entries").get(0).get("roles").findValuesAsString("character")).containsExactly("Mandrake",
				"Muffley");
		assertThat(page.get("entries").get(0).at("/entry/fieldStates")).isNotNull();
		// a trashed entry is left out
		api.delete(normal, "/api/entries/" + older);
		assertThat(ok(api.get(normal, "/api/people/" + person + "/entries")).get("entries")).hasSize(2);
		assertThat(api.get(normal, "/api/people/" + UUID.randomUUID() + "/entries").getStatus()).isEqualTo(404);
	}

	@Test
	void fullModeHidesAnActorAndNormalModeNoLongerSeesIt() throws Exception {
		UUID id = UUID.fromString(api.createFromPreview(full, "MOVIE", 935,
				Map.of("addCast", List.of(sellers(MANDRAKE, null, false)))).get("id").asString());
		String person = cast(full, id).get(0).at("/person/id").asString();
		JsonNode hidden = ok(api.send(full, HttpMethod.PATCH, "/api/people/" + person, "{\"hidden\":true}"));
		assertThat(hidden.get("hidden").asBoolean()).isTrue();
		assertThat(cast(full, id).get(0).at("/person/hidden").asBoolean()).isTrue();
		assertThat(cast(normal, id)).isEmpty();
		// a malformed value is full mode's 400; no body changes nothing
		assertThat(api.send(full, HttpMethod.PATCH, "/api/people/" + person, "{\"hidden\":\"x\"}").getStatus())
			.isEqualTo(400);
		assertThat(ok(api.send(full, HttpMethod.PATCH, "/api/people/" + person, null)).get("hidden").asBoolean())
			.isTrue();
		assertThat(ok(api.send(full, HttpMethod.PATCH, "/api/people/" + person, "{\"hidden\":false}")).get("hidden")
			.asBoolean()).isFalse();
		assertThat(cast(normal, id)).hasSize(1);
		// the entry itself never was hidden
		assertThat(api.entry(normal, id).getStatus()).isEqualTo(200);
		assertThat(api.send(full, HttpMethod.PATCH, "/api/people/" + UUID.randomUUID(), "{\"hidden\":true}")
			.getStatus()).isEqualTo(404);
	}

}
