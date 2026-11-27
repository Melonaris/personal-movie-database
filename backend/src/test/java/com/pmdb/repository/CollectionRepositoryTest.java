package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.EntryCollection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The existence rule of collections (step 28, plan.md → Feature 20, "Which collections exist";
 * {@code VisibilitySpecs.collectionVisibleTo}) and every {@code SessionContext} method of {@link CollectionRepository},
 * on hand-built graphs with hidden and trashed data seeded.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CollectionRepositoryTest {

	static final SessionContext NORMAL = SessionContext.NORMAL;

	static final SessionContext FULL = SessionContext.FULL;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	TransactionTemplate tx;

	@Autowired
	CollectionReachRepository reach;

	@Autowired
	CollectionRepository collections;

	CollectionRows rows;

	@BeforeEach
	void wipe() {
		rows = new CollectionRows(jdbc, tx, reach);
		rows.wipe();
	}

	@Test
	void aCollectionWithAVisibleLiveEntryExistsInBothModes() {
		UUID c = rows.collection("Comfort watches", false, true);
		rows.member(c, rows.entry("Paddington", false, false));
		rows.rebuild();

		assertExists(c, NORMAL, true);
		assertExists(c, FULL, true);
	}

	@Test
	void aCollectionWithOnlyHiddenMembersExistsOnlyInFullMode() {
		UUID c = rows.collection("Not hidden itself", false, true);
		rows.member(c, rows.entry("Hidden one", true, false));
		rows.member(c, rows.entry("Hidden two", true, false));
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, true);
	}

	@Test
	void aCollectionWithOnlyTrashedMembersExistsInNeitherModeUntilARestore() {
		UUID c = rows.collection("Trashed only", false, true);
		UUID visible = rows.entry("Visible trashed", false, true);
		rows.member(c, visible);
		rows.member(c, rows.entry("Hidden trashed", true, true));
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, false);

		rows.restore(visible);
		assertExists(c, NORMAL, true);
		assertExists(c, FULL, true);
	}

	@Test
	void anEmptyCollectionExistsInNeitherMode() {
		UUID c = rows.collection("Empty", false, true);
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, false);
	}

	@Test
	void aCollectionWithOnlyAHiddenChildExistsOnlyInFullMode() {
		UUID parent = rows.collection("Parent", false, true);
		UUID hiddenChild = rows.collection("Hidden child", true, false);
		rows.link(parent, hiddenChild);
		rows.member(hiddenChild, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(parent, NORMAL, false);
		assertExists(hiddenChild, NORMAL, false);
		assertExists(parent, FULL, true);
		assertExists(hiddenChild, FULL, true);
		assertThat(collections.childrenOf(NORMAL, parent)).isEmpty();
		assertThat(collections.childrenOf(FULL, parent)).extracting(EntryCollection::getId).containsExactly(hiddenChild);

		// a visible child with a visible entry makes the parent exist, and only that child shows in normal mode
		UUID visibleChild = rows.collection("Visible child", false, false);
		rows.link(parent, visibleChild);
		rows.member(visibleChild, rows.entry("Another visible entry", false, false));
		rows.rebuild();

		assertExists(parent, NORMAL, true);
		assertThat(collections.childrenOf(NORMAL, parent)).extracting(EntryCollection::getId)
			.containsExactly(visibleChild);
		assertThat(collections.childrenOf(FULL, parent)).extracting(EntryCollection::getId)
			.containsExactly(hiddenChild, visibleChild);
	}

	@Test
	void aHiddenCollectionExistsOnlyInFullMode() {
		UUID c = rows.collection("Secret", true, true);
		rows.member(c, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, true);
	}

	@Test
	void aCollectionReachedOnlyThroughAHiddenOneExistsOnlyInFullModeUnlessItIsAtTheTopLevel() {
		UUID hiddenParent = rows.collection("Hidden parent", true, true);
		UUID child = rows.collection("Under the hidden one", false, false);
		rows.link(hiddenParent, child);
		rows.member(child, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(child, NORMAL, false);
		assertExists(child, FULL, true);

		// rescued to the top level: shown in normal mode, without its hidden parent
		jdbc.update("update collection set top_level = true where id = ?", child);
		assertExists(child, NORMAL, true);
		assertThat(collections.visibleParentsOf(NORMAL, child)).isEmpty();
		assertThat(collections.visibleParentsOf(FULL, child)).extracting(EntryCollection::getId)
			.containsExactly(hiddenParent);
	}

	@Test
	void aCollectionWithAHiddenAndAVisibleParentShowsUnderTheVisibleOne() {
		UUID hiddenParent = rows.collection("A hidden parent", true, true);
		UUID visibleParent = rows.collection("B visible parent", false, true);
		UUID child = rows.collection("Child", false, false);
		rows.link(hiddenParent, child);
		rows.link(visibleParent, child);
		rows.member(child, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(child, NORMAL, true);
		assertThat(collections.visibleParentsOf(NORMAL, child)).extracting(EntryCollection::getId)
			.containsExactly(visibleParent);
		assertThat(collections.visibleParentsOf(FULL, child)).extracting(EntryCollection::getId)
			.containsExactly(hiddenParent, visibleParent);
	}

	@Test
	void aParentThatDoesNotExistIsNoParent() {
		// "Orphan" is not hidden but only under a hidden collection, so it doesn't exist in normal mode; its child is
		// rescued to the top level and exists
		UUID hiddenTop = rows.collection("Hidden top", true, true);
		UUID orphan = rows.collection("Orphan", false, false);
		UUID child = rows.collection("Child", false, true);
		rows.link(hiddenTop, orphan);
		rows.link(orphan, child);
		rows.member(child, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(orphan, NORMAL, false);
		assertExists(child, NORMAL, true);
		assertThat(collections.visibleParentsOf(NORMAL, child)).isEmpty();
		assertThat(collections.visibleParentsOf(FULL, child)).extracting(EntryCollection::getId).containsExactly(orphan);
	}

	@Test
	void collectionsHoldingOnlySubCollectionsExistThroughThemOverSeveralLevels() {
		UUID saga = rows.collection("Saga", false, true);
		UUID phase = rows.collection("Phase", false, false);
		UUID part = rows.collection("Part", false, false);
		rows.link(saga, phase);
		rows.link(phase, part);
		rows.member(part, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(saga, NORMAL, true);
		assertExists(phase, NORMAL, true);
		assertExists(part, NORMAL, true);

		// hiding the middle one hides everything below it in normal mode, and the saga loses its only member
		rows.hide(phase, true);
		rows.rebuild();
		assertExists(saga, NORMAL, false);
		assertExists(phase, NORMAL, false);
		assertExists(part, NORMAL, false);
		assertExists(saga, FULL, true);
		assertExists(part, FULL, true);
	}

	@Test
	void findAllVisibleListsTheExistingCollectionsByNameIgnoringCase() {
		UUID entry = rows.entry("Visible entry", false, false);
		UUID b = rows.collection("beta", false, true);
		UUID a = rows.collection("Alpha", false, true);
		UUID c = rows.collection("Gamma", false, true);
		UUID secret = rows.collection("Delta", true, true);
		UUID empty = rows.collection("Epsilon", false, true);
		UUID sameName = rows.collection("alpha", false, true);
		for (UUID id : List.of(a, b, c, secret, sameName)) {
			rows.member(id, entry);
		}
		rows.rebuild();

		// the same name ignoring case: by id, as Postgres orders UUIDs (unsigned, so by the canonical text)
		List<UUID> alphas = a.toString().compareTo(sameName.toString()) < 0 ? List.of(a, sameName) : List.of(sameName, a);
		assertThat(collections.findAllVisible(NORMAL)).extracting(EntryCollection::getId)
			.containsExactly(alphas.get(0), alphas.get(1), b, c);
		assertThat(collections.findAllVisible(FULL)).extracting(EntryCollection::getId)
			.containsExactly(alphas.get(0), alphas.get(1), b, secret, c)
			.doesNotContain(empty);
	}

	@Test
	void collectionsOfEntryAreTheExistingOnesThatHoldItDirectly() {
		UUID entry = rows.entry("Dune", false, false);
		UUID visible = rows.collection("Visible", false, true);
		UUID hidden = rows.collection("Hidden", true, true);
		UUID parent = rows.collection("Parent", false, true);
		rows.member(visible, entry);
		rows.member(hidden, entry);
		rows.link(parent, visible);
		rows.rebuild();

		assertThat(collections.collectionsOfEntry(NORMAL, entry)).extracting(EntryCollection::getId)
			.containsExactly(visible);
		assertThat(collections.collectionsOfEntry(FULL, entry)).extracting(EntryCollection::getId)
			.containsExactly(hidden, visible);

		// a hidden entry is in no collection in normal mode, a trashed one in none in either mode
		UUID hiddenEntry = rows.entry("Hidden entry", true, false);
		rows.member(visible, hiddenEntry);
		assertThat(collections.collectionsOfEntry(NORMAL, hiddenEntry)).isEmpty();
		assertThat(collections.collectionsOfEntry(FULL, hiddenEntry)).extracting(EntryCollection::getId)
			.containsExactly(visible);
		UUID trashed = rows.entry("Trashed entry", false, true);
		rows.member(visible, trashed);
		assertThat(collections.collectionsOfEntry(NORMAL, trashed)).isEmpty();
		assertThat(collections.collectionsOfEntry(FULL, trashed)).isEmpty();
	}

	@Test
	void hasContentHiddenFromNamesHiddenMembersHiddenChildrenAndInvisibleParentsInNormalModeOnly() {
		UUID plain = rows.collection("Plain", false, true);
		rows.member(plain, rows.entry("Visible", false, false));
		rows.member(plain, rows.entry("Visible trashed", false, true));

		UUID withHiddenMember = rows.collection("With a hidden member", false, true);
		rows.member(withHiddenMember, rows.entry("Visible", false, false));
		rows.member(withHiddenMember, rows.entry("Hidden", true, false));

		UUID withHiddenTrashedMember = rows.collection("With a hidden trashed member", false, true);
		rows.member(withHiddenTrashedMember, rows.entry("Visible", false, false));
		rows.member(withHiddenTrashedMember, rows.entry("Hidden trashed", true, true));

		UUID withHiddenChild = rows.collection("With a hidden child", false, true);
		UUID hiddenChild = rows.collection("Hidden child", true, false);
		rows.member(withHiddenChild, rows.entry("Visible", false, false));
		rows.link(withHiddenChild, hiddenChild);
		rows.member(hiddenChild, rows.entry("Visible", false, false));

		UUID withInvisibleParent = rows.collection("With an invisible parent", false, true);
		UUID hiddenParent = rows.collection("Hidden parent", true, true);
		rows.member(withInvisibleParent, rows.entry("Visible", false, false));
		rows.link(hiddenParent, withInvisibleParent);

		UUID withVisibleParent = rows.collection("With a visible parent", false, false);
		rows.member(withVisibleParent, rows.entry("Visible", false, false));
		rows.link(plain, withVisibleParent);
		rows.rebuild();

		assertHiddenContent(plain, false);
		assertHiddenContent(withHiddenMember, true);
		assertHiddenContent(withHiddenTrashedMember, true);
		assertHiddenContent(withHiddenChild, true);
		assertHiddenContent(withInvisibleParent, true);
		assertHiddenContent(withVisibleParent, false);
		for (UUID id : List.of(plain, withHiddenMember, withHiddenTrashedMember, withHiddenChild, withInvisibleParent,
				withVisibleParent)) {
			assertThat(collections.hasContentHiddenFrom(FULL, collections.find(FULL, id).orElseThrow())).isFalse();
		}
	}

	@Test
	void reachesAnswersOnTheFullGraphInBothModes() {
		UUID top = rows.collection("Top", false, true);
		UUID hidden = rows.collection("Hidden", true, false);
		UUID bottom = rows.collection("Bottom", false, true);
		UUID other = rows.collection("Other", false, true);
		rows.link(top, hidden);
		rows.link(hidden, bottom);
		rows.rebuild();

		for (SessionContext ctx : List.of(NORMAL, FULL)) {
			assertThat(collections.reaches(ctx, top, bottom)).as("through the hidden one").isTrue();
			assertThat(collections.reaches(ctx, top, top)).as("itself").isTrue();
			assertThat(collections.reaches(ctx, bottom, top)).as("upwards").isFalse();
			assertThat(collections.reaches(ctx, top, other)).as("unrelated").isFalse();
		}
	}

	private void assertExists(UUID id, SessionContext ctx, boolean exists) {
		String mode = ctx.fullAccess() ? "full" : "normal";
		assertThat(collections.find(ctx, id).isPresent()).as("find in %s mode", mode).isEqualTo(exists);
		assertThat(collections.findAllVisible(ctx)).extracting(EntryCollection::getId)
			.as("findAllVisible in %s mode", mode)
			.matches(ids -> ids.contains(id) == exists);
	}

	private void assertHiddenContent(UUID id, boolean hidden) {
		EntryCollection c = collections.find(NORMAL, id).orElseThrow();
		assertThat(collections.hasContentHiddenFrom(NORMAL, c)).as(c.getName()).isEqualTo(hidden);
	}

}
