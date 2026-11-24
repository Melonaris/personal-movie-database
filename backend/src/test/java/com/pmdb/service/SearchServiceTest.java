package com.pmdb.service;

import static com.pmdb.controller.EntryApi.body;
import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.series;
import static com.pmdb.service.SearchServiceCheckTest.and;
import static com.pmdb.service.SearchServiceCheckTest.cond;
import static com.pmdb.service.SearchServiceCheckTest.or;
import static org.assertj.core.api.Assertions.assertThat;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.controller.EntryApi;
import com.pmdb.controller.TestData;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.field.FieldMetadata;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.SearchFilter;
import com.pmdb.model.search.SearchQuery;
import com.pmdb.model.search.SortDirection;
import com.pmdb.repository.spec.SpecificationBuilder;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * The search against a real database (SpecificationBuilder through EntryRepository.findLive): every operator on column,
 * label and computed fields, field states, the entry types a field applies to, nested groups, sorting and paging, and
 * the hidden and trash filters. Entries are created through the API; watch data is inserted directly.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SearchServiceTest {

	static final String SECRET = "zzsecret";

	static final SessionContext NORMAL = SessionContext.NORMAL;

	static final SessionContext FULL = SessionContext.FULL;

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	SearchService search;

	@Autowired
	FieldMetadataService metadata;

	EntryApi api;

	UUID heat;

	UUID breakingBad;

	UUID lost;

	@BeforeEach
	void seed() throws Exception {
		TestData.wipe(jdbc);
		api = new EntryApi(mvc);
		Cookie normal = AuthTestSupport.normal(mvc);
		Cookie full = AuthTestSupport.full(mvc);

		// Heat: watched twice, a visible and a hidden tag, two genres
		heat = api.createId(full,
				movie("Heat").known("releaseDate", "1995-12-15")
					.known("runtimeMinutes", 170)
					.known("description", "A heist thriller in Los Angeles")
					.known("tmdbId", 949)
					.known("tag", List.of("crime", SECRET + " tag"))
					.known("genre", List.of("Drama", "Action")));
		UUID hiddenTag = jdbc.queryForObject("select id from tag where name = ?", UUID.class, SECRET + " tag");
		mvc.perform(MockMvcRequestBuilders.patch("/api/tags/" + hiddenTag)
			.cookie(full)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"hidden\":true}"));
		watched(heat, "2020-01-01");
		watched(heat, "2024-05-01");
		// Ronin: want to watch, runtime MISSING, description UNKNOWN
		UUID ronin = api.createId(normal, movie("Ronin").known("status", "WANT_TO_WATCH")
			.known("releaseDate", "1998-09-25")
			.known("tag", List.of("Crime")));
		api.update(normal, ronin, body().missing("runtimeMinutes"));
		// Arrival: status MISSING, release date UNKNOWN
		UUID arrival = api.createId(normal, movie("arrival").known("runtimeMinutes", 116));
		api.update(normal, arrival, body().missing("status"));
		watched(arrival, "2023-03-03");
		// Breaking Bad: 2 seasons / 20 episodes, finished then abandoned a rewatch
		breakingBad = api.createId(normal,
				series("Breaking Bad").known("status", "WATCHED")
					.known("originalTitle", "Breaking Bad")
					.known("releaseDate", "2008-01-20")
					.known("seriesStatus", "ENDED")
					.known("genre", List.of("Drama"))
					.with("seasons", List.of(Map.of("seasonNumber", 1, "episodeCount", 7),
							Map.of("seasonNumber", 2, "episodeCount", 13))));
		watchthrough(breakingBad, "FINISHED", "2020-01-01T00:00:00Z");
		watchthrough(breakingBad, "ABANDONED", "2022-01-01T00:00:00Z");
		// Lost: series status UNKNOWN, no seasons, watching (an abandoned pass started later doesn't count)
		lost = api.createId(normal, series("Lost").known("releaseDate", "2004-09-22"));
		watchthrough(lost, "IN_PROGRESS", "2021-01-01T00:00:00Z");
		watchthrough(lost, "ABANDONED", "2023-01-01T00:00:00Z");
		// hidden and trashed entries that would match almost everything
		UUID hidden = api.createId(full, movie(SECRET + " Heat").with("hidden", true)
			.known("releaseDate", "1995-12-15")
			.known("runtimeMinutes", 170)
			.known("tag", List.of("crime"))
			.known("genre", List.of("Drama")));
		watched(hidden, "2024-05-01");
		UUID hiddenSeries = api.createId(full, series(SECRET + " Show").with("hidden", true)
			.known("genre", List.of("Drama")));
		watchthrough(hiddenSeries, "ABANDONED", "2022-01-01T00:00:00Z");
		UUID trashed = api.createId(normal, movie("Heat (trashed)").known("releaseDate", "1995-12-15")
			.known("tag", List.of("crime")));
		api.delete(normal, "/api/entries/" + trashed);
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private void watched(UUID entry, String date) {
		jdbc.update("insert into watch_event (id, entry_id, watched_on) values (?, ?, cast(? as date))",
				UUID.randomUUID(), entry, date);
	}

	private void watchthrough(UUID entry, String status, String createdAt) {
		jdbc.update("insert into watchthrough (id, entry_id, status, created_at) values (?, ?, ?, ?)", UUID.randomUUID(),
				entry, status, Timestamp.from(Instant.parse(createdAt)));
	}

	private Page<EntryWithStates> run(SessionContext ctx, SearchFilter filter) {
		return search.search(ctx, new SearchQuery(filter, null, null, null));
	}

	/** Titles of the matches, in the default order (title). */
	private List<String> titles(SessionContext ctx, SearchFilter filter) {
		return run(ctx, filter).getContent().stream().map(e -> e.entry().getTitle()).toList();
	}

	private List<String> titles(SearchFilter filter) {
		return titles(NORMAL, filter);
	}

	@Test
	void noFilterFindsEverythingVisibleAndLive() {
		assertThat(titles(null)).containsExactly("arrival", "Breaking Bad", "Heat", "Lost", "Ronin");
		assertThat(run(NORMAL, null).getTotalElements()).isEqualTo(5);
		assertThat(titles(FULL, null)).containsExactly("arrival", "Breaking Bad", "Heat", "Lost", "Ronin",
				SECRET + " Heat", SECRET + " Show");
	}

	@Test
	void textOperatorsIgnoreCase() {
		assertThat(titles(cond("title", Operator.EQ, "heat"))).containsExactly("Heat");
		assertThat(titles(cond("title", Operator.NEQ, "HEAT"))).containsExactly("arrival", "Breaking Bad", "Lost",
				"Ronin");
		assertThat(titles(cond("title", Operator.CONTAINS, "R"))).containsExactly("arrival", "Breaking Bad", "Ronin");
		assertThat(titles(cond("title", Operator.IN, List.of("lost", "Ronin", "nothing")))).containsExactly("Lost",
				"Ronin");
		assertThat(titles(cond("description", Operator.CONTAINS, "los angeles"))).containsExactly("Heat");
		// LIKE wildcards are plain characters
		assertThat(titles(cond("title", Operator.CONTAINS, "%"))).isEmpty();
		assertThat(titles(cond("title", Operator.CONTAINS, "_"))).isEmpty();
	}

	@Test
	void comparisonsOnlySeeRealValues() {
		// arrival's release date is unknown and Lost's runtime doesn't apply: neither ever matches a comparison
		assertThat(titles(cond("releaseDate", Operator.LT, "2000-01-01"))).containsExactly("Heat", "Ronin");
		assertThat(titles(cond("releaseDate", Operator.LTE, "1998-09-25"))).containsExactly("Heat", "Ronin");
		assertThat(titles(cond("releaseDate", Operator.GT, "2004-09-22"))).containsExactly("Breaking Bad");
		assertThat(titles(cond("releaseDate", Operator.GTE, "2004-09-22"))).containsExactly("Breaking Bad", "Lost");
		assertThat(titles(cond("releaseDate", Operator.EQ, "1995-12-15"))).containsExactly("Heat");
		assertThat(titles(cond("releaseDate", Operator.NEQ, "1995-12-15"))).containsExactly("Breaking Bad", "Lost",
				"Ronin");
		assertThat(titles(cond("releaseDate", Operator.BETWEEN, List.of("1995-12-15", "2004-09-22"))))
			.containsExactly("Heat", "Lost", "Ronin");
		assertThat(titles(cond("runtimeMinutes", Operator.GT, 120))).containsExactly("Heat");
		assertThat(titles(cond("runtimeMinutes", Operator.NEQ, 170))).containsExactly("arrival");
		assertThat(titles(cond("tmdbId", Operator.IN, List.of(949, 1)))).containsExactly("Heat");
		assertThat(titles(cond("runtimeMinutes", Operator.BETWEEN, List.of(100, 170)))).containsExactly("arrival", "Heat");
		assertThat(titles(cond("tmdbId", Operator.EQ, 949))).containsExactly("Heat");
		assertThat(titles(cond("status", Operator.EQ, "WATCHED"))).containsExactly("Breaking Bad", "Heat");
		assertThat(titles(cond("status", Operator.NEQ, "WATCHED"))).containsExactly("Lost", "Ronin");
		assertThat(titles(cond("status", Operator.IN, List.of("WANT_TO_WATCH")))).containsExactly("Lost", "Ronin");
		assertThat(titles(cond("type", Operator.EQ, "SERIES"))).containsExactly("Breaking Bad", "Lost");
		assertThat(titles(cond("type", Operator.NEQ, "SERIES"))).containsExactly("arrival", "Heat", "Ronin");
		assertThat(titles(cond("seriesStatus", Operator.EQ, "ENDED"))).containsExactly("Breaking Bad");
	}

	@Test
	void fieldStateOperatorsFollowTheUnknownMarker() {
		assertThat(titles(cond("runtimeMinutes", Operator.HAS_VALUE, null))).containsExactly("arrival", "Heat");
		assertThat(titles(cond("runtimeMinutes", Operator.IS_MISSING, null))).as("series are never missing a runtime")
			.containsExactly("Ronin");
		assertThat(titles(cond("runtimeMinutes", Operator.IS_UNKNOWN, null))).isEmpty();
		assertThat(titles(cond("releaseDate", Operator.IS_UNKNOWN, null))).containsExactly("arrival");
		assertThat(titles(cond("releaseDate", Operator.IS_MISSING, null))).isEmpty();
		assertThat(titles(cond("description", Operator.IS_UNKNOWN, null))).containsExactly("arrival", "Breaking Bad",
				"Lost", "Ronin");
		assertThat(titles(cond("description", Operator.HAS_VALUE, null))).containsExactly("Heat");
		assertThat(titles(cond("status", Operator.IS_MISSING, null))).containsExactly("arrival");
		assertThat(titles(cond("status", Operator.HAS_VALUE, null))).containsExactly("Breaking Bad", "Heat", "Lost",
				"Ronin");
		assertThat(titles(cond("seriesStatus", Operator.IS_UNKNOWN, null))).containsExactly("Lost");
		assertThat(titles(cond("seriesStatus", Operator.IS_MISSING, null))).as("movies are never missing it")
			.isEmpty();
		assertThat(titles(cond("originalTitle", Operator.HAS_VALUE, null))).containsExactly("Breaking Bad");
	}

	@Test
	void labelsMatchByNameIgnoringCaseWithoutDuplicateRows() {
		assertThat(titles(cond("tag", Operator.EQ, "CRIME"))).containsExactly("Heat", "Ronin");
		assertThat(titles(cond("tag", Operator.NEQ, "crime"))).containsExactly("arrival", "Breaking Bad", "Lost");
		assertThat(titles(cond("genre", Operator.IN, List.of("Drama", "Action", "Sci-Fi"))))
			.as("Heat has both genres but is listed once")
			.containsExactly("Breaking Bad", "Heat");
		assertThat(run(NORMAL, cond("genre", Operator.IN, List.of("Drama", "Action"))).getTotalElements())
			.isEqualTo(2);
		assertThat(titles(cond("genre", Operator.HAS_VALUE, null))).containsExactly("Breaking Bad", "Heat");
		assertThat(titles(cond("genre", Operator.IS_MISSING, null))).containsExactly("arrival", "Lost", "Ronin");
		assertThat(titles(cond("tag", Operator.IS_MISSING, null))).containsExactly("arrival", "Breaking Bad", "Lost");
	}

	/**
	 * Step 21: studios and networks have the genres' operators; a hidden one, or one only hidden or trashed entries
	 * carry, matches nothing in normal mode, and a network condition only ever matches series.
	 */
	@Test
	void studiosAndNetworksMatchLikeGenres() {
		UUID a24 = companyLabel("studio", "A24", false, heat, breakingBad);
		companyLabel("studio", SECRET + " studio", true, heat);
		companyLabel("network", "AMC", false, breakingBad);
		UUID hiddenEntry = jdbc.queryForObject("select id from entry where title = ?", UUID.class, SECRET + " Heat");
		companyLabel("studio", "Only hidden", false, hiddenEntry);
		assertThat(a24).isNotNull();

		assertThat(titles(cond("studio", Operator.EQ, "a24"))).containsExactly("Breaking Bad", "Heat");
		assertThat(titles(cond("studio", Operator.IN, List.of("A24", SECRET + " studio"))))
			.as("listed once").containsExactly("Breaking Bad", "Heat");
		assertThat(titles(cond("studio", Operator.NEQ, "A24"))).containsExactly("arrival", "Lost", "Ronin");
		assertThat(titles(cond("studio", Operator.HAS_VALUE, null))).containsExactly("Breaking Bad", "Heat");
		assertThat(titles(cond("studio", Operator.IS_MISSING, null))).containsExactly("arrival", "Lost", "Ronin");
		assertThat(titles(cond("network", Operator.EQ, "amc"))).containsExactly("Breaking Bad");
		assertThat(titles(cond("network", Operator.IS_MISSING, null))).as("series only").containsExactly("Lost");
		// hidden, only on a hidden entry, or unknown: nothing, exactly alike
		for (String name : List.of(SECRET + " studio", "Only hidden", "nonexistent")) {
			assertThat(titles(cond("studio", Operator.EQ, name))).as(name).isEmpty();
		}
		assertThat(titles(cond("studio", Operator.NEQ, SECRET + " studio")))
			.containsExactly("arrival", "Breaking Bad", "Heat", "Lost", "Ronin");
		assertThat(titles(FULL, cond("studio", Operator.EQ, SECRET + " STUDIO"))).containsExactly("Heat");
		assertThat(titles(FULL, cond("studio", Operator.EQ, "only hidden"))).containsExactly(SECRET + " Heat");
	}

	private UUID companyLabel(String table, String name, boolean isHidden, UUID... entries) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into " + table + " (id, name, hidden) values (?, ?, ?)", id, name, isHidden);
		for (UUID e : entries) {
			jdbc.update("insert into entry_" + table + " values (?, ?)", e, id);
		}
		return id;
	}

	@Test
	void computedFields() {
		assertThat(titles(cond("lastWatched", Operator.GTE, "2024-01-01"))).as("the latest viewing counts")
			.containsExactly("Heat");
		assertThat(titles(cond("lastWatched", Operator.LT, "2024-01-01"))).containsExactly("arrival");
		assertThat(titles(cond("lastWatched", Operator.EQ, "2020-01-01"))).isEmpty();
		assertThat(titles(cond("lastWatched", Operator.NEQ, "2024-05-01"))).containsExactly("arrival");
		assertThat(titles(cond("lastWatched", Operator.BETWEEN, List.of("2023-01-01", "2023-12-31"))))
			.containsExactly("arrival");
		assertThat(titles(cond("lastWatched", Operator.HAS_VALUE, null))).containsExactly("arrival", "Heat");
		assertThat(titles(cond("seasonCount", Operator.EQ, 2))).containsExactly("Breaking Bad");
		assertThat(titles(cond("seasonCount", Operator.LT, 5))).as("Lost has no season data, not 0 seasons")
			.containsExactly("Breaking Bad");
		assertThat(titles(cond("seasonCount", Operator.IN, List.of(1, 2)))).containsExactly("Breaking Bad");
		assertThat(titles(cond("seasonCount", Operator.HAS_VALUE, null))).containsExactly("Breaking Bad");
		assertThat(titles(cond("totalEpisodes", Operator.GTE, 20))).containsExactly("Breaking Bad");
		assertThat(titles(cond("totalEpisodes", Operator.GT, 20))).isEmpty();
		assertThat(titles(cond("totalEpisodes", Operator.BETWEEN, List.of(10, 30)))).containsExactly("Breaking Bad");
		assertThat(titles(cond("totalEpisodes", Operator.NEQ, 5))).containsExactly("Breaking Bad");
		// the deciding watchthrough: IN_PROGRESS wins, otherwise the most recently created one
		assertThat(titles(cond("watchthroughStatus", Operator.EQ, "ABANDONED"))).containsExactly("Breaking Bad");
		assertThat(titles(cond("watchthroughStatus", Operator.EQ, "FINISHED"))).isEmpty();
		assertThat(titles(cond("watchthroughStatus", Operator.EQ, "IN_PROGRESS"))).containsExactly("Lost");
		assertThat(titles(cond("watchthroughStatus", Operator.NEQ, "IN_PROGRESS"))).containsExactly("Breaking Bad");
		assertThat(titles(cond("watchthroughStatus", Operator.IN, List.of("IN_PROGRESS", "FINISHED"))))
			.containsExactly("Lost");
		assertThat(titles(cond("watchthroughStatus", Operator.HAS_VALUE, null))).containsExactly("Breaking Bad",
				"Lost");
	}

	/** The search agrees with the computed values the entries show. */
	@Test
	void computedFieldsMatchWhatTheEntryShows() {
		EntryWithStates bb = run(NORMAL, cond("watchthroughStatus", Operator.EQ, "ABANDONED")).getContent().getFirst();
		assertThat(bb.computed().watchthroughStatus()).hasToString("ABANDONED");
		assertThat(bb.computed().seasonCount()).isEqualTo(2);
		assertThat(bb.computed().totalEpisodes()).isEqualTo(20);
		EntryWithStates l = run(NORMAL, cond("watchthroughStatus", Operator.EQ, "IN_PROGRESS")).getContent().getFirst();
		assertThat(l.entry().getId()).isEqualTo(lost);
		assertThat(l.computed().watchthroughStatus()).hasToString("IN_PROGRESS");
	}

	/** Every operator of every field (as /api/fields offers them) builds a query the database accepts. */
	@Test
	void everyFieldAndOperatorRuns() {
		for (SessionContext ctx : List.of(NORMAL, FULL)) {
			for (FieldMetadata f : metadata.fields(ctx.fullAccess())) {
				Object sample = switch (f.valueType()) {
					case NUMBER, DURATION -> 1;
					case DATE -> "2000-01-01";
					case ENUM -> f.enumValues().getFirst();
					case BOOLEAN -> true;
					default -> "x";
				};
				for (Operator op : f.operators()) {
					Object value = switch (op) {
						case HAS_VALUE, IS_UNKNOWN, IS_MISSING -> null;
						case BETWEEN -> List.of(sample, sample);
						case IN -> List.of(sample);
						default -> sample;
					};
					Page<EntryWithStates> page = run(ctx, and(cond(f.key(), op, value), cond("title", Operator.NEQ, "-")));
					assertThat(page.getTotalElements()).as(f.key() + " " + op).isEqualTo(page.getContent().size());
				}
			}
		}
	}

	@Test
	void everyComputedFieldHasASearchRule() {
		assertThat(metadata.fields(true).stream().filter(f -> f.readOnly() && !f.searchOnly()).map(f -> f.key()))
			.containsExactlyInAnyOrderElementsOf(SpecificationBuilder.COMPUTED_FIELDS);
		// step 13, D2: the one search-only field, with its own rule (SpecificationBuilder.actor)
		assertThat(metadata.fields(true).stream().filter(f -> f.searchOnly()).map(f -> f.key())).containsExactly("actor");
	}

	@Test
	void nestedGroups() {
		// the plan's example: series AND (released since 2015 OR Sci-Fi/Drama) AND abandoned
		assertThat(titles(and(cond("type", Operator.EQ, "SERIES"),
				or(cond("releaseDate", Operator.GTE, "2015-01-01"), cond("genre", Operator.IN, List.of("Sci-Fi", "Drama"))),
				cond("watchthroughStatus", Operator.EQ, "ABANDONED"))))
			.containsExactly("Breaking Bad");
		assertThat(titles(or(cond("title", Operator.EQ, "Heat"),
				and(cond("type", Operator.EQ, "SERIES"), cond("status", Operator.EQ, "WANT_TO_WATCH")))))
			.containsExactly("Heat", "Lost");
		assertThat(titles(and(cond("tag", Operator.EQ, "crime"),
				or(cond("status", Operator.IS_MISSING, null), and(cond("runtimeMinutes", Operator.IS_MISSING, null))))))
			.containsExactly("Ronin");
	}

	@Test
	void sortingAndPaging() {
		SearchQuery byDate = new SearchQuery(null,
				List.of(new SearchQuery.Sort("releaseDate", SortDirection.DESC)), 0, 3);
		Page<EntryWithStates> first = search.search(NORMAL, byDate);
		assertThat(first.getContent()).extracting(e -> e.entry().getTitle())
			.containsExactly("Breaking Bad", "Lost", "Ronin");
		assertThat(first.getTotalElements()).isEqualTo(5);
		assertThat(first.getTotalPages()).isEqualTo(2);
		Page<EntryWithStates> second = search.search(NORMAL,
				new SearchQuery(null, byDate.sort(), 1, 3));
		assertThat(second.getContent()).extracting(e -> e.entry().getTitle())
			.as("entries without a release date come last").containsExactly("Heat", "arrival");
		assertThat(search.search(NORMAL, new SearchQuery(null,
				List.of(new SearchQuery.Sort("releaseDate", SortDirection.ASC)), 0, 50)).getContent())
			.extracting(e -> e.entry().getTitle())
			.containsExactly("Heat", "Ronin", "Lost", "Breaking Bad", "arrival");
		assertThat(search.search(NORMAL, new SearchQuery(null,
				List.of(new SearchQuery.Sort("title", SortDirection.DESC)), 0, 50)).getContent())
			.extracting(e -> e.entry().getTitle())
			.as("title sorts ignoring case").containsExactly("Ronin", "Lost", "Heat", "Breaking Bad", "arrival");
	}

	@Test
	void hiddenAndTrashedEntriesNeverMatchInNormalMode() {
		assertThat(titles(cond("title", Operator.CONTAINS, "heat"))).containsExactly("Heat");
		assertThat(titles(cond("title", Operator.CONTAINS, SECRET))).isEmpty();
		assertThat(run(NORMAL, cond("title", Operator.CONTAINS, SECRET)).getTotalElements()).isZero();
		assertThat(titles(cond("watchthroughStatus", Operator.EQ, "ABANDONED"))).containsExactly("Breaking Bad");
		assertThat(titles(cond("lastWatched", Operator.EQ, "2024-05-01"))).containsExactly("Heat");
		// full mode sees hidden entries (and can filter on hidden), but never the trash
		assertThat(titles(FULL, cond("title", Operator.CONTAINS, "heat"))).containsExactly("Heat", SECRET + " Heat");
		assertThat(titles(FULL, cond("hidden", Operator.EQ, true))).containsExactly(SECRET + " Heat",
				SECRET + " Show");
		assertThat(titles(FULL, cond("hidden", Operator.EQ, false))).containsExactly("arrival", "Breaking Bad", "Heat",
				"Lost", "Ronin");
		assertThat(titles(FULL, cond("title", Operator.CONTAINS, "trashed"))).isEmpty();
	}

	@Test
	void aHiddenTagMatchesNothingInNormalMode() throws Exception {
		assertThat(titles(cond("tag", Operator.EQ, SECRET + " tag"))).isEmpty();
		assertThat(titles(cond("tag", Operator.IN, List.of(SECRET + " tag", "nothing")))).isEmpty();
		// "doesn't have it" is true for everyone, exactly as for a tag that doesn't exist
		assertThat(titles(cond("tag", Operator.NEQ, SECRET + " tag"))).isEqualTo(titles(cond("tag", Operator.NEQ,
				"nonexistent tag")));
		// Heat's only other tag is visible, so it has a tag; an entry whose only tag is hidden would have none
		assertThat(titles(FULL, cond("tag", Operator.EQ, SECRET + " tag"))).containsExactly("Heat");
		api.update(AuthTestSupport.full(mvc), heat, body().known("tag", List.of(SECRET + " tag")));
		assertThat(titles(cond("tag", Operator.IS_MISSING, null))).contains("Heat");
		assertThat(titles(cond("tag", Operator.HAS_VALUE, null))).doesNotContain("Heat");
		assertThat(titles(FULL, cond("tag", Operator.HAS_VALUE, null))).contains("Heat");
	}

}
