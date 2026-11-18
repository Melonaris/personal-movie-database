package com.pmdb.controller;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/** Tags and genres with their own hidden flag. */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class LabelTest {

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

	private MockHttpServletResponse patchLabel(Cookie session, String kind, UUID id, String json) throws Exception {
		return mvc.perform(patch("/api/" + kind + "/" + id).cookie(session).contentType(MediaType.APPLICATION_JSON).content(json))
			.andReturn()
			.getResponse();
	}

	private UUID tagId(String name, boolean hidden) {
		return jdbc.queryForObject("select id from tag where name = ? and hidden = ?", UUID.class, name, hidden);
	}

	private UUID insertGenre(String name, boolean hidden) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into genre (id, name, hidden) values (?, ?, ?)", id, name, hidden);
		return id;
	}

	private List<String> linkedTags(UUID entry) {
		return jdbc.queryForList("select t.name || ':' || t.hidden from entry_tag et join tag t on t.id = et.tag_id"
				+ " where et.entry_id = ? order by 1", String.class, entry);
	}

	private List<String> linkedGenres(UUID entry) {
		return jdbc.queryForList("select g.name || ':' || g.hidden from entry_genre eg join genre g on g.id = eg.genre_id"
				+ " where eg.entry_id = ? order by 1", String.class, entry);
	}

	private static List<String> names(JsonNode array) {
		List<String> result = new ArrayList<>();
		array.forEach(n -> result.add(n.get("name").asString()));
		return result;
	}

	/** An entry carrying the visible tag "fun" and the hidden tag "secret", made in full mode. */
	private UUID entryWithHiddenTag() throws Exception {
		UUID id = api.createId(full, movie("Heat").known("tag", List.of("fun", "secret")));
		assertThat(patchLabel(full, "tags", tagId("secret", false), "{\"hidden\":true}").getStatus()).isEqualTo(200);
		return id;
	}

	@Test
	void tagsAreWrittenAsANameList() throws Exception {
		JsonNode e = read(api.create(normal, movie("Heat").known("tag", List.of("comfort watch", " rainy day "))));
		assertThat(e.at("/fieldStates/tag").asString()).isEqualTo("KNOWN");
		assertThat(names(e.get("tags"))).containsExactly("comfort watch", "rainy day");
		UUID id = UUID.fromString(e.get("id").asString());
		// reuses the existing tag
		api.createId(normal, movie("Ronin").known("tag", List.of("rainy day")));
		assertThat(jdbc.queryForObject("select count(*) from tag where name = 'rainy day'", Integer.class)).isEqualTo(1);
		// clearing
		e = read(api.update(normal, id, body().missing("tag")));
		assertThat(e.at("/fieldStates/tag").asString()).isEqualTo("MISSING");
		assertThat(e.get("tags")).isEmpty();
	}

	@Test
	void tagsCantBeUnknownOrMalformed() throws Exception {
		assertThat(read(api.create(normal, movie("Heat").unknown("tag"))).at("/errors/tag").asString())
			.contains("can't be unknown");
		assertThat(api.create(normal, movie("Heat").known("tag", "not a list")).getStatus()).isEqualTo(400);
		assertThat(api.create(normal, movie("Heat").known("tag", List.of(" "))).getStatus()).isEqualTo(400);
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void hiddenTagsAreLeftOutOfEntriesInNormalMode() throws Exception {
		UUID id = entryWithHiddenTag();
		MockHttpServletResponse r = api.entry(normal, id);
		JsonNode e = read(r);
		assertThat(names(e.get("tags"))).containsExactly("fun");
		assertThat(e.at("/fieldStates/tag").asString()).isEqualTo("KNOWN");
		assertThat(r.getContentAsString()).doesNotContain("secret").doesNotContainIgnoringCase("hidden");
		assertThat(read(api.get(normal, "/api/entries")).toString()).doesNotContain("secret");

		JsonNode f = read(api.entry(full, id));
		assertThat(f.get("tags").toString()).contains("{\"id\":\"" + tagId("secret", true) + "\",\"name\":\"secret\",\"hidden\":true}");
	}

	@Test
	void aNormalModeTagEditKeepsHiddenTagLinks() throws Exception {
		UUID id = entryWithHiddenTag();
		assertThat(api.update(normal, id, body().known("tag", List.of("new"))).getStatus()).isEqualTo(200);
		assertThat(linkedTags(id)).containsExactly("new:false", "secret:true");
		assertThat(api.update(normal, id, body().missing("tag")).getStatus()).isEqualTo(200);
		assertThat(linkedTags(id)).containsExactly("secret:true");
		// full mode sees and sets everything
		assertThat(api.update(full, id, body().known("tag", List.of("fun"))).getStatus()).isEqualTo(200);
		assertThat(linkedTags(id)).containsExactly("fun:false");
	}

	@Test
	void creatingATagNamedLikeAHiddenOneSucceedsAsASeparateVisibleTag() throws Exception {
		UUID hiddenEntry = entryWithHiddenTag();
		UUID id = api.createId(normal, movie("Ronin").known("tag", List.of("secret")));
		assertThat(linkedTags(id)).containsExactly("secret:false");
		assertThat(linkedTags(hiddenEntry)).containsExactly("fun:false", "secret:true");
		assertThat(jdbc.queryForObject("select count(*) from tag where name = 'secret'", Integer.class)).isEqualTo(2);
	}

	@Test
	void fullModeLinksAnExistingHiddenTagByName() throws Exception {
		entryWithHiddenTag();
		UUID id = api.createId(full, movie("Ronin").known("tag", List.of("secret")));
		assertThat(linkedTags(id)).containsExactly("secret:true");
	}

	@Test
	void autocompleteOffersOnlyVisibleTagsUsedByVisibleEntries() throws Exception {
		entryWithHiddenTag(); // fun (visible), secret (hidden) on a visible entry
		api.createId(full, movie("Hidden one").with("hidden", true).known("tag", List.of("only on hidden entry")));
		UUID trashed = api.createId(normal, movie("Trashed").known("tag", List.of("only in trash")));
		jdbc.update("update entry set deleted_at = now() where id = ?", trashed);
		api.createId(normal, movie("Ronin").known("tag", List.of("Funny")));

		assertThat(names(read(api.get(normal, "/api/tags")))).containsExactly("fun", "Funny");
		assertThat(names(read(api.get(normal, "/api/tags?q=FUN")))).containsExactly("fun", "Funny");
		assertThat(names(read(api.get(normal, "/api/tags?q=secret")))).isEmpty();
		assertThat(names(read(api.get(normal, "/api/tags?q=only")))).isEmpty();
		assertThat(api.get(normal, "/api/tags").getContentAsString()).doesNotContainIgnoringCase("hidden");

		JsonNode fullList = read(api.get(full, "/api/tags"));
		assertThat(names(fullList)).containsExactly("fun", "Funny", "only in trash", "only on hidden entry", "secret");
		assertThat(fullList.toString()).contains("\"name\":\"secret\",\"hidden\":true");
	}

	@Test
	void hiddenGenresAreLeftOutOfEntriesAndAutocomplete() throws Exception {
		UUID drama = insertGenre("Drama", false);
		UUID secret = insertGenre("Secret genre", true);
		UUID id = api.createId(full, movie("Heat").known("genre", List.of("Drama", "Secret genre")));
		jdbc.update("insert into genre (id, name) values (?, 'Unused')", UUID.randomUUID());
		assertThat(jdbc.queryForList("select genre_id from entry_genre where entry_id = ?", UUID.class, id))
			.containsExactlyInAnyOrder(drama, secret);

		MockHttpServletResponse r = api.entry(normal, id);
		assertThat(names(read(r).get("genres"))).containsExactly("Drama");
		assertThat(r.getContentAsString()).doesNotContain("Secret genre");
		assertThat(names(read(api.get(normal, "/api/genres")))).containsExactly("Drama");
		assertThat(names(read(api.get(full, "/api/genres")))).containsExactly("Drama", "Secret genre", "Unused");

		// normal-mode genre edit keeps the hidden link and creates a separate visible genre for a hidden name
		assertThat(api.update(normal, id, body().known("genre", List.of("Secret genre"))).getStatus()).isEqualTo(200);
		assertThat(jdbc.queryForList("select g.name || ':' || g.hidden from entry_genre eg join genre g on g.id = eg.genre_id"
				+ " where eg.entry_id = ? order by 1", String.class, id))
			.containsExactly("Secret genre:false", "Secret genre:true");
	}

	@Test
	void onlyFullModeCanHideALabel() throws Exception {
		UUID entry = api.createId(normal, movie("Heat").known("tag", List.of("fun")));
		UUID fun = tagId("fun", false);
		// normal mode: the hidden property is ignored like any unknown one
		MockHttpServletResponse r = patchLabel(normal, "tags", fun, "{\"hidden\":true}");
		assertThat(r.getStatus()).isEqualTo(200);
		assertThat(r.getContentAsString()).isEqualTo("{\"id\":\"" + fun + "\",\"name\":\"fun\"}");
		assertThat(tagId("fun", false)).isEqualTo(fun);

		assertThat(read(patchLabel(full, "tags", fun, "{\"hidden\":true}")).get("hidden").asBoolean()).isTrue();
		assertThat(names(read(api.entry(normal, entry)).get("tags"))).isEmpty();
	}

	@Test
	void aHiddenLabelIsA404InNormalModeLikeANonexistentOne() throws Exception {
		entryWithHiddenTag();
		MockHttpServletResponse hidden = patchLabel(normal, "tags", tagId("secret", true), "{}");
		MockHttpServletResponse none = patchLabel(normal, "tags", UUID.randomUUID(), "{}");
		assertThat(hidden.getStatus()).isEqualTo(404).isEqualTo(none.getStatus());
		assertThat(hidden.getContentAsString()).isEqualTo(none.getContentAsString()).isEmpty();
	}

	@Test
	void hidingATagNamedLikeAnExistingHiddenTagMergesThem() throws Exception {
		UUID first = entryWithHiddenTag(); // links hidden "secret"
		UUID second = api.createId(normal, movie("Ronin").known("tag", List.of("secret")));
		UUID visibleSecret = tagId("secret", false);
		JsonNode merged = read(patchLabel(full, "tags", visibleSecret, "{\"hidden\":true}"));
		assertThat(merged.get("id").asString()).isEqualTo(tagId("secret", true).toString());
		assertThat(jdbc.queryForObject("select count(*) from tag where name = 'secret'", Integer.class)).isEqualTo(1);
		assertThat(linkedTags(first)).containsExactly("fun:false", "secret:true");
		assertThat(linkedTags(second)).containsExactly("secret:true");
	}

	@Test
	void tagNamesAreLinkedIgnoringCase() throws Exception {
		UUID first = api.createId(normal, movie("Heat").known("tag", List.of("Comfort")));
		UUID second = api.createId(normal, movie("Ronin").known("tag", List.of("comfort")));
		assertThat(jdbc.queryForObject("select count(*) from tag where lower(name) = 'comfort'", Integer.class)).isEqualTo(1);
		assertThat(linkedTags(second)).containsExactly("Comfort:false");
		// two spellings in one request are one tag, with the first spelling
		UUID third = api.createId(normal, movie("Thief").known("tag", List.of("rainy DAY", "Rainy day")));
		assertThat(linkedTags(third)).containsExactly("rainy DAY:false");
		// an entry keeps its tag when only the spelling changes
		assertThat(api.update(normal, first, body().known("tag", List.of("COMFORT"))).getStatus()).isEqualTo(200);
		assertThat(linkedTags(first)).containsExactly("Comfort:false");
		assertThat(jdbc.queryForObject("select count(*) from tag", Integer.class)).isEqualTo(2);
	}

	@Test
	void linkingIgnoringCaseKeepsTheHiddenRules() throws Exception {
		UUID hiddenEntry = entryWithHiddenTag(); // hidden "secret"
		// normal mode never links the hidden tag, whatever the spelling
		JsonNode e = read(api.create(normal, movie("Ronin").known("tag", List.of("Secret"))));
		UUID id = UUID.fromString(e.get("id").asString());
		assertThat(linkedTags(id)).containsExactly("Secret:false");
		assertThat(e.toString()).doesNotContain("secret").doesNotContainIgnoringCase("hidden");
		assertThat(linkedTags(hiddenEntry)).containsExactly("fun:false", "secret:true");
		// full mode takes the visible one first, and the hidden one if there is no visible one
		assertThat(linkedTags(api.createId(full, movie("Thief").known("tag", List.of("SECRET"))))).containsExactly("Secret:false");
		assertThat(linkedTags(api.createId(full, movie("Collateral").known("tag", List.of("FUN"))))).containsExactly("fun:false");
	}

	@Test
	void hidingATagMergesItWithAHiddenCaseVariant() throws Exception {
		UUID first = entryWithHiddenTag(); // hidden "secret"
		UUID second = api.createId(normal, movie("Ronin").known("tag", List.of("Secret")));
		JsonNode merged = read(patchLabel(full, "tags", tagId("Secret", false), "{\"hidden\":true}"));
		assertThat(merged.get("id").asString()).isEqualTo(tagId("secret", true).toString());
		assertThat(jdbc.queryForObject("select count(*) from tag where lower(name) = 'secret'", Integer.class)).isEqualTo(1);
		assertThat(linkedTags(first)).containsExactly("fun:false", "secret:true");
		assertThat(linkedTags(second)).containsExactly("secret:true");
	}

	@Test
	void genreNamesAreLinkedIgnoringCase() throws Exception {
		insertGenre("Drama", false);
		insertGenre("Secret genre", true);
		UUID id = api.createId(normal, movie("Heat").known("genre", List.of("drama", "DRAMA")));
		assertThat(linkedGenres(id)).containsExactly("Drama:false");
		// full mode links the hidden genre of another spelling
		assertThat(linkedGenres(api.createId(full, movie("Ronin").known("genre", List.of("SECRET GENRE")))))
			.containsExactly("Secret genre:true");
		// normal mode never does: it gets a new visible genre
		JsonNode e = read(api.create(normal, movie("Thief").known("genre", List.of("secret Genre"))));
		assertThat(linkedGenres(UUID.fromString(e.get("id").asString()))).containsExactly("secret Genre:false");
		assertThat(e.toString()).doesNotContain("Secret genre").doesNotContainIgnoringCase("hidden");
		assertThat(jdbc.queryForObject("select count(*) from genre", Integer.class)).isEqualTo(3);
	}

}
