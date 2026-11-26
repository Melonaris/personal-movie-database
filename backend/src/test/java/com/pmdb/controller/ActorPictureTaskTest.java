package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * Actor picture tasks end to end (step 25, plan.md → Feature 16): the unknown mark ("Leave empty",
 * {@code PUT / DELETE /api/people/{id}/picture-unknown}), its rules (setting a picture clears it, removing one doesn't
 * set it, V12's CHECK as the backstop) and export file version 8. The normal-mode leak cases are in
 * HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class ActorPictureTaskTest {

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

	private void role(UUID entry, UUID person) {
		jdbc.update("insert into entry_cast (id, entry_id, person_id) values (?, ?, ?)", UUID.randomUUID(), entry,
				person);
	}

	/** An actor without a picture with a role on a new visible movie. */
	private UUID actor(String name) throws Exception {
		UUID person = person(name, null, false);
		role(api.createId(normal, movie(name + "'s movie")), person);
		return person;
	}

	private boolean marked(UUID person) {
		return jdbc.queryForObject("select picture_unknown from person where id = ?", Boolean.class, person);
	}

	private MockHttpServletResponse mark(Cookie session, UUID person) throws Exception {
		return api.send(session, HttpMethod.PUT, "/api/people/" + person + "/picture-unknown", null);
	}

	private MockHttpServletResponse unmark(Cookie session, UUID person) throws Exception {
		return api.delete(session, "/api/people/" + person + "/picture-unknown");
	}

	private JsonNode personOf(Cookie session, UUID person) throws Exception {
		return ok(api.get(session, "/api/people/" + person + "/entries")).get("person");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The mark (25.1)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void leaveEmptySetsTheMarkAndDeleteClearsIt() throws Exception {
		UUID person = actor("Ann");
		assertThat(personOf(normal, person).has("pictureUnknown")).as("false is not sent").isFalse();

		MockHttpServletResponse set = mark(normal, person);
		assertThat(set.getStatus()).isEqualTo(204);
		assertThat(set.getContentAsString()).isEmpty();
		assertThat(marked(person)).isTrue();
		assertThat(personOf(normal, person).get("pictureUnknown").asBoolean()).isTrue();
		assertThat(personOf(full, person).get("pictureUnknown").asBoolean()).isTrue();
		// setting it twice is fine
		assertThat(mark(normal, person).getStatus()).isEqualTo(204);

		assertThat(unmark(normal, person).getStatus()).isEqualTo(204);
		assertThat(marked(person)).isFalse();
		assertThat(personOf(normal, person).has("pictureUnknown")).isFalse();
		assertThat(unmark(normal, person).getStatus()).isEqualTo(204);
	}

	@Test
	void settingAPictureClearsTheMarkAndRemovingOneDoesNotSetIt() throws Exception {
		UUID person = actor("Ann");
		assertThat(mark(full, person).getStatus()).isEqualTo(204);

		JsonNode set = ok(api.send(normal, HttpMethod.PUT, "/api/people/" + person + "/picture",
				"{\"pictureUrl\":\"https://example.org/a.jpg\"}"));
		assertThat(set.has("pictureUnknown")).isFalse();
		assertThat(marked(person)).isFalse();

		assertThat(api.delete(normal, "/api/people/" + person + "/picture").getStatus()).isEqualTo(204);
		assertThat(marked(person)).isFalse();
	}

	@Test
	void anActorWithAPictureCannotBeMarked() throws Exception {
		UUID person = person("Pictured", "https://example.org/a.jpg", false);
		role(api.createId(normal, movie("Heat")), person);

		MockHttpServletResponse r = mark(normal, person);
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/pictureUnknown").asString())
			.isEqualTo("is only possible while the actor has no picture");
		assertThat(marked(person)).isFalse();
		// clearing is always allowed
		assertThat(unmark(normal, person).getStatus()).isEqualTo(204);
	}

	@Test
	void theCheckKeepsTheMarkAndAPictureApart() {
		UUID pictured = person("Pictured", "https://example.org/a.jpg", false);
		assertThatThrownBy(() -> jdbc.update("update person set picture_unknown = true where id = ?", pictured))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("person_picture_unknown_check");
		UUID marked = person("Marked", null, false);
		jdbc.update("update person set picture_unknown = true where id = ?", marked);
		assertThatThrownBy(
				() -> jdbc.update("update person set picture_url = 'https://example.org/b.jpg' where id = ?", marked))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("person_picture_unknown_check");
	}

	@Test
	void anUnknownActorIsA404AndFullModeMarksAHiddenOne() throws Exception {
		UUID none = UUID.randomUUID();
		assertThat(mark(normal, none).getStatus()).isEqualTo(404);
		assertThat(unmark(normal, none).getStatus()).isEqualTo(404);
		assertThat(mark(full, none).getStatus()).isEqualTo(404);

		UUID hidden = person("Hidden", null, true);
		role(api.createId(normal, movie("Heat")), hidden);
		assertThat(mark(normal, hidden).getStatus()).isEqualTo(404);
		assertThat(marked(hidden)).isFalse();
		assertThat(mark(full, hidden).getStatus()).isEqualTo(204);
		assertThat(marked(hidden)).isTrue();
		assertThat(unmark(normal, hidden).getStatus()).isEqualTo(404);
		assertThat(marked(hidden)).isTrue();
		assertThat(unmark(full, hidden).getStatus()).isEqualTo(204);
		assertThat(marked(hidden)).isFalse();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Export file version 8 (25.1)
	// -----------------------------------------------------------------------------------------------------------------

	private static JsonNode exportedPerson(JsonNode export, String name) {
		for (JsonNode p : export.get("people")) {
			if (p.get("name").asString().equals(name)) {
				return p;
			}
		}
		throw new AssertionError("no " + name + " in " + export.get("people"));
	}

	private MockHttpServletResponse importFile(Cookie session, String file) throws Exception {
		return api.send(session, HttpMethod.POST, "/api/import", file);
	}

	private boolean markedByName(String name) {
		return jdbc.queryForObject("select picture_unknown from person where name = ?", Boolean.class, name);
	}

	@Test
	void theExportIsVersion8WithEveryActorsMark() throws Exception {
		UUID ann = actor("Ann");
		actor("Bob");
		mark(normal, ann);

		for (Cookie session : new Cookie[] { normal, full }) {
			JsonNode export = ok(api.get(session, "/api/export"));
			assertThat(export.get("version").asInt()).isEqualTo(8);
			assertThat(exportedPerson(export, "Ann").get("pictureUnknown").asBoolean()).isTrue();
			assertThat(exportedPerson(export, "Bob").get("pictureUnknown").asBoolean()).isFalse();
		}
	}

	@Test
	void aVersion7FileImportsWithoutMarksAndAVersion8FileKeepsThem() throws Exception {
		String v7 = "{\"version\":7,\"people\":[{\"id\":\"a\",\"name\":\"Old\"}],"
				+ "\"entries\":[{\"type\":\"MOVIE\",\"title\":\"Old movie\",\"cast\":[{\"person\":\"a\"}]}]}";
		assertThat(importFile(normal, v7).getStatus()).isEqualTo(200);
		assertThat(markedByName("Old")).isFalse();

		String v8 = "{\"version\":8,\"people\":["
				+ "{\"id\":\"a\",\"name\":\"Marked\",\"pictureUnknown\":true},"
				+ "{\"id\":\"b\",\"name\":\"Pictured\",\"pictureUrl\":\"https://example.org/p.jpg\",\"pictureUnknown\":true},"
				+ "{\"id\":\"c\",\"name\":\"Plain\",\"pictureUnknown\":false}],"
				+ "\"entries\":[{\"type\":\"MOVIE\",\"title\":\"New movie\","
				+ "\"cast\":[{\"person\":\"a\"},{\"person\":\"b\"},{\"person\":\"c\"}]}]}";
		assertThat(importFile(normal, v8).getStatus()).isEqualTo(200);
		assertThat(markedByName("Marked")).isTrue();
		assertThat(markedByName("Pictured")).as("the picture wins").isFalse();
		assertThat(jdbc.queryForObject("select picture_url from person where name = 'Pictured'", String.class))
			.isEqualTo("https://example.org/p.jpg");
		assertThat(markedByName("Plain")).isFalse();

		// export, wipe, import gives the same marks
		JsonNode before = ok(api.get(full, "/api/export"));
		TestData.wipe(jdbc);
		full = AuthTestSupport.full(mvc);
		assertThat(importFile(full, before.toString()).getStatus()).isEqualTo(200);
		assertThat(markedByName("Marked")).isTrue();
		assertThat(markedByName("Old")).isFalse();
		assertThat(markedByName("Pictured")).isFalse();
	}

	@Test
	void aVersion9FileIsRefused() throws Exception {
		MockHttpServletResponse r = importFile(normal, "{\"version\":9,\"entries\":[]}");
		assertThat(r.getStatus()).isEqualTo(400);
		assertThat(read(r).at("/errors/version").asString()).isEqualTo("is not a supported export version");
	}

}
