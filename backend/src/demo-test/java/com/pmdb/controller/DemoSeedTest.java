package com.pmdb.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.model.DemoSeed;
import com.pmdb.security.AuthTestSupport;
import com.pmdb.service.DemoService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/**
 * The demo seed (plan.md → Feature 10 "Test data", Feature 20 "Demo seed"): {@code demo/seed.json} imports cleanly into
 * an empty database,
 * gives the expected counts in full mode and in normal mode (hidden rows absent, every count smaller by exactly the
 * hidden ones), and is never imported a second time into a database that has entries. The minimums of the Test data
 * list are in {@link DemoSeedCoverageTest}; the startup seeder in {@link DemoSeederStartupTest}.
 * <p>
 * The numbers are the seed file's, written down on purpose: changing the file changes them here, deliberately.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DemoSeedTest {

	// what the file holds (seed.json: 166 entries; seed-trash.json: 12 of them in the trash)
	static final int ENTRIES = 166;

	static final int TRASHED = 12;

	static final int TRASHED_HIDDEN = 3;

	/** Live entries in full mode / the hidden ones among them. */
	static final int LIVE = ENTRIES - TRASHED;

	static final int LIVE_HIDDEN = 24;

	/** Entries with an open task (a MISSING field that needs input) in full mode / the hidden ones among them. */
	static final int TASKS = 21; // 23 until step 23.1: two visible entries only missed the rating

	static final int TASKS_HIDDEN = 5;

	/** Rows in full mode / the rows only full mode sees. */
	static final int TAGS = 21;

	static final int TAGS_HIDDEN_ONLY = 5;

	static final int GENRES = 20;

	static final int GENRES_HIDDEN_ONLY = 2;

	static final int ACTORS = 41;

	static final int ACTORS_HIDDEN_ONLY = 7;

	static final int COMPOSERS = 12;

	static final int COMPOSERS_HIDDEN_ONLY = 2;

	/** Step 20: the seed's directors and creators; one only hidden entries name, one only trashed ones. */
	static final int FILMMAKERS = 14;

	static final int FILMMAKERS_HIDDEN_ONLY = 2;

	/**
	 * Step 21: the seed's studios and networks; normal mode doesn't see the hidden studio, one only hidden entries
	 * carry and one only a trashed entry carries, nor the hidden network.
	 */
	static final int STUDIOS = 15;

	static final int STUDIOS_HIDDEN_ONLY = 3;

	static final int NETWORKS = 6;

	static final int NETWORKS_HIDDEN_ONLY = 1;

	/**
	 * Step 23.6: the seed's ranking rounds (file version 7) / those with a hidden entry, which normal mode doesn't
	 * export. No round has a trashed entry.
	 */
	static final int ROUNDS = 58;

	static final int ROUNDS_WITH_HIDDEN = 24;

	/** Step 28 (file version 9): the seed's collections / the hidden ones / their sub-collection links and members. */
	static final int COLLECTIONS = 12;

	static final int COLLECTIONS_HIDDEN = 2;

	static final int COLLECTION_LINKS = 7;

	static final int COLLECTION_MEMBERS = 56;

	/** The collections whose only entry is in the trash: neither mode lists or exports them. */
	static final int COLLECTIONS_TRASHED_ONLY = 1;

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	DemoService demo;

	@Autowired
	DemoSeeder seeder;

	EntryApi api;

	@BeforeEach
	void setUp() {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private void seed() {
		assertThat(demo.seedIfEmpty(seeder.load())).isTrue();
	}

	private long total(Cookie session, String url) throws Exception {
		return EntryApi.ok(api.get(session, url)).get("total").asLong();
	}

	private int size(Cookie session, String url) throws Exception {
		return EntryApi.ok(api.get(session, url)).size();
	}

	@Test
	void theSeedFileReadsAsAnImportRequestAndTheTrashListFitsIt() {
		DemoSeed seed = seeder.load();
		assertThat(seed.file().entries()).hasSize(ENTRIES);
		assertThat(seed.trashPositions()).hasSize(TRASHED).doesNotHaveDuplicates().allMatch(p -> p >= 0 && p < ENTRIES);
	}

	@Test
	void theStartupSeedIsOffInTheDemoTestRunSoOtherDemoTestsSeeAnEmptyDatabase() throws Exception {
		seeder.run(null);
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isZero();
	}

	@Test
	void importsCleanlyIntoAnEmptyDatabaseWithTheExpectedCountsInFullMode() throws Exception {
		seed();
		Cookie full = AuthTestSupport.full(mvc);

		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(ENTRIES);
		assertThat(jdbc.queryForObject("select count(*) from entry where deleted_at is not null", Integer.class))
			.isEqualTo(TRASHED);
		assertThat(jdbc.queryForObject("select count(*) from entry where deleted_at is not null and hidden",
				Integer.class))
			.isEqualTo(TRASHED_HIDDEN);
		assertThat(jdbc.queryForObject("select count(*) from entry where deleted_at is null and hidden", Integer.class))
			.isEqualTo(LIVE_HIDDEN);

		assertThat(total(full, "/api/entries?size=1")).isEqualTo(LIVE);
		assertThat(total(full, "/api/trash?size=1")).isEqualTo(TRASHED);
		assertThat(total(full, "/api/tasks?size=1")).isEqualTo(TASKS);
		assertThat(size(full, "/api/tags?limit=500")).isEqualTo(TAGS);
		assertThat(size(full, "/api/genres?limit=500")).isEqualTo(GENRES);
		assertThat(size(full, "/api/people?limit=500")).isEqualTo(ACTORS);
		assertThat(size(full, "/api/composers?limit=500")).isEqualTo(COMPOSERS);
		assertThat(size(full, "/api/filmmakers?limit=500")).isEqualTo(FILMMAKERS);
		assertThat(size(full, "/api/studios?limit=500")).isEqualTo(STUDIOS);
		assertThat(size(full, "/api/networks?limit=500")).isEqualTo(NETWORKS);
		// the rows behind the lists
		assertThat(jdbc.queryForObject("select count(*) from studio", Integer.class)).isEqualTo(STUDIOS);
		assertThat(jdbc.queryForObject("select count(*) from network", Integer.class)).isEqualTo(NETWORKS);
		assertThat(jdbc.queryForObject("select count(*) from tag", Integer.class)).isEqualTo(TAGS);
		assertThat(jdbc.queryForObject("select count(*) from genre", Integer.class)).isEqualTo(GENRES);
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(ACTORS);
		assertThat(jdbc.queryForObject("select count(*) from composer", Integer.class)).isEqualTo(COMPOSERS);
		assertThat(jdbc.queryForObject("select count(*) from filmmaker", Integer.class)).isEqualTo(FILMMAKERS);
		assertThat(jdbc.queryForObject("select count(*) from entry_director", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from entry_creator", Integer.class)).isPositive();
		// the import is the normal one: every entry got its role, season, watch and unknown-marker rows
		assertThat(jdbc.queryForObject("select count(*) from entry_cast", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from series_season", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from watch_event", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from watchthrough", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from entry_unknown_field", Integer.class)).isPositive();
		assertThat(jdbc.queryForObject("select count(*) from saved_search", Integer.class)).isZero();
		// step 23.6: every round stored whole and replayed (the ratings follow from the rounds)
		assertThat(jdbc.queryForObject("select count(distinct round_id) from round_entry", Integer.class))
			.isEqualTo(ROUNDS);
		assertThat(jdbc.queryForObject("select count(*) from round_entry", Integer.class)).isEqualTo(5 * ROUNDS);
		assertThat(jdbc.queryForObject("select sum(rank_rounds) from entry", Integer.class)).isEqualTo(5 * ROUNDS);
		assertThat(EntryApi.ok(api.get(full, "/api/export")).get("rounds")).hasSize(ROUNDS);
		// step 28: every collection of the file is created, with its links and members
		assertThat(jdbc.queryForObject("select count(*) from collection", Integer.class)).isEqualTo(COLLECTIONS);
		assertThat(jdbc.queryForObject("select count(*) from collection_child", Integer.class)).isEqualTo(COLLECTION_LINKS);
		assertThat(jdbc.queryForObject("select count(*) from collection_entry", Integer.class))
			.isEqualTo(COLLECTION_MEMBERS);
		assertThat(size(full, "/api/collections")).isEqualTo(COLLECTIONS - COLLECTIONS_TRASHED_ONLY);
		assertThat(EntryApi.ok(api.get(full, "/api/export")).get("collections"))
			.hasSize(COLLECTIONS - COLLECTIONS_TRASHED_ONLY);
	}

	@Test
	void normalModeSeesNoHiddenRowAndEveryCountIsSmallerByExactlyTheHiddenOnes() throws Exception {
		seed();
		Cookie normal = AuthTestSupport.normal(mvc);

		assertThat(total(normal, "/api/entries?size=1")).isEqualTo(LIVE - LIVE_HIDDEN);
		assertThat(total(normal, "/api/trash?size=1")).isEqualTo(TRASHED - TRASHED_HIDDEN);
		assertThat(EntryApi.ok(api.get(normal, "/api/export")).get("rounds")).hasSize(ROUNDS - ROUNDS_WITH_HIDDEN);
		assertThat(total(normal, "/api/tasks?size=1")).isEqualTo(TASKS - TASKS_HIDDEN);
		assertThat(size(normal, "/api/tags?limit=500")).isEqualTo(TAGS - TAGS_HIDDEN_ONLY);
		assertThat(size(normal, "/api/genres?limit=500")).isEqualTo(GENRES - GENRES_HIDDEN_ONLY);
		assertThat(size(normal, "/api/people?limit=500")).isEqualTo(ACTORS - ACTORS_HIDDEN_ONLY);
		assertThat(size(normal, "/api/composers?limit=500")).isEqualTo(COMPOSERS - COMPOSERS_HIDDEN_ONLY);
		assertThat(size(normal, "/api/filmmakers?limit=500")).isEqualTo(FILMMAKERS - FILMMAKERS_HIDDEN_ONLY);
		assertThat(size(normal, "/api/studios?limit=500")).isEqualTo(STUDIOS - STUDIOS_HIDDEN_ONLY);
		assertThat(size(normal, "/api/networks?limit=500")).isEqualTo(NETWORKS - NETWORKS_HIDDEN_ONLY);
		assertThat(size(normal, "/api/collections"))
			.isEqualTo(COLLECTIONS - COLLECTIONS_HIDDEN - COLLECTIONS_TRASHED_ONLY);
		assertThat(EntryApi.ok(api.get(normal, "/api/export")).get("collections"))
			.hasSize(COLLECTIONS - COLLECTIONS_HIDDEN - COLLECTIONS_TRASHED_ONLY);

		// the same numbers from the rows: not hidden, not deleted
		assertThat(jdbc.queryForObject("select count(*) from entry where not hidden and deleted_at is null",
				Integer.class))
			.isEqualTo(LIVE - LIVE_HIDDEN);
		assertThat(jdbc.queryForObject("select count(*) from tag where hidden", Integer.class)).isEqualTo(4);
		assertThat(jdbc.queryForObject("select count(*) from genre where hidden", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForObject("select count(*) from person where hidden", Integer.class)).isEqualTo(3);

		// no response of any list mentions a hidden thing: the hidden rows' names are nowhere in the answers
		List<String> hiddenNames = jdbc.queryForList("""
				select title from entry where hidden
				union select name from tag where hidden union select name from genre where hidden
				union select name from person where hidden union select name from studio where hidden
				union select name from network where hidden union select name from collection where hidden""",
				String.class);
		assertThat(hiddenNames).isNotEmpty();
		StringBuilder everything = new StringBuilder();
		for (String url : List.of("/api/entries?size=200", "/api/trash?size=200", "/api/tasks?size=100",
				"/api/people?limit=500", "/api/composers?limit=500", "/api/filmmakers?limit=500", "/api/studios?limit=500",
				"/api/networks?limit=500", "/api/collections", "/api/export")) {
			everything.append(api.get(normal, url).getContentAsString());
		}
		assertThat(everything).doesNotContain("Private Shelf", "After Midnight");
		// the labels as listed: a hidden tag is only in the list if a visible name equals it, which the same-name rule allows
		JsonNode tags = EntryApi.ok(api.get(normal, "/api/tags?limit=500"));
		assertThat(StreamSupport.stream(tags.spliterator(), false).map(t -> t.get("name").asString()))
			.doesNotContain("private", "late-night", "secret-stash");
		assertThat(everything).doesNotContain("\"hidden\"");
		// hidden entries' titles don't occur in the normal-mode answers (a title shared with a visible entry may)
		List<String> hiddenOnlyTitles = jdbc.queryForList("""
				select h.title from entry h where h.hidden and not exists
				(select 1 from entry v where not v.hidden and lower(v.title) = lower(h.title))""", String.class);
		assertThat(hiddenOnlyTitles).isNotEmpty();
		for (String title : hiddenOnlyTitles) {
			assertThat(everything.toString()).as("hidden entry %s", title).doesNotContain("\"" + title + "\"");
		}
	}

	@Test
	void noSecondSeedIntoANonEmptyDatabase() throws Exception {
		seed();
		int before = jdbc.queryForObject("select count(*) from entry", Integer.class);
		assertThat(demo.seedIfEmpty(seeder.load())).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(before);
		assertThat(jdbc.queryForObject("select count(*) from person", Integer.class)).isEqualTo(ACTORS);

		// one entry is enough, also one that only lives in the trash: the user's own data is never mixed with the seed
		TestData.wipe(jdbc);
		Cookie full = AuthTestSupport.full(mvc);
		var id = api.createId(full, EntryApi.movie("Only in the trash"));
		assertThat(api.delete(full, "/api/entries/" + id).getStatus()).isEqualTo(204);
		assertThat(jdbc.queryForObject("select count(*) from entry where deleted_at is not null", Integer.class))
			.isEqualTo(1);
		assertThat(demo.seedIfEmpty(seeder.load())).isFalse();
		assertThat(jdbc.queryForObject("select count(*) from entry", Integer.class)).isEqualTo(1);
	}

}
