package com.pmdb.controller;

import static com.pmdb.controller.CollectionApi.body;
import static com.pmdb.controller.CollectionApi.ids;
import static com.pmdb.controller.CollectionApi.named;
import static com.pmdb.controller.CollectionApi.strings;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.ok;
import static com.pmdb.controller.EntryApi.read;
import static com.pmdb.controller.EntryApi.series;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.TmdbWireMockConfiguration;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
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
 * members, the edit of the own fields and parents, the child links, loops, the top level, the removal rule for a
 * parent left empty, counts and collage, validation, and the full response; since step 28.3 the entry members (one,
 * bulk, removing), delete, the removal rule after a permanent delete and Empty trash, trash and restore, the entry
 * list, an entry's collections and {@code collectionIds} on the entry create; since 28.3a the user's rules: the flag
 * fixed at creation, hidden and normal collections kept apart, an empty collection deleted whichever mode emptied it,
 * and the entry hide's 409 and {@code forceHidden}. The normal-mode leak cases are in HiddenModeLeakTest.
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
		assertThat(covers(marvel)).containsExactly("Alien /alien.jpg", "Heat /heat.jpg");
		// the normal response has none of the full properties
		assertThat(marvel.has("hidden")).isFalse();
		UUID marvelId = UUID.fromString(marvel.get("id").asString());

		UUID phase = collections.createId(normal, named("Phase One", dune, zodiac).parents(marvelId));
		JsonNode phaseListed = collections.listed(normal, phase);
		assertThat(phaseListed.get("topLevel").asBoolean()).isFalse();
		assertThat(ids(phaseListed.get("parentIds"))).containsExactly(marvelId.toString());

		// counts are the direct members (1 sub-collection + 2 entries), the cover the entries within, by title (Zodiac
		// has no poster: since step 28.17 it takes a tile too)
		JsonNode marvelListed = collections.listed(normal, marvelId);
		assertThat(marvelListed.get("memberCount").asInt()).isEqualTo(3);
		assertThat(marvelListed.get("childCount").asInt()).isEqualTo(1);
		assertThat(marvelListed.get("entryCount").asInt()).isEqualTo(2);
		assertThat(covers(marvelListed)).containsExactly("Alien /alien.jpg", "dune /dune.jpg", "Heat /heat.jpg", "Zodiac");
		// names aren't unique (the same name ignoring case is ordered by id)
		collections.createId(normal, named("marvel", zodiac));
		assertThat(collections.names(normal)).containsExactlyInAnyOrder("Marvel", "marvel", "Phase One")
			.endsWith("Phase One");
	}

	@Test
	void theCoverIsTheFirstFourEntriesByTitleWithOrWithoutAPosterAndSkipsTrashedEntries() throws Exception {
		UUID extra = api.createId(normal, movie("Bravo").known("posterPath", "/bravo.jpg"));
		UUID plain = api.createId(normal, movie("Casablanca"));
		UUID trashed = api.createId(normal, movie("Aardvark").known("posterPath", "/aardvark.jpg"));
		UUID inner = collections.createId(normal, named("Inner", alien, dune, trashed));
		UUID outer = collections.createId(normal, named("Outer", alien, heat, extra, plain).children(inner));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);

		// step 28.17: an entry without a poster takes its tile too (its own placeholder), by title
		JsonNode listed = collections.listed(normal, outer);
		assertThat(covers(listed)).containsExactly("Alien /alien.jpg", "Bravo /bravo.jpg", "Casablanca", "dune /dune.jpg");
		assertThat(listed.get("cover").get(2).has("posterPath")).isFalse();
		assertThat(listed.get("entryCount").asInt()).isEqualTo(4);
		assertThat(collections.listed(normal, inner).get("entryCount").asInt()).isEqualTo(2);
	}

	/** A cover's tiles as "title posterPath", or the title alone without a poster (step 28.17). */
	private static java.util.List<String> covers(JsonNode collection) {
		java.util.List<String> tiles = new java.util.ArrayList<>();
		for (JsonNode tile : collection.get("cover")) {
			tiles.add(tile.get("title").asString() + (tile.has("posterPath") ? " " + tile.get("posterPath").asString() : ""));
		}
		return tiles;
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
	}

	/**
	 * Rule 3 whichever mode empties a collection: a normal-mode permanent delete of the only (normal) entry of a hidden
	 * collection deletes it, and its hidden parent that held only it; a hidden collection that keeps something stays.
	 */
	@Test
	void anEmptyHiddenCollectionIsDeletedWhicheverModeEmptiedIt() throws Exception {
		UUID secret = api.createId(full, movie("Secret").with("hidden", true));
		UUID inner = collections.createId(full, named("Hidden inner", heat).with("hidden", true));
		UUID outer = collections.createId(full, named("Hidden outer").children(inner).with("hidden", true));
		UUID keeps = collections.createId(full, named("Hidden keeps", heat, secret).with("hidden", true));
		UUID normalOne = collections.createId(normal, named("Normal", heat, alien));
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);

		assertThat(api.delete(normal, "/api/trash/" + heat).getStatus()).isEqualTo(204);

		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?)", Integer.class, inner, outer))
			.isZero();
		assertThat(collections.listed(full, keeps).get("entryCount").asInt()).isEqualTo(1);
		assertThat(collections.listed(normal, normalOne).get("entryCount").asInt()).isEqualTo(1);
		assertThat(collections.names(full)).containsExactly("Hidden keeps", "Normal");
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
	void fullModeChoosesTheHiddenFlagAtCreationOnly() throws Exception {
		UUID secret = api.createId(full, movie("Secret").with("hidden", true));
		UUID hidden = collections.createId(full, named("Hidden one", heat, secret).with("hidden", true));
		UUID plain = collections.createId(full, named("Plain", heat));

		JsonNode hiddenView = collections.listed(full, hidden);
		assertThat(hiddenView.get("hidden").asBoolean()).isTrue();
		assertThat(hiddenView.get("entryCount").asInt()).isEqualTo(2);
		assertThat(hiddenView.has("hasHiddenContent")).isFalse();
		assertThat(hiddenView.has("onlyInFullMode")).isFalse();
		assertThat(collections.listed(full, plain).get("hidden").asBoolean()).isFalse();
		assertThat(collections.names(normal)).containsExactly("Plain");

		// the flag never changes: an edit's hidden is ignored in both modes
		assertThat(ok(collections.update(full, hidden, body().with("hidden", false))).get("hidden").asBoolean())
			.isTrue();
		assertThat(ok(collections.update(full, plain, body().with("hidden", true))).get("hidden").asBoolean())
			.isFalse();
		assertThat(collections.update(normal, plain, body().with("hidden", true)).getStatus()).isEqualTo(200);
		assertThat(collections.listed(full, plain).get("hidden").asBoolean()).isFalse();
		// a malformed hidden on create is a 400 in full mode, ignored in normal mode (always a normal collection)
		assertThat(errors(collections.create(full, named("Bad", heat).with("hidden", "yes")))).containsKey("hidden");
		UUID normalHidden = collections.createId(normal, named("Normal", heat).with("hidden", true));
		assertThat(collections.listed(full, normalHidden).get("hidden").asBoolean()).isFalse();
	}

	/** Hidden and normal collections are kept apart (plan.md → Feature 20, decision 4, "Kept apart"). */
	@Test
	void hiddenAndNormalCollectionsAreNeverLinkedAndANormalOneHoldsNoHiddenEntry() throws Exception {
		UUID secret = api.createId(full, movie("Secret").with("hidden", true));
		UUID hidden = collections.createId(full, named("Hidden", heat).with("hidden", true));
		UUID plain = collections.createId(full, named("Plain", heat));
		String mixed = "can't be linked: one is hidden and the other is not";
		String hiddenEntry = "is hidden; only a hidden collection can hold it";

		// create: parents, children and entries must fit the flag
		assertThat(errors(collections.create(full, named("N", alien).parents(hidden).children(hidden))))
			.containsExactlyInAnyOrderEntriesOf(Map.of("parentIds[0]", mixed, "childIds[0]", mixed));
		assertThat(errors(collections.create(full, named("H", alien).with("hidden", true).parents(plain).children(plain))))
			.containsExactlyInAnyOrderEntriesOf(Map.of("parentIds[0]", mixed, "childIds[0]", mixed));
		assertThat(errors(collections.create(full, named("N", alien, secret)))).containsExactlyEntriesOf(
				Map.of("entryIds[1]", hiddenEntry));
		// a hidden collection holds normal and hidden entries and hidden sub-collections
		UUID sub = collections.createId(full, named("Hidden sub", alien, secret).with("hidden", true).parents(hidden));
		assertThat(ok(collections.get(full, hidden)).get("children").findValuesAsString("name"))
			.containsExactly("Hidden sub");

		// links and parent edits
		assertThat(errors(collections.addChild(full, plain, hidden))).containsExactlyEntriesOf(Map.of("child", mixed));
		assertThat(errors(collections.addChild(full, hidden, plain))).containsExactlyEntriesOf(Map.of("child", mixed));
		assertThat(errors(collections.update(full, plain, body().parents(hidden)))).containsExactlyEntriesOf(
				Map.of("parentIds[0]", mixed));
		assertThat(errors(collections.update(full, sub, body().parents(hidden, plain)))).containsExactlyEntriesOf(
				Map.of("parentIds[1]", mixed));

		// entries: one by one and in bulk
		assertThat(errors(collections.addEntry(full, plain, secret))).containsExactlyEntriesOf(Map.of("entry", hiddenEntry));
		assertThat(errors(collections.addEntries(full, plain, List.of(alien, secret)))).containsExactlyEntriesOf(
				Map.of("entryIds[1]", hiddenEntry));
		assertThat(collections.addEntry(full, hidden, secret).getStatus()).isEqualTo(204);
		assertThat(collections.addEntry(full, hidden, alien).getStatus()).isEqualTo(204);

		// nothing mixed was written
		assertThat(jdbc.queryForObject("select count(*) from collection_child l join collection p on p.id = l.parent_id"
				+ " join collection c on c.id = l.child_id where p.hidden <> c.hidden", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from collection_entry m join collection c on c.id ="
				+ " m.collection_id join entry e on e.id = m.entry_id where not c.hidden and e.hidden", Integer.class))
			.isZero();
		assertThat(collections.listed(full, plain).get("entryCount").asInt()).isEqualTo(1);
	}

	/** Hiding an entry that is in normal collections (plan.md → Feature 20, "Hiding an entry that is in collections"). */
	@Test
	void hidingAnEntryInNormalCollectionsIsA409UntilForced() throws Exception {
		UUID marvel = collections.createId(full, named("Marvel", heat, alien));
		UUID phase = collections.createId(full, named("Phase", heat));
		UUID wrapper = collections.createId(full, named("Wrapper").children(phase));
		UUID hidden = collections.createId(full, named("Hidden", heat).with("hidden", true));

		MockHttpServletResponse refused = api.update(full, heat, EntryApi.body().with("hidden", true));
		assertThat(refused.getStatus()).as(refused.getContentAsString()).isEqualTo(409);
		JsonNode conflict = read(refused);
		assertThat(conflict.at("/errors/hidden").asString()).isEqualTo("is in collections that are not hidden");
		assertThat(conflict.get("collections").findValuesAsString("name")).containsExactly("Marvel", "Phase");
		assertThat(conflict.get("collections").findValuesAsString("id")).containsExactlyElementsOf(strings(marvel, phase));
		assertThat(ok(api.entry(full, heat)).get("hidden").asBoolean()).isFalse();
		// the task answer runs the same rule, without a force variant
		assertThat(api.send(full, HttpMethod.PATCH, "/api/entries/" + heat + "/fields",
				EntryApi.body().with("hidden", true).json()).getStatus()).isEqualTo(409);
		// a change that doesn't hide is no conflict, and forceHidden alone changes nothing
		assertThat(api.send(full, HttpMethod.PATCH, "/api/entries/" + heat + "?forceHidden=true",
				EntryApi.body().with("title", "Heat").json()).getStatus()).isEqualTo(200);
		assertThat(collections.namesOfEntry(full, heat)).containsExactly("Hidden", "Marvel", "Phase");
		// a malformed forceHidden is a 400 in full mode (normal mode ignores it: HiddenModeLeakTest)
		MockHttpServletResponse malformed = api.send(full, HttpMethod.PATCH, "/api/entries/" + heat + "?forceHidden=x",
				EntryApi.body().with("hidden", true).json());
		assertThat(malformed.getStatus()).isEqualTo(400);
		assertThat(read(malformed).at("/errors/forceHidden").asString()).isEqualTo("must be true or false");
		assertThat(ok(api.entry(full, heat)).get("hidden").asBoolean()).isFalse();

		// Force hidden: out of Marvel and Phase (Phase and Wrapper are left empty: deleted), then hidden; Hidden keeps it
		MockHttpServletResponse forced = api.send(full, HttpMethod.PATCH, "/api/entries/" + heat + "?forceHidden=true",
				EntryApi.body().with("hidden", true).json());
		assertThat(forced.getStatus()).as(forced.getContentAsString()).isEqualTo(200);
		assertThat(read(forced).get("hidden").asBoolean()).isTrue();
		assertThat(collections.namesOfEntry(full, heat)).containsExactly("Hidden");
		assertThat(collections.listed(full, marvel).get("entryCount").asInt()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?)", Integer.class, phase, wrapper))
			.isZero();
		assertThat(collections.listed(full, hidden).get("entryCount").asInt()).isEqualTo(1);

		// unhiding is unrestricted; hiding an entry only in hidden collections needs no force
		assertThat(api.update(full, heat, EntryApi.body().with("hidden", false)).getStatus()).isEqualTo(200);
		assertThat(api.update(full, heat, EntryApi.body().with("hidden", true)).getStatus()).isEqualTo(200);
		assertThat(collections.namesOfEntry(full, heat)).containsExactly("Hidden");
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
	// Member entries (step 28.3)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void entriesArePutInOneByOneOrInBulkAndAddingTwiceChangesNothing() throws Exception {
		UUID marvel = collections.createId(normal, named("Marvel", heat));
		assertThat(collections.addEntry(normal, marvel, alien).getStatus()).isEqualTo(204);
		assertThat(collections.addEntry(normal, marvel, alien).getStatus()).isEqualTo(204);
		assertThat(collections.addEntries(normal, marvel, List.of(dune, heat, dune)).getStatus()).isEqualTo(204);
		assertThat(collections.listed(normal, marvel).get("entryCount").asInt()).isEqualTo(3);
		assertThat(jdbc.queryForObject("select count(*) from collection_entry where collection_id = ?", Integer.class,
				marvel)).isEqualTo(3);
		// updated_at changes only on the collection's own fields, never on members
		Timestamp before = updatedAt(marvel);
		assertThat(collections.addEntry(normal, marvel, zodiac).getStatus()).isEqualTo(204);
		assertThat(updatedAt(marvel)).isEqualTo(before);

		// the bulk add checks its list: none, too many, ids the session can't use; nothing is added then
		UUID trashed = api.createId(normal, movie("Trashed"));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);
		UUID other = collections.createId(normal, named("Other", heat));
		assertThat(errors(collections.addEntries(normal, other, List.of()))).containsEntry("entryIds",
				"add at least one entry");
		assertThat(errors(collections.addEntries(normal, other, null))).containsEntry("entryIds",
				"add at least one entry");
		assertThat(errors(collections.addEntries(normal, other, Collections.nCopies(201, alien))))
			.containsEntry("entryIds", "must have at most 200 entries");
		assertThat(errors(collections.addEntries(normal, other,
				Arrays.asList(alien, UUID.randomUUID(), trashed, null))))
			.containsExactlyInAnyOrderEntriesOf(Map.of("entryIds[1]", "is not an entry", "entryIds[2]",
					"is not an entry", "entryIds[3]", "is not an entry"));
		assertThat(collections.listed(normal, other).get("entryCount").asInt()).isEqualTo(1);

		// unknown collections and entries in the path are a bare 404
		UUID unknown = UUID.randomUUID();
		for (MockHttpServletResponse r : List.of(collections.addEntry(normal, unknown, alien),
				collections.addEntry(normal, marvel, unknown), collections.addEntry(normal, marvel, trashed),
				collections.removeEntry(normal, unknown, alien), collections.removeEntry(normal, marvel, unknown),
				collections.addEntries(normal, unknown, List.of(alien)))) {
			assertThat(r.getStatus()).isEqualTo(404);
			assertThat(r.getContentAsString()).isEmpty();
		}
	}

	@Test
	void removingAnEntryIsIdempotentAndTheLastOneDeletesTheCollectionUpward() throws Exception {
		UUID phase = collections.createId(normal, named("Phase One", heat, alien));
		UUID saga = collections.createId(normal, named("Saga").children(phase));
		UUID shelf = collections.createId(normal, named("Shelf", zodiac).children(saga));

		assertThat(collections.removeEntry(normal, phase, alien).getStatus()).isEqualTo(204);
		assertThat(collections.removeEntry(normal, phase, alien).getStatus()).isEqualTo(204);
		assertThat(collections.removeEntry(normal, phase, dune).getStatus()).isEqualTo(204);
		assertThat(collections.listed(normal, phase).get("entryCount").asInt()).isEqualTo(1);

		// Heat was Phase One's last member: it goes, Saga (only Phase One) with it; Shelf keeps Zodiac
		assertThat(collections.removeEntry(normal, phase, heat).getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?)", Integer.class, phase,
				saga)).isZero();
		assertThat(collections.names(normal)).containsExactly("Shelf");
		assertThat(collections.listed(normal, shelf).get("memberCount").asInt()).isEqualTo(1);
		assertThat(api.entry(normal, heat).getStatus()).isEqualTo(200);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Delete (step 28.3)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void deletingACollectionKeepsItsEntriesAndMovesItsOnlyChildrenToTheTopLevel() throws Exception {
		UUID kept = collections.createId(normal, named("Kept", dune));
		UUID moved = collections.createId(normal, named("Moved", zodiac));
		UUID marvel = collections.createId(normal, named("Marvel", heat).children(kept, moved));
		UUID elsewhere = collections.createId(normal, named("Elsewhere", alien).children(kept));
		UUID wrapper = collections.createId(normal, named("Wrapper").children(marvel));
		UUID shelf = collections.createId(normal, named("Shelf", alien).children(marvel));

		MockHttpServletResponse deleted = collections.delete(normal, marvel);
		assertThat(deleted.getStatus()).isEqualTo(204);
		assertThat(deleted.getContentAsString()).isEmpty();
		assertThat(collections.get(normal, marvel).getStatus()).isEqualTo(404);
		assertThat(collections.delete(normal, marvel).getStatus()).isEqualTo(404);
		assertThat(jdbc.queryForObject("select count(*) from collection where id = ?", Integer.class, marvel)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from collection_child where parent_id = ? or child_id = ?",
				Integer.class, marvel, marvel)).isZero();

		// entries stay; Kept stays in Elsewhere, Moved goes to the top level; Wrapper held only Marvel, Shelf keeps Alien
		assertThat(api.entry(normal, heat).getStatus()).isEqualTo(200);
		JsonNode keptView = collections.listed(normal, kept);
		assertThat(keptView.get("topLevel").asBoolean()).isFalse();
		assertThat(ids(keptView.get("parentIds"))).containsExactly(elsewhere.toString());
		assertThat(collections.listed(normal, moved).get("topLevel").asBoolean()).isTrue();
		assertThat(collections.get(normal, wrapper).getStatus()).isEqualTo(404);
		assertThat(collections.listed(normal, shelf).get("memberCount").asInt()).isEqualTo(1);
		assertThat(collections.names(normal)).containsExactly("Elsewhere", "Kept", "Moved", "Shelf");
		assertThat(collections.delete(normal, UUID.randomUUID()).getStatus()).isEqualTo(404);
	}

	@Test
	void aDeleteIsAlwaysAHardDeleteAlsoOfAHiddenCollection() throws Exception {
		UUID secret = api.createId(full, movie("Secret").with("hidden", true));
		UUID hiddenChild = collections.createId(full, named("Hidden child", heat).with("hidden", true));
		UUID hidden = collections.createId(full, named("Hidden", heat, secret).children(hiddenChild).with("hidden", true));
		UUID hiddenTop = collections.createId(full, named("Hidden top").children(hidden).with("hidden", true));

		assertThat(collections.delete(normal, hidden).getStatus()).isEqualTo(404);
		assertThat(collections.delete(full, hidden).getStatus()).isEqualTo(204);

		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?)", Integer.class, hidden,
				hiddenTop)).isZero();
		JsonNode child = collections.listed(full, hiddenChild);
		assertThat(child.get("topLevel").asBoolean()).isTrue();
		assertThat(child.get("hidden").asBoolean()).isTrue();
		assertThat(ok(api.entry(full, secret)).get("hidden").asBoolean()).isTrue();
	}

	// -----------------------------------------------------------------------------------------------------------------
	// Trash and the removal rule after a permanent delete (step 28.3)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void trashAndRestoreKeepTheMemberships() throws Exception {
		UUID marvel = collections.createId(normal, named("Marvel", heat, alien));
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);
		assertThat(collections.entryTitles(normal, marvel, "")).containsExactly("Alien");
		assertThat(collections.listed(normal, marvel).get("entryCount").asInt()).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from collection_entry where collection_id = ?", Integer.class,
				marvel)).isEqualTo(2);
		assertThat(api.post(normal, "/api/trash/" + heat + "/restore").getStatus()).isEqualTo(200);
		assertThat(collections.entryTitles(normal, marvel, "")).containsExactly("Alien", "Heat");
		assertThat(collections.namesOfEntry(normal, heat)).containsExactly("Marvel");
	}

	@Test
	void aPermanentDeleteAppliesTheRemovalRuleUpward() throws Exception {
		UUID only = collections.createId(normal, named("Only Heat", heat));
		UUID outer = collections.createId(normal, named("Outer").children(only));
		UUID withOthers = collections.createId(normal, named("With others", heat, alien));
		UUID allTrashed = collections.createId(normal, named("All trashed", heat, zodiac));
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);
		assertThat(api.delete(normal, "/api/entries/" + zodiac).getStatus()).isEqualTo(204);

		assertThat(api.delete(normal, "/api/trash/" + heat).getStatus()).isEqualTo(204);

		// Only Heat and Outer are gone; With others keeps Alien; All trashed is gone, and the restore of Zodiac brings
		// it back without the collection
		assertThat(jdbc.queryForObject("select count(*) from collection where id in (?, ?, ?)", Integer.class, only,
				outer, allTrashed)).isZero();
		assertThat(collections.names(normal)).containsExactly("With others");
		assertThat(collections.listed(normal, withOthers).get("entryCount").asInt()).isEqualTo(1);
		assertThat(api.post(normal, "/api/trash/" + zodiac + "/restore").getStatus()).isEqualTo(200);
		assertThat(collections.namesOfEntry(normal, zodiac)).isEmpty();
		assertThat(api.delete(normal, "/api/trash/" + heat).getStatus()).isEqualTo(404);
	}

	@Test
	void emptyingTheTrashAppliesTheRemovalRule() throws Exception {
		UUID gone = collections.createId(normal, named("Gone", heat, zodiac));
		UUID stays = collections.createId(normal, named("Stays", heat, alien));
		UUID untouched = collections.createId(normal, named("Untouched", dune));
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);
		assertThat(api.delete(normal, "/api/entries/" + zodiac).getStatus()).isEqualTo(204);

		assertThat(api.delete(normal, "/api/trash").getStatus()).isEqualTo(204);

		assertThat(jdbc.queryForObject("select count(*) from collection where id = ?", Integer.class, gone)).isZero();
		assertThat(collections.names(normal)).containsExactly("Stays", "Untouched");
		assertThat(collections.listed(normal, stays).get("entryCount").asInt()).isEqualTo(1);
		assertThat(collections.listed(normal, untouched).get("entryCount").asInt()).isEqualTo(1);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// The entry list and an entry's collections (step 28.3)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void theEntryListPagesTheLiveDirectEntriesByTitleWithTheTypeFilter() throws Exception {
		UUID lost = api.createId(normal, series("Lost"));
		UUID trashed = api.createId(normal, movie("Brazil"));
		UUID child = collections.createId(normal, named("Child", zodiac));
		UUID marvel = collections.createId(normal, named("Marvel", heat, alien, dune, lost, trashed).children(child));
		assertThat(api.delete(normal, "/api/entries/" + trashed).getStatus()).isEqualTo(204);

		JsonNode page = ok(collections.entries(normal, marvel, ""));
		assertThat(page.get("total").asLong()).isEqualTo(4);
		assertThat(page.get("size").asInt()).isEqualTo(25);
		assertThat(page.get("page").asInt()).isZero();
		// by title ignoring case; the sub-collection's entries and the trashed one are not in it
		assertThat(collections.entryTitles(normal, marvel, "")).containsExactly("Alien", "dune", "Heat", "Lost");
		assertThat(collections.entryTitles(normal, marvel, "type=MOVIE")).containsExactly("Alien", "dune", "Heat");
		assertThat(collections.entryTitles(normal, marvel, "type=SERIES")).containsExactly("Lost");
		assertThat(collections.entryTitles(normal, marvel, "size=2&page=1")).containsExactly("Heat", "Lost");
		assertThat(ok(collections.entries(normal, marvel, "size=1000")).get("size").asInt()).isEqualTo(200);
		assertThat(ok(collections.entries(normal, marvel, "size=0")).get("size").asInt()).isEqualTo(1);
		// the items are the library's entry responses
		JsonNode first = page.get("items").get(0);
		assertThat(first.get("id").asString()).isEqualTo(alien.toString());
		assertThat(first.get("type").asString()).isEqualTo("MOVIE");
		assertThat(first.has("hidden")).isFalse();
		assertThat(ok(collections.entries(full, marvel, "")).get("items").get(0).has("hidden")).isTrue();

		assertThat(collections.entries(normal, UUID.randomUUID(), "").getStatus()).isEqualTo(404);
		assertThat(collections.entries(normal, marvel, "type=BOOK").getStatus()).isEqualTo(400);
	}

	@Test
	void anEntrysCollectionsAreTheDirectOnesByName() throws Exception {
		UUID inner = collections.createId(normal, named("inner", heat));
		collections.createId(normal, named("Outer", heat).children(inner));
		collections.createId(normal, named("Middle", alien).children(inner));
		JsonNode tab = ok(collections.ofEntry(normal, heat));
		assertThat(tab.findValuesAsString("name")).containsExactly("inner", "Outer");
		assertThat(tab.get(0).get("entryCount").asInt()).isEqualTo(1);
		assertThat(tab.get(0).has("hidden")).isFalse();
		assertThat(ok(collections.ofEntry(full, heat)).get(0).has("hidden")).isTrue();
		assertThat(collections.namesOfEntry(normal, dune)).isEmpty();

		// a trashed or unknown entry is a bare 404
		assertThat(api.delete(normal, "/api/entries/" + heat).getStatus()).isEqualTo(204);
		assertThat(collections.ofEntry(normal, heat).getStatus()).isEqualTo(404);
		assertThat(collections.ofEntry(normal, UUID.randomUUID()).getStatus()).isEqualTo(404);
	}

	// -----------------------------------------------------------------------------------------------------------------
	// collectionIds on the entry create (step 28.3)
	// -----------------------------------------------------------------------------------------------------------------

	@Test
	void collectionIdsOnCreatePutTheNewEntryIntoThemInOneTransaction() throws Exception {
		UUID marvel = collections.createId(normal, named("Marvel", heat));
		UUID phase = collections.createId(normal, named("Phase One", alien).parents(marvel));
		MockHttpServletResponse created = api.create(normal,
				movie("Thor").with("collectionIds", List.of(phase.toString(), marvel.toString(), phase.toString())));
		assertThat(created.getStatus()).as(created.getContentAsString()).isEqualTo(201);
		UUID thor = UUID.fromString(read(created).get("id").asString());
		assertThat(read(created).has("collectionIds")).isFalse();
		assertThat(collections.namesOfEntry(normal, thor)).containsExactly("Marvel", "Phase One");
		assertThat(collections.listed(normal, marvel).get("entryCount").asInt()).isEqualTo(2);
		// an empty list is fine
		assertThat(api.create(normal, movie("Loki").with("collectionIds", List.of())).getStatus()).isEqualTo(201);

		// an id the session can't use is collectionIds[n], beside the other errors, and nothing is created
		UUID trashedOnly = collections.createId(normal, named("Trashed only", zodiac));
		assertThat(api.delete(normal, "/api/entries/" + zodiac).getStatus()).isEqualTo(204);
		int entriesBefore = jdbc.queryForObject("select count(*) from entry", Integer.class);
		Map<String, String> bad = errors(api.create(normal, movie("Bad").known("status", "WANT_TO_WATCH")
			.with("lastWatchedOn", "2024-01-01")
			.with("collectionIds",
					Arrays.asList(marvel.toString(), UUID.randomUUID().toString(), trashedOnly.toString(), null))));
		assertThat(bad).containsEntry("collectionIds[1]", "is not a collection")
			.containsEntry("collectionIds[2]", "is not a collection")
			.containsEntry("collectionIds[3]", "is not a collection")
			.containsKey("lastWatchedOn")
			.doesNotContainKey("collectionIds[0]");
		assertThat(errors(api.create(normal, movie("Bad").with("collectionIds", List.of(UUID.randomUUID().toString())))))
			.containsOnlyKeys("collectionIds[0]");
		assertThat(errors(api.create(normal, movie("Bad").with("collectionIds", Collections.nCopies(21,
				marvel.toString()))))).containsEntry("collectionIds", "must have at most 20 collections");
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(entriesBefore);
		assertThat(collections.listed(normal, marvel).get("entryCount").asInt()).isEqualTo(2);
		// a mistyped id is a 400 of the property
		assertThat(errors(api.create(normal, movie("Bad").with("collectionIds", List.of("x")))))
			.containsKey("collectionIds");
		// the update ignores it
		assertThat(api.update(normal, thor, EntryApi.body().with("collectionIds", List.of(marvel.toString())))
			.getStatus()).isEqualTo(200);
		assertThat(collections.namesOfEntry(normal, thor)).containsExactly("Marvel", "Phase One");
	}

	@Test
	void anEntryCreatedHiddenGoesOnlyIntoHiddenCollections() throws Exception {
		UUID plain = collections.createId(full, named("Plain", heat));
		UUID hidden = collections.createId(full, named("Hidden", heat).with("hidden", true));
		assertThat(errors(api.create(full, movie("Secret").with("hidden", true)
			.with("collectionIds", List.of(hidden.toString(), plain.toString()))))).containsExactlyEntriesOf(
					Map.of("collectionIds[1]", "is not hidden, so it can't hold a hidden entry"));
		UUID secret = api.createId(full, movie("Secret").with("hidden", true)
			.with("collectionIds", List.of(hidden.toString())));
		assertThat(collections.namesOfEntry(full, secret)).containsExactly("Hidden");
		// a normal entry may go into both kinds
		UUID open = api.createId(full, movie("Open").with("collectionIds", List.of(hidden.toString(), plain.toString())));
		assertThat(collections.namesOfEntry(full, open)).containsExactly("Hidden", "Plain");
	}

	// -----------------------------------------------------------------------------------------------------------------

	private Timestamp updatedAt(UUID id) {
		return jdbc.queryForObject("select updated_at from collection where id = ?", Timestamp.class, id);
	}

	private static Map<String, String> errors(MockHttpServletResponse r) throws Exception {
		assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(400);
		Map<String, String> errors = new java.util.LinkedHashMap<>();
		read(r).get("errors").properties().forEach(e -> errors.put(e.getKey(), e.getValue().asString()));
		return errors;
	}

}
