package com.pmdb.controller;

import static com.pmdb.controller.CollectionApi.body;
import static com.pmdb.controller.CollectionApi.ids;
import static com.pmdb.controller.CollectionApi.named;
import static com.pmdb.controller.CollectionApi.strings;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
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

/**
 * Collections end to end (step 28, plan.md → Feature 20): the list and one collection's page, create with the first
 * members, the edit of the own fields and parents, the child links, loops, the top level and the rescue, the removal
 * rule for a parent left empty, counts and collage, validation, and the full response. The entry members, delete and
 * the entry list come with step 28.3; the normal-mode leak cases are in HiddenModeLeakTest.
 */
@Import({ TestcontainersConfiguration.class, TmdbWireMockConfiguration.class })
@SpringBootTest
@AutoConfigureMockMvc
class CollectionApiTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	EntryApi api;

	CollectionApi collections;

	Cookie normal;

	Cookie full;

	UUID alien;

	UUID dune;

	UUID heat;

	UUID zodiac;

	@BeforeEach
	void login() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		collections = new CollectionApi(mvc);
		normal = AuthTestSupport.normal(mvc);
		full = AuthTestSupport.full(mvc);
		alien = api.createId(normal, movie("Alien").known("posterPath", "/alien.jpg"));
		dune = api.createId(normal, movie("dune").known("posterPath", "/dune.jpg"));
		heat = api.createId(normal, movie("Heat").known("posterPath", "/heat.jpg"));
		zodiac = api.createId(normal, movie("Zodiac"));
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Create and read
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aCollectionIsCreatedWithItsFirstMembersAndShownWithItsCounts() throws Exception {
		MockHttpServletResponse created = collections.create(normal,
				named("  Marvel  ", heat, alien).with("description", "  The saga  "));
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		JsonNode marvel = read(created);
		assertThat(marvel.get("name").asString()).isEqualTo("Marvel");
		assertThat(marvel.get("description").asString()).isEqualTo("The saga");
		assertThat(marvel.get("topLevel").asBoolean()).isTrue();
		assertThat(ids(marvel.get("parentIds"))).isEmpty();
		assertThat(marvel.get("memberCount").asInt()).isEqualTo(2);
		assertThat(marvel.get("childCount").asInt()).isZero();
		assertThat(marvel.get("entryCount").asInt()).isEqualTo(2);
		assertThat(ids(marvel.get("posterPaths"))).containsExactly("/alien.jpg", "/heat.jpg");
		// the normal response has none of the full properties
		assertThat(marvel.has("hidden")).isFalse();
		assertThat(marvel.has("hasHiddenContent")).isFalse();
		assertThat(marvel.has("onlyInFullMode")).isFalse();
		UUID marvelId = UUID.fromString(marvel.get("id").asString());

		UUID phase = collections.createId(normal, named("Phase One", dune, zodiac).parents(marvelId));
		JsonNode phaseListed = collections.listed(normal, phase);
		assertThat(phaseListed.get("topLevel").asBoolean()).isFalse();
		assertThat(ids(phaseListed.get("parentIds"))).containsExactly(marvelId.toString());

		// counts are the direct members (1 sub-collection + 2 entries), the collage the entries within, by title
		JsonNode marvelListed = collections.listed(normal, marvelId);
		assertThat(marvelListed.get("memberCount").asInt()).isEqualTo(3);
		assertThat(marvelListed.get("childCount").asInt()).isEqualTo(1);
		assertThat(marvelListed.get("entryCount").asInt()).isEqualTo(2);
		assertThat(ids(marvelListed.get("posterPaths"))).containsExactly("/alien.jpg", "/dune.jpg", "/heat.jpg");
		// names aren't unique (the same name ignoring case is ordered by id)
		collections.createId(normal, named("marvel", zodiac));
		assertThat(collections.names(normal)).containsExactlyInAnyOrder("Marvel", "marvel", "Phase One")
			.endsWith("Phase One");
	}

	@Test
	void theCollagePicksUpToFourDistinctPostersByTitleAndSkipsTrashedEntries() throws Exception {
		UUID extra = api.createId(normal, movie("Bravo").known("posterPath", "/bravo.jpg"));
		UUID trashed = api.createId(normal, movie("Aardvark").known("posterPath", "/aardvark.jpg"));
		UUID inner = collections.createId(normal, named("Inner", alien, dune, trashed));
		UUID outer = collections.createId(normal, named("Outer", alien, heat, extra).children(inner));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);

		JsonNode listed = collections.listed(normal, outer);
		assertThat(ids(listed.get("posterPaths"))).containsExactly("/alien.jpg", "/bravo.jpg", "/dune.jpg", "/heat.jpg");
		assertThat(listed.get("entryCount").asInt()).isEqualTo(3);
		assertThat(collections.listed(normal, inner).get("entryCount").asInt()).isEqualTo(2);
	}

	@Test
	void oneCollectionsPageHasItsParentsChildrenAndEntryIds() throws Exception {
		UUID saga = collections.createId(normal, named("Saga", heat));
		UUID favourites = collections.createId(normal, named("Favourites", zodiac));
		UUID middle = collections.createId(normal, named("Middle", alien, dune).parents(saga, favourites));
		UUID b = collections.createId(normal, named("b child", heat).parents(middle));
		UUID a = collections.createId(normal, named("A child", heat).parents(middle));

		JsonNode page = ok(collections.get(normal, middle));
		assertThat(page.at("/collection/id").asString()).isEqualTo(middle.toString());
		assertThat(page.at("/collection/memberCount").asInt()).isEqualTo(4);
		assertThat(page.get("parents").findValuesAsString("name")).containsExactly("Favourites", "Saga");
		assertThat(page.get("children").findValuesAsString("id")).containsExactlyElementsOf(strings(a, b));
		assertThat(ids(page.get("entryIds"))).containsExactlyElementsOf(strings(alien, dune));

		assertThat(collections.get(normal, UUID.randomUUID()).getStatus()).isEqualTo(404);
		assertThat(collections.get(normal, heat).getStatus()).isEqualTo(404);
	}

	@Test
	void aCreateNeedsAMemberAndChecksItsFieldsAndIds() throws Exception {
		assertThat(errors(collections.create(normal, named("Empty")))).containsExactlyEntriesOf(
				Map.of("members", "add at least one entry or collection"));
		assertThat(errors(collections.create(normal, named("Empty").with("entryIds", List.of()).children())))
			.containsEntry("members", "add at least one entry or collection");
		assertThat(errors(collections.create(normal, named("   ", heat)))).containsEntry("name", "is required");
		assertThat(errors(collections.create(normal, body().with("entryIds", List.of(heat))))).containsEntry("name",
				"is required");
		assertThat(errors(collections.create(normal, named("x".repeat(101), heat)))).containsEntry("name",
				"must be at most 100 characters");
		assertThat(collections.create(normal, named("x".repeat(100), heat)).getStatus()).isEqualTo(201);
		assertThat(errors(collections.create(normal, named("Long", heat).with("description", "d".repeat(2001)))))
			.containsEntry("description", "must be at most 2000 characters");

		UUID trashed = api.createId(normal, movie("Gone"));
		api.delete(normal, "/api/entries/" + trashed);
		UUID saga = collections.createId(normal, named("Saga", heat));
		List<UUID> withNull = new ArrayList<>(List.of(heat));
		withNull.add(null);
		assertThat(errors(collections.create(normal, named("Bad", trashed, UUID.randomUUID()).children(heat)
			.parents(UUID.randomUUID(), saga)))).containsExactlyInAnyOrderEntriesOf(Map.of("entryIds[0]",
					"is not an entry", "entryIds[1]", "is not an entry", "childIds[0]", "is not a collection",
					"parentIds[0]", "is not a collection"));
		assertThat(errors(collections.create(normal, named("Bad").with("entryIds", withNull))))
			.containsExactlyEntriesOf(Map.of("entryIds[1]", "is not an entry"));
		assertThat(errors(collections.create(normal,
				named("Big", heat).with("parentIds", Collections.nCopies(51, saga)))))
			.containsEntry("parentIds", "must have at most 50 collections");
		assertThat(errors(collections.create(normal, named("Big").with("entryIds", Collections.nCopies(201, heat)))))
			.containsEntry("entryIds", "must have at most 200 entries");
		assertThat(errors(collections.create(normal, named("Big").with("childIds", Collections.nCopies(201, saga)))))
			.containsEntry("childIds", "must have at most 200 collections");
		assertThat(errors(api.send(normal, HttpMethod.POST, "/api/collections",
				"{\"name\":\"Typed\",\"entryIds\":[\"nope\"]}"))).containsKey("entryIds");
		// nothing of the refused creates was saved; the same id twice counts once
		assertThat(collections.names(normal)).containsExactly("Saga", "x".repeat(100));
		UUID twice = collections.createId(normal, named("Twice", heat, heat));
		assertThat(collections.listed(normal, twice).get("entryCount").asInt()).isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Edit
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void anEditChangesOnlyWhatItCarries() throws Exception {
		UUID saga = collections.createId(normal, named("Saga", heat).with("description", "Old"));
		Timestamp before = updatedAt(saga);

		JsonNode renamed = ok(collections.update(normal, saga, body().with("name", " New name ")));
		assertThat(renamed.get("name").asString()).isEqualTo("New name");
		assertThat(renamed.get("description").asString()).isEqualTo("Old");
		assertThat(updatedAt(saga)).isAfter(before);

		JsonNode cleared = ok(collections.update(normal, saga, body().with("description", null)));
		assertThat(cleared.has("description")).isFalse();
		assertThat(cleared.get("name").asString()).isEqualTo("New name");

		assertThat(errors(collections.update(normal, saga, body().with("name", null)))).containsEntry("name",
				"is required");
		assertThat(errors(collections.update(normal, saga, body().with("description", "d".repeat(2001)))))
			.containsEntry("description", "must be at most 2000 characters");
		assertThat(collections.update(normal, UUID.randomUUID(), body().with("name", "x")).getStatus()).isEqualTo(404);
		// an edit of the links never touches updatedAt
		Timestamp edited = updatedAt(saga);
		UUID other = collections.createId(normal, named("Other", zodiac));
		assertThat(collections.addChild(normal, saga, other).getStatus()).isEqualTo(204);
		assertThat(updatedAt(saga)).isEqualTo(edited);
	}

	@Test
	void parentIdsReplaceTheParentsAndKeepTheTopLevelRule() throws Exception {
		UUID a = collections.createId(normal, named("A", heat));
		UUID b = collections.createId(normal, named("B", zodiac));
		UUID c = collections.createId(normal, named("C", dune));

		JsonNode moved = ok(collections.update(normal, c, body().parents(a, b)));
		assertThat(moved.get("topLevel").asBoolean()).isFalse();
		assertThat(ids(moved.get("parentIds"))).containsExactlyElementsOf(strings(a, b));

		JsonNode one = ok(collections.update(normal, c, body().parents(b)));
		assertThat(ids(one.get("parentIds"))).containsExactly(b.toString());
		assertThat(one.get("topLevel").asBoolean()).isFalse();

		JsonNode none = ok(collections.update(normal, c, body().with("parentIds", List.of())));
		assertThat(ids(none.get("parentIds"))).isEmpty();
		assertThat(none.get("topLevel").asBoolean()).isTrue();
		assertTopLevelInvariant();

		// null leaves the parents; an unknown parent is refused like any id the session can't see
		ok(collections.update(normal, c, body().parents(a)));
		assertThat(ids(ok(collections.update(normal, c, body().with("parentIds", null))).get("parentIds")))
			.containsExactly(a.toString());
		assertThat(errors(collections.update(normal, c, body().parents(a, UUID.randomUUID()))))
			.containsExactlyEntriesOf(Map.of("parentIds[1]", "is not a collection"));
	}

	@Test
	void aParentIdsEditThatWouldCloseALoopIsRefused() throws Exception {
		UUID top = collections.createId(normal, named("Top", heat));
		UUID middle = collections.createId(normal, named("Middle", zodiac).parents(top));
		UUID bottom = collections.createId(normal, named("Bottom", dune).parents(middle));

		assertThat(errors(collections.update(normal, top, body().parents(bottom))))
			.containsExactlyEntriesOf(Map.of("parentIds[0]", "would put the collection inside itself"));
		assertThat(errors(collections.update(normal, top, body().parents(UUID.randomUUID(), top))))
			.containsEntry("parentIds[1]", "would put the collection inside itself");
		// a parent the collection already has is no loop
		assertThat(collections.update(normal, bottom, body().parents(middle, top)).getStatus()).isEqualTo(200);
		assertThat(collections.listed(normal, top).get("topLevel").asBoolean()).isTrue();
	}

	@Test
	void aCreateWhoseChildReachesItsParentIsRefused() throws Exception {
		UUID top = collections.createId(normal, named("Top", heat));
		UUID middle = collections.createId(normal, named("Middle", zodiac).parents(top));

		assertThat(errors(collections.create(normal, named("Between", dune).parents(middle).children(top))))
			.containsExactlyEntriesOf(Map.of("childIds[0]", "would put the collection inside itself"));
		assertThat(errors(collections.create(normal, named("Both").parents(top).children(top))))
			.containsExactlyEntriesOf(Map.of("childIds[0]", "would put the collection inside itself"));
		// a create that takes a top-level collection in moves it in
		UUID box = collections.createId(normal, named("Box").children(top));
		assertThat(collections.listed(normal, top).get("topLevel").asBoolean()).isFalse();
		assertThat(collections.listed(normal, box).get("memberCount").asInt()).isEqualTo(1);
		assertTopLevelInvariant();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Child links
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void aChildLinkMovesTheChildInAndOutAndIsIdempotent() throws Exception {
		UUID parent = collections.createId(normal, named("Parent", heat));
		UUID child = collections.createId(normal, named("Child", zodiac));

		assertThat(collections.addChild(normal, parent, child).getStatus()).isEqualTo(204);
		assertThat(collections.addChild(normal, parent, child).getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from collection_child", Integer.class)).isEqualTo(1);
		assertThat(collections.listed(normal, child).get("topLevel").asBoolean()).isFalse();
		assertThat(collections.listed(normal, parent).get("childCount").asInt()).isEqualTo(1);

		assertThat(collections.removeChild(normal, parent, child).getStatus()).isEqualTo(204);
		assertThat(collections.removeChild(normal, parent, child).getStatus()).isEqualTo(204);
		assertThat(collections.listed(normal, child).get("topLevel").asBoolean()).isTrue();
		assertThat(collections.listed(normal, parent).get("childCount").asInt()).isZero();
		assertTopLevelInvariant();

		UUID unknown = UUID.randomUUID();
		for (MockHttpServletResponse r : List.of(collections.addChild(normal, unknown, child),
				collections.addChild(normal, parent, unknown), collections.removeChild(normal, unknown, child),
				collections.removeChild(normal, parent, unknown), collections.addChild(normal, parent, heat))) {
			assertThat(r.getStatus()).isEqualTo(404);
			assertThat(r.getContentAsString()).isEmpty();
		}
	}

	@Test
	void aChildLinkThatWouldCloseALoopIsRefused() throws Exception {
		UUID top = collections.createId(normal, named("Top", heat));
		UUID middle = collections.createId(normal, named("Middle", zodiac).parents(top));
		UUID bottom = collections.createId(normal, named("Bottom", dune).parents(middle));

		for (MockHttpServletResponse r : List.of(collections.addChild(normal, bottom, top),
				collections.addChild(normal, middle, top), collections.addChild(normal, top, top))) {
			assertThat(r.getStatus()).isEqualTo(400);
			assertThat(errors(r)).containsExactlyEntriesOf(Map.of("child", "would put the collection inside itself"));
		}
		// a shortcut down is no loop
		assertThat(collections.addChild(normal, top, bottom).getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from collection_child", Integer.class)).isEqualTo(3);
	}

	@Test
	void removingTheLastMemberDeletesTheParentAndUpward() throws Exception {
		UUID leaf = collections.createId(normal, named("Leaf", heat));
		UUID box = collections.createId(normal, named("Box").children(leaf));
		UUID crate = collections.createId(normal, named("Crate").children(box));
		UUID shelf = collections.createId(normal, named("Shelf", zodiac).children(crate));

		assertThat(collections.removeChild(normal, box, leaf).getStatus()).isEqualTo(204);

		// Box had only Leaf, Crate only Box: both are gone; Shelf keeps its entry
		assertThat(collections.get(normal, box).getStatus()).isEqualTo(404);
		assertThat(collections.get(normal, crate).getStatus()).isEqualTo(404);
		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?)", Integer.class, box,
				crate)).isZero();
		assertThat(collections.names(normal)).containsExactly("Leaf", "Shelf");
		assertThat(collections.listed(normal, leaf).get("topLevel").asBoolean()).isTrue();
		assertThat(collections.listed(normal, shelf).get("memberCount").asInt()).isEqualTo(1);
		// the entries stay in the library
		assertThat(api.entry(normal, heat).getStatus()).isEqualTo(200);
		assertTopLevelInvariant();
	}

	/**
	 * The removal rule in normal mode with hidden content left: the parent left without a visible member is stripped of
	 * its visible part and hidden (normal mode sees a delete), and its own parent that it filled goes too.
	 */
	@Test
	void aParentLeftWithOnlyHiddenContentIsStrippedAndHiddenInNormalMode() throws Exception {
		UUID secret = api.createId(full, movie("Secret").with("hidden", true));
		UUID child = collections.createId(normal, named("Child", heat));
		UUID mixed = collections.createId(full, named("Mixed", secret, zodiac).children(child));
		UUID outer = collections.createId(full, named("Outer").children(mixed));
		assertThat(api.delete(normal, "/api/entries/" + zodiac).getStatus()).isEqualTo(204);
		assertThat(collections.names(normal)).containsExactly("Child", "Mixed", "Outer");

		assertThat(collections.removeChild(normal, mixed, child).getStatus()).isEqualTo(204);

		assertThat(collections.names(normal)).containsExactly("Child");
		assertThat(collections.get(normal, mixed).getStatus()).isEqualTo(404);
		assertThat(collections.listed(normal, child).get("topLevel").asBoolean()).isTrue();
		// full mode finds Mixed hidden with only its hidden member (the trashed visible one's membership went with it)
		JsonNode mixedFull = collections.listed(full, mixed);
		assertThat(mixedFull.get("hidden").asBoolean()).isTrue();
		assertThat(mixedFull.get("entryCount").asInt()).isEqualTo(1);
		assertThat(mixedFull.get("childCount").asInt()).isZero();
		assertThat(mixedFull.get("topLevel").asBoolean()).isTrue();
		assertThat(jdbc.queryForObject("select count(*) from collection_entry where collection_id = ?", Integer.class,
				mixed)).isEqualTo(1);
		// Outer held only Mixed: deleted in both modes
		assertThat(collections.get(full, outer).getStatus()).isEqualTo(404);
		assertThat(jdbc.queryForObject("select count(*) from collection where id = ?", Integer.class, outer)).isZero();
		assertTopLevelInvariant();
	}

	@Test
	void editingAParentAwayAppliesTheRemovalRuleToIt() throws Exception {
		UUID child = collections.createId(normal, named("Child", heat));
		UUID wrapper = collections.createId(normal, named("Wrapper").children(child));
		UUID other = collections.createId(normal, named("Other", zodiac));

		JsonNode moved = ok(collections.update(normal, child, body().parents(other)));
		assertThat(ids(moved.get("parentIds"))).containsExactly(other.toString());
		assertThat(collections.get(normal, wrapper).getStatus()).isEqualTo(404);
		assertThat(collections.names(normal)).containsExactly("Child", "Other");
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Full mode
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void fullModeSetsTheHiddenFlagAndSeesTheMarks() throws Exception {
		UUID secret = api.createId(full, movie("Secret").with("hidden", true));
		UUID hidden = collections.createId(full, named("Hidden one", heat).with("hidden", true));
		UUID mixed = collections.createId(full, named("Mixed", heat, secret));
		UUID onlyHidden = collections.createId(full, named("Only hidden members", secret));
		UUID underHidden = collections.createId(full, named("Under hidden", zodiac).parents(hidden));

		JsonNode hiddenView = collections.listed(full, hidden);
		assertThat(hiddenView.get("hidden").asBoolean()).isTrue();
		assertThat(hiddenView.get("onlyInFullMode").asBoolean()).isFalse();
		assertThat(hiddenView.get("childCount").asInt()).isEqualTo(1);
		JsonNode mixedView = collections.listed(full, mixed);
		assertThat(mixedView.get("hidden").asBoolean()).isFalse();
		assertThat(mixedView.get("hasHiddenContent").asBoolean()).isTrue();
		assertThat(mixedView.get("onlyInFullMode").asBoolean()).isFalse();
		assertThat(mixedView.get("entryCount").asInt()).isEqualTo(2);
		assertThat(collections.listed(full, onlyHidden).get("onlyInFullMode").asBoolean()).isTrue();
		assertThat(collections.listed(full, underHidden).get("onlyInFullMode").asBoolean()).isTrue();
		assertThat(collections.listed(full, underHidden).get("hasHiddenContent").asBoolean()).isFalse();
		// a hidden child that exists is hidden content of its parent
		assertThat(collections.addChild(full, mixed, hidden).getStatus()).isEqualTo(204);
		assertThat(collections.listed(full, mixed).get("childCount").asInt()).isEqualTo(1);

		// normal mode sees only Mixed, with its visible entry
		assertThat(collections.names(normal)).containsExactly("Mixed");
		assertThat(collections.listed(normal, mixed).get("memberCount").asInt()).isEqualTo(1);

		// full mode hides and shows; a malformed hidden is a 400 there, ignored in normal mode
		assertThat(ok(collections.update(full, mixed, body().with("hidden", true))).get("hidden").asBoolean()).isTrue();
		assertThat(collections.names(normal)).isEmpty();
		assertThat(ok(collections.update(full, mixed, body().with("hidden", false))).get("hidden").asBoolean())
			.isFalse();
		assertThat(errors(collections.update(full, mixed, body().with("hidden", "yes")))).containsKey("hidden");
		assertThat(errors(collections.create(full, named("Bad", heat).with("hidden", "yes")))).containsKey("hidden");
		assertThat(collections.update(normal, mixed, body().with("hidden", "yes")).getStatus()).isEqualTo(200);
		UUID normalHidden = collections.createId(normal, named("Normal", heat).with("hidden", true));
		assertThat(collections.listed(full, normalHidden).get("hidden").asBoolean()).isFalse();
		assertThat(collections.update(normal, normalHidden, body().with("hidden", true)).getStatus()).isEqualTo(200);
		assertThat(collections.listed(full, normalHidden).get("hidden").asBoolean()).isFalse();
	}

	@Test
	void aCollectionWhoseOnlyEntryIsInTheTrashExistsInNeitherModeUntilItIsRestored() throws Exception {
		UUID only = collections.createId(normal, named("Only Zodiac", zodiac));
		assertThat(api.delete(normal, "/api/entries/" + zodiac).getStatus()).isEqualTo(204);
		assertThat(collections.listed(normal, only)).isNull();
		assertThat(collections.listed(full, only)).isNull();
		assertThat(collections.get(full, only).getStatus()).isEqualTo(404);

		assertThat(api.post(normal, "/api/trash/" + zodiac + "/restore").getStatus()).isEqualTo(200);
		assertThat(collections.listed(normal, only).get("entryCount").asInt()).isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------

	private Timestamp updatedAt(UUID id) {
		return jdbc.queryForObject("select updated_at from collection where id = ?", Timestamp.class, id);
	}

	private void assertTopLevelInvariant() {
		assertThat(jdbc.queryForObject("select count(*) from collection c where not c.top_level and not exists"
				+ " (select 1 from collection_child l where l.child_id = c.id)", Integer.class))
			.as("collections without parents that are not top level")
			.isZero();
	}

	private static Map<String, String> errors(MockHttpServletResponse r) throws Exception {
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(400);
		Map<String, String> errors = new java.util.LinkedHashMap<>();
		read(r).get("errors").properties().forEach(e -> errors.put(e.getKey(), e.getValue().asString()));
		return errors;
	}

}
