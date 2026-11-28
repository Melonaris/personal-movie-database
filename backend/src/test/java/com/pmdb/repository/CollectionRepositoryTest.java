package com.pmdb.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The existence rule of collections (step 28, plan.md → Feature 20, "Which collections exist";
 * {@code VisibilitySpecs.collectionVisibleTo}), every {@code SessionContext} method of {@link CollectionRepository} and
 * the link-only ones, on hand-built graphs with hidden and trashed data seeded; and the database's own guard that keeps
 * hidden and normal collections apart (step 28.3a, the composite foreign keys of {@code collection_child}).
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
		UUID c = rows.collection("Comfort watches", false);
		rows.member(c, rows.entry("Paddington", false, false));
		rows.rebuild();

		assertExists(c, NORMAL, true);
		assertExists(c, FULL, true);
	}

	/**
	 * The service never puts a hidden entry into a normal collection (plan.md → Feature 20, decision 4), but the reads
	 * still filter every member entry with {@code ownerVisibleTo}: such a row would not make the collection exist in
	 * normal mode.
	 */
	@Test
	void theExistenceRuleStillFiltersMemberEntriesByTheSession() {
		UUID c = rows.collection("Not hidden itself", false);
		rows.member(c, rows.entry("Hidden one", true, false));
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, true);
	}

	@Test
	void aCollectionWithOnlyTrashedMembersExistsInNeitherModeUntilARestore() {
		UUID c = rows.collection("Trashed only", false);
		UUID visible = rows.entry("Visible trashed", false, true);
		rows.member(c, visible);
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, false);

		rows.restore(visible);
		assertExists(c, NORMAL, true);
		assertExists(c, FULL, true);
	}

	@Test
	void anEmptyCollectionExistsInNeitherMode() {
		UUID c = rows.collection("Empty", false);
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, false);
	}

	@Test
	void aHiddenCollectionExistsOnlyInFullModeAlsoWithANormalEntry() {
		UUID c = rows.collection("Secret", true);
		rows.member(c, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(c, NORMAL, false);
		assertExists(c, FULL, true);
	}

	@Test
	void aHiddenTreeExistsOnlyInFullMode() {
		UUID parent = rows.collection("Hidden parent", true);
		UUID child = rows.collection("Hidden child", true);
		rows.link(parent, child);
		rows.member(child, rows.entry("Visible entry", false, false));
		rows.rebuild();

		assertExists(parent, NORMAL, false);
		assertExists(child, NORMAL, false);
		assertExists(parent, FULL, true);
		assertExists(child, FULL, true);
		assertThat(collections.childrenOf(FULL, parent)).extracting(EntryCollection::getId).containsExactly(child);
		assertThat(collections.visibleParentsOf(FULL, child)).extracting(EntryCollection::getId).containsExactly(parent);
		assertThat(collections.childrenOf(NORMAL, parent)).isEmpty();
	}

	@Test
	void theDatabaseRefusesALinkBetweenAHiddenAndANormalCollection() {
		UUID normal = rows.collection("Normal", false);
		UUID hidden = rows.collection("Hidden", true);
		UUID otherNormal = rows.collection("Other normal", false);

		assertThatThrownBy(() -> rows.link(normal, hidden)).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> rows.link(hidden, normal)).isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbc.update(
				"insert into collection_child (parent_id, child_id, hidden) values (?, ?, false)", normal, hidden))
			.isInstanceOf(DataIntegrityViolationException.class);
		assertThat(rows.links()).isEmpty();

		// a linked collection's flag can't change either
		rows.link(normal, otherNormal);
		assertThatThrownBy(() -> jdbc.update("update collection set hidden = true where id = ?", otherNormal))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void collectionsHoldingOnlySubCollectionsExistThroughThemOverSeveralLevels() {
		UUID saga = rows.collection("Saga", false);
		UUID phase = rows.collection("Phase", false);
		UUID part = rows.collection("Part", false);
		rows.link(saga, phase);
		rows.link(phase, part);
		UUID entry = rows.entry("Visible entry", false, false);
		rows.member(part, entry);
		rows.rebuild();

		assertExists(saga, NORMAL, true);
		assertExists(phase, NORMAL, true);
		assertExists(part, NORMAL, true);
		assertThat(collections.visibleParentsOf(NORMAL, part)).extracting(EntryCollection::getId).containsExactly(phase);

		// the only entry in the trash: all three are gone in both modes until the restore
		jdbc.update("update entry set deleted_at = now() where id = ?", entry);
		for (UUID id : List.of(saga, phase, part)) {
			assertExists(id, NORMAL, false);
			assertExists(id, FULL, false);
		}
	}

	@Test
	void findAllVisibleListsTheExistingCollectionsByNameIgnoringCase() {
		UUID entry = rows.entry("Visible entry", false, false);
		UUID b = rows.collection("beta", false);
		UUID a = rows.collection("Alpha", false);
		UUID c = rows.collection("Gamma", false);
		UUID secret = rows.collection("Delta", true);
		UUID empty = rows.collection("Epsilon", false);
		UUID sameName = rows.collection("alpha", false);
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
		UUID visible = rows.collection("Visible", false);
		UUID hidden = rows.collection("Hidden", true);
		UUID parent = rows.collection("Parent", false);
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
		rows.member(hidden, hiddenEntry);
		assertThat(collections.collectionsOfEntry(NORMAL, hiddenEntry)).isEmpty();
		assertThat(collections.collectionsOfEntry(FULL, hiddenEntry)).extracting(EntryCollection::getId)
			.containsExactly(hidden);
		UUID trashed = rows.entry("Trashed entry", false, true);
		rows.member(visible, trashed);
		assertThat(collections.collectionsOfEntry(NORMAL, trashed)).isEmpty();
		assertThat(collections.collectionsOfEntry(FULL, trashed)).isEmpty();
	}

	/** The removal rule's link-only methods answer on the whole graph in both modes (plan.md → Feature 20, rule 3). */
	@Test
	void theRemovalRulesQuestionsAnswerOnTheWholeGraphInBothModes() {
		UUID normalEntry = rows.entry("Normal entry", false, false);
		UUID trashedNormal = rows.entry("Normal trashed", false, true);
		UUID trashedHidden = rows.entry("Hidden trashed", true, true);
		UUID hiddenTop = rows.collection("Hidden top", true);
		UUID hiddenChild = rows.collection("Hidden child", true);
		UUID normal = rows.collection("Normal", false);
		UUID onlyTrashed = rows.collection("Only trashed", false);
		rows.link(hiddenTop, hiddenChild);
		rows.member(hiddenChild, normalEntry);
		rows.member(hiddenChild, trashedNormal);
		rows.member(hiddenTop, trashedHidden);
		rows.member(normal, normalEntry);
		rows.member(onlyTrashed, trashedNormal);
		rows.rebuild();

		for (SessionContext ctx : List.of(NORMAL, FULL)) {
			String mode = ctx.fullAccess() ? "full" : "normal";
			assertThat(collections.parentsOf(ctx, hiddenChild)).as(mode)
				.extracting(EntryCollection::getId)
				.containsExactly(hiddenTop);
			assertThat(collections.isEmpty(ctx, hiddenTop)).as(mode).isFalse();
			assertThat(collections.isEmpty(ctx, hiddenChild)).as(mode).isFalse();
			assertThat(collections.isEmpty(ctx, normal)).as(mode).isFalse();
			assertThat(collections.isEmpty(ctx, onlyTrashed)).as("%s: only a trashed entry", mode).isTrue();
		}
		// the holders of a trashed entry the session sees, hidden collections included
		assertThat(collections.holdersOfTrashed(NORMAL, trashedNormal)).extracting(EntryCollection::getId)
			.containsExactlyInAnyOrder(hiddenChild, onlyTrashed);
		assertThat(collections.holdersOfTrashed(NORMAL, null)).extracting(EntryCollection::getId)
			.containsExactlyInAnyOrder(hiddenChild, onlyTrashed);
		assertThat(collections.holdersOfTrashed(NORMAL, trashedHidden)).isEmpty();
		assertThat(collections.holdersOfTrashed(FULL, null)).extracting(EntryCollection::getId)
			.containsExactlyInAnyOrder(hiddenTop, hiddenChild, onlyTrashed);
	}

	@Test
	void reachesAnswersOnTheReachTableInBothModes() {
		UUID top = rows.collection("Top", false);
		UUID middle = rows.collection("Middle", false);
		UUID bottom = rows.collection("Bottom", false);
		UUID other = rows.collection("Other", false);
		rows.link(top, middle);
		rows.link(middle, bottom);
		rows.rebuild();

		for (SessionContext ctx : List.of(NORMAL, FULL)) {
			assertThat(collections.reaches(ctx, top, bottom)).as("through the middle").isTrue();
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

}
