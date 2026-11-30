package com.pmdb.controller;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.pmdb.TestcontainersConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The shorts of an entry (step 30, plan.md → Feature 22 "API"): add (one or several, all or none, at most 20, the
 * YouTube titles), order, remove, the 404s (a hidden entry in normal mode like a nonexistent one, a trashed entry, a
 * short of another entry), trash and permanent delete.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ShortApiTest {

	static final String SECRET = "zzsecret";

	static final WireMockServer YOUTUBE = start();

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	Cookie normal;

	Cookie full;

	static WireMockServer start() {
		WireMockServer server = new WireMockServer(options().dynamicPort());
		server.start();
		server.stubFor(get(urlPathEqualTo("/oembed")).willReturn(aResponse().withStatus(404)));
		server.stubFor(get(urlPathEqualTo("/oembed"))
			.withQueryParam("url", equalTo("https://www.youtube.com/watch?v=xizCjjwdhIw"))
			.willReturn(aResponse().withStatus(200)
				.withHeader("Content-Type", "application/json")
				.withBody("{\"title\":\"Beaux + Oatmeal\",\"author_name\":\"x\"}")));
		return server;
	}

	@DynamicPropertySource
	static void youtube(DynamicPropertyRegistry registry) {
		registry.add("app.youtube.oembed-url", () -> YOUTUBE.baseUrl() + "/oembed");
	}

	@AfterAll
	static void stopYouTube() {
		YOUTUBE.stop();
	}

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

	private static String path(UUID entry) {
		return "/api/entries/" + entry + "/shorts";
	}

	private MockHttpServletResponse add(Cookie session, UUID entry, String... links) throws Exception {
		StringBuilder json = new StringBuilder("{\"links\":[");
		for (int i = 0; i < links.length; i++) {
			json.append(i == 0 ? "" : ",").append('"').append(links[i]).append('"');
		}
		return api.send(session, HttpMethod.POST, path(entry), json.append("]}").toString());
	}

	private MockHttpServletResponse order(Cookie session, UUID entry, List<String> ids) throws Exception {
		return api.send(session, HttpMethod.PUT, path(entry) + "/order",
				"{\"ids\":[" + String.join(",", ids.stream().map(i -> "\"" + i + "\"").toList()) + "]}");
	}

	private JsonNode list(Cookie session, UUID entry) throws Exception {
		return read(api.get(session, path(entry)));
	}

	private static List<String> videos(JsonNode list) {
		List<String> out = new ArrayList<>();
		list.forEach(s -> out.add(s.get("video").asString()));
		return out;
	}

	private static List<String> ids(JsonNode list) {
		List<String> out = new ArrayList<>();
		list.forEach(s -> out.add(s.get("id").asString()));
		return out;
	}

	@Test
	void aLinkIsLookedUpBeforeItIsAddedWithItsTitleWhenYouTubeHasOne() throws Exception {
		MockHttpServletResponse found = api.get(normal, "/api/shorts/title?link=https://youtu.be/xizCjjwdhIw");
		assertThat(found.getStatus()).isEqualTo(200);
		assertThat(read(found).get("video").asString()).isEqualTo("xizCjjwdhIw");
		assertThat(read(found).get("title").asString()).isEqualTo("Beaux + Oatmeal");

		// YouTube answers 404 for it: no title, no error
		JsonNode missing = read(api.get(full, "/api/shorts/title?link=auQMz7wBCM0"));
		assertThat(missing.get("video").asString()).isEqualTo("auQMz7wBCM0");
		assertThat(missing.has("title")).isFalse();

		for (String refused : List.of("/api/shorts/title", "/api/shorts/title?link=https://vimeo.com/1")) {
			MockHttpServletResponse r = api.get(normal, refused);
			assertThat(r.getStatus()).as(refused).isEqualTo(400);
			assertThat(r.getContentAsString()).contains("\"link\"");
		}
		// send, not get: only send leaves the cookie out for a null session
		assertThat(api.send(null, HttpMethod.GET, "/api/shorts/title?link=xizCjjwdhIw", null).getStatus()).isEqualTo(401);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM entry_short", Integer.class)).isZero();
	}

	@Test
	void linksAreAddedInOrderWithYouTubeTitlesAndTheListIsTheAnswer() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		assertThat(list(normal, heat)).isEmpty();
		Instant updated = Instant.parse(read(api.entry(normal, heat)).get("updatedAt").asString());

		MockHttpServletResponse r = add(normal, heat, "https://www.youtube.com/shorts/xizCjjwdhIw",
				" https://youtube.com/shorts/dQw4w9WgXcQ?si=abc ");
		assertThat(r.getStatus()).isEqualTo(200);
		JsonNode answer = read(r);
		assertThat(videos(answer)).containsExactly("xizCjjwdhIw", "dQw4w9WgXcQ");
		assertThat(answer.get(0).get("title").asString()).isEqualTo("Beaux + Oatmeal");
		assertThat(answer.get(1).has("title")).isFalse(); // a title that can't be read stays empty
		assertThat(answer.get(0).get("id").asString()).isNotBlank();

		// appended after the ones the entry has
		JsonNode more = read(add(normal, heat, "https://youtu.be/auQMz7wBCM0", "aaaaaaaaaaa"));
		assertThat(videos(more)).containsExactly("xizCjjwdhIw", "dQw4w9WgXcQ", "auQMz7wBCM0", "aaaaaaaaaaa");
		assertThat(more.get(2).has("title")).isFalse();
		assertThat(list(normal, heat)).isEqualTo(more);
		assertThat(list(full, heat)).isEqualTo(more);
		// the entry's updatedAt is left alone, like the entry page's role changes; no property on the entry
		JsonNode entry = read(api.entry(normal, heat));
		assertThat(Instant.parse(entry.get("updatedAt").asString())).isEqualTo(updated);
		assertThat(entry.toString()).doesNotContain("shorts").doesNotContain("dQw4w9WgXcQ");
	}

	@Test
	void anAddIsAllOrNoneAndEachRefusedLinkIsKeyedByItsPlace() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		add(normal, heat, "xizCjjwdhIw");

		MockHttpServletResponse r = add(normal, heat, "https://youtu.be/dQw4w9WgXcQ",
				"https://www.dailymotion.com/video/x8abc12", "https://youtube.com/shorts/xizCjjwdhIw",
				"dQw4w9WgXcQ", "https://www.instagram.com/reel/DHYnmSYppVC", "instagram:DHYnmSYppVC");
		assertThat(r.getStatus()).isEqualTo(400);
		JsonNode errors = read(r).get("errors");
		assertThat(errors.size()).isEqualTo(5);
		assertThat(errors.get("links[1]").asString()).isEqualTo("Not a YouTube Short link");
		assertThat(errors.get("links[2]").asString()).isEqualTo("That short is already added");
		assertThat(errors.get("links[3]").asString()).isEqualTo("That short is already added");
		// Instagram links and the old stored form are ordinary invalid links since step 30.10
		assertThat(errors.get("links[4]").asString()).isEqualTo("Not a YouTube Short link");
		assertThat(errors.get("links[5]").asString()).isEqualTo("Not a YouTube Short link");
		assertThat(videos(list(normal, heat))).containsExactly("xizCjjwdhIw"); // nothing of it was added

		for (String body : new String[] { "{\"links\":[]}", "{}", "" }) {
			MockHttpServletResponse empty = api.send(normal, HttpMethod.POST, path(heat), body.isEmpty() ? null : body);
			assertThat(empty.getStatus()).as(body).isEqualTo(400);
			assertThat(read(empty).at("/errors/links").asString()).as(body).isEqualTo("Paste a link first");
		}
	}

	@Test
	void anEntryHoldsTwentyShortsAtMost() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		String[] eighteen = IntStream.range(0, 18).mapToObj(i -> String.format("eighteen-%02d", i))
			.toArray(String[]::new);
		assertThat(add(normal, heat, eighteen).getStatus()).isEqualTo(200);

		MockHttpServletResponse over = add(normal, heat, "moreAAAAAAA", "moreBBBBBBB", "moreCCCCCCC");
		assertThat(over.getStatus()).isEqualTo(400);
		assertThat(read(over).get("errors").toString()).isEqualTo(
				"{\"links[2]\":\"20 shorts at most. Remove one to add another.\"}");
		assertThat(list(normal, heat).size()).isEqualTo(18);

		assertThat(add(normal, heat, "moreAAAAAAA", "moreBBBBBBB").getStatus()).isEqualTo(200);
		assertThat(read(add(normal, heat, "moreCCCCCCC")).at("/errors/links[0]").asString())
			.isEqualTo("20 shorts at most. Remove one to add another.");

		// a request longer than 20 is refused as a whole, on another entry too
		UUID other = api.createId(normal, movie("Ronin"));
		String[] many = IntStream.range(0, 25).mapToObj(i -> String.format("many-shrt%02d", i))
			.toArray(String[]::new);
		MockHttpServletResponse tooLong = add(normal, other, many);
		assertThat(tooLong.getStatus()).isEqualTo(400);
		assertThat(read(tooLong).get("errors").toString())
			.isEqualTo("{\"links[20]\":\"20 shorts at most. Remove one to add another.\"}");
		assertThat(list(normal, other)).isEmpty();
	}

	@Test
	void theSameShortMayBeOnSeveralEntries() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		UUID ronin = api.createId(normal, movie("Ronin"));
		assertThat(add(normal, heat, "xizCjjwdhIw").getStatus()).isEqualTo(200);
		assertThat(add(normal, ronin, "https://www.youtube.com/shorts/xizCjjwdhIw").getStatus()).isEqualTo(200);
		// also when a hidden entry has it (no uniqueness across entries)
		UUID hidden = api.createId(full, movie(SECRET).with("hidden", true));
		assertThat(add(full, hidden, "auQMz7wBCM0").getStatus()).isEqualTo(200);
		assertThat(add(normal, ronin, "auQMz7wBCM0").getStatus()).isEqualTo(200);
	}

	@Test
	void theOrderIsSavedAndMustNameExactlyTheEntrysShorts() throws Exception {
		UUID heat = api.createId(normal, series("The Bear"));
		List<String> ids = ids(read(add(normal, heat, "aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc")));

		MockHttpServletResponse r = order(normal, heat, List.of(ids.get(2), ids.get(0), ids.get(1)));
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(videos(read(r))).containsExactly("ccccccccccc", "aaaaaaaaaaa", "bbbbbbbbbbb");
		assertThat(videos(list(normal, heat))).containsExactly("ccccccccccc", "aaaaaaaaaaa", "bbbbbbbbbbb");
		// a new one goes to the end
		assertThat(videos(read(add(normal, heat, "ddddddddddd")))).containsExactly("ccccccccccc", "aaaaaaaaaaa",
				"bbbbbbbbbbb", "ddddddddddd");
		List<String> four = ids(list(normal, heat));

		String other = ids(read(add(normal, api.createId(normal, movie("Heat")), "eeeeeeeeeee"))).get(0);
		for (List<String> wrong : List.of(List.of(four.get(0), four.get(1), four.get(2)),
				List.of(four.get(0), four.get(1), four.get(2), four.get(2)),
				List.of(four.get(0), four.get(1), four.get(2), four.get(3), other),
				List.of(four.get(0), four.get(1), four.get(2), other), List.<String>of())) {
			MockHttpServletResponse refused = order(normal, heat, wrong);
			assertThat(refused.getStatus()).as(wrong.toString()).isEqualTo(400);
			assertThat(read(refused).at("/errors/ids").asString()).isEqualTo("The list has changed. Reload it.");
		}
		assertThat(api.send(normal, HttpMethod.PUT, path(heat) + "/order", "{}").getStatus()).isEqualTo(400);
		assertThat(ids(list(normal, heat))).isEqualTo(four);
	}

	@Test
	void aShortIsRemovedOnlyThroughItsOwnEntry() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		UUID ronin = api.createId(normal, movie("Ronin"));
		List<String> ids = ids(read(add(normal, heat, "aaaaaaaaaaa", "bbbbbbbbbbb")));
		String roninShort = ids(read(add(normal, ronin, "ccccccccccc"))).get(0);

		assertThat(api.delete(normal, path(heat) + "/" + roninShort).getStatus()).isEqualTo(404);
		assertThat(api.delete(normal, path(heat) + "/" + UUID.randomUUID()).getStatus()).isEqualTo(404);
		assertThat(api.delete(normal, path(heat) + "/" + ids.get(0)).getStatus()).isEqualTo(204);
		assertThat(videos(list(normal, heat))).containsExactly("bbbbbbbbbbb");
		assertThat(videos(list(normal, ronin))).containsExactly("ccccccccccc");
		assertThat(api.delete(normal, path(heat) + "/" + ids.get(0)).getStatus()).isEqualTo(404);
		// removed ones can be added again
		assertThat(videos(read(add(normal, heat, "aaaaaaaaaaa")))).containsExactly("bbbbbbbbbbb", "aaaaaaaaaaa");
	}

	@Test
	void aHiddenEntrysShortsAreA404InNormalModeLikeANonexistentOne() throws Exception {
		UUID hidden = api.createId(full, movie(SECRET + " movie").with("hidden", true));
		String shortId = ids(read(add(full, hidden, "xizCjjwdhIw", "dQw4w9WgXcQ"))).get(0);
		UUID none = UUID.randomUUID();
		String body = "{\"links\":[\"auQMz7wBCM0\"]}";
		String orderBody = "{\"ids\":[\"" + shortId + "\"]}";

		for (var call : new Object[][] { { HttpMethod.GET, "", null }, { HttpMethod.POST, "", body },
				{ HttpMethod.POST, "", "{\"links\":[\"not a link\"]}" }, { HttpMethod.PUT, "/order", orderBody },
				{ HttpMethod.PUT, "/order", "{}" }, { HttpMethod.DELETE, "/" + shortId, null } }) {
			HttpMethod method = (HttpMethod) call[0];
			String suffix = (String) call[1];
			MockHttpServletResponse h = api.send(normal, method, path(hidden) + suffix, (String) call[2]);
			MockHttpServletResponse m = api.send(normal, method, path(none) + suffix, (String) call[2]);
			assertThat(h.getStatus()).as(method + suffix).isEqualTo(404).isEqualTo(m.getStatus());
			assertThat(h.getContentAsString()).as(method + suffix)
				.isEqualTo(m.getContentAsString())
				.doesNotContain(SECRET)
				.doesNotContainIgnoringCase("hidden");
		}
		// nothing happened to the hidden entry's shorts; full mode sees them
		assertThat(videos(list(full, hidden))).containsExactly("xizCjjwdhIw", "dQw4w9WgXcQ");
		assertThat(jdbc.queryForObject("select count(*) from entry_short", Integer.class)).isEqualTo(2);
	}

	@Test
	void theTrashKeepsTheShortsAndAPermanentDeleteRemovesThem() throws Exception {
		UUID heat = api.createId(normal, movie("Heat"));
		add(normal, heat, "xizCjjwdhIw", "dQw4w9WgXcQ");
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);

		// a trashed entry is the same 404 on every call
		assertThat(api.get(normal, path(heat)).getStatus()).isEqualTo(404);
		assertThat(add(normal, heat, "auQMz7wBCM0").getStatus()).isEqualTo(404);
		assertThat(jdbc.queryForObject("select count(*) from entry_short", Integer.class)).isEqualTo(2);

		assertThat(api.post(normal, "/api/trash/" + heat + "/restore").getStatus() / 100).isEqualTo(2);
		assertThat(videos(list(normal, heat))).containsExactly("xizCjjwdhIw", "dQw4w9WgXcQ");

		api.delete(normal, "/api/entries/" + heat);
		assertThat(api.delete(normal, "/api/trash/" + heat).getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from entry_short", Integer.class)).isZero();
	}

	@Test
	void theDatabaseRefusesAKeyThatIsNoStoredForm() {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into entry (id, type, title) values (?, 'MOVIE', 'x')", id);
		for (String bad : List.of("https://youtu.be/xizCjjwdhIw", "dailymotion:x8abc12", "instagram:abc",
				"instagram:DHYnmSYppVC", "xizCjjwdhI", "xizCjjwdhIw1")) {
			org.assertj.core.api.Assertions
				.assertThatThrownBy(() -> jdbc.update(
						"insert into entry_short (id, entry_id, video_key, position) values (?, ?, ?, 0)",
						UUID.randomUUID(), id, bad))
				.as(bad)
				.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
		}
		jdbc.update("insert into entry_short (id, entry_id, video_key, position) values (?, ?, 'xizCjjwdhIw', 0)",
				UUID.randomUUID(), id);
	}

}
