package com.pmdb.service;

import static com.pmdb.controller.EntryApi.movie;
import static com.pmdb.controller.EntryApi.series;
import static com.pmdb.service.SearchServiceCheckTest.cond;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.pmdb.TestcontainersConfiguration;
import com.pmdb.controller.EntryApi;
import com.pmdb.controller.TestData;
import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.EntryWithStates;
import com.pmdb.model.SessionContext;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.SearchQuery;
import com.pmdb.model.search.SortDirection;
import com.pmdb.security.AuthTestSupport;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The search's sort-only keys (step 17, plan.md → Feature 8): {@code createdAt}, {@code updatedAt} and
 * {@code watchStarted} sort the list but are no fields: never filterable, never in the field list; ties fall back to
 * title and id, entries without a value come last in both directions; a hidden series being watched is neither listed
 * nor counted in normal mode.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SearchSortOnlyKeysTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	SearchService search;

	@Autowired
	FieldMetadataService metadata;

	UUID alpha;

	UUID bravo;

	UUID charlie;

	UUID delta;

	UUID echo;

	UUID hiddenShow;

	@BeforeEach
	void seed() throws Exception {
		TestData.wipe(jdbc);
		EntryApi api = new EntryApi(mvc);
		Cookie normal = AuthTestSupport.normal(mvc);
		Cookie full = AuthTestSupport.full(mvc);
		alpha = api.createId(normal, series("Alpha"));
		bravo = api.createId(normal, series("Bravo"));
		charlie = api.createId(normal, series("Charlie"));
		delta = api.createId(normal, movie("Delta"));
		echo = api.createId(normal, series("echo"));
		hiddenShow = api.createId(full, series("Hidden show").with("hidden", true));
		// created: Charlie oldest, then Alpha and Bravo at the same moment, Delta, echo, the hidden show newest
		created(charlie, "2020-01-01T00:00:00Z");
		created(alpha, "2020-02-01T00:00:00Z");
		created(bravo, "2020-02-01T00:00:00Z");
		created(delta, "2020-03-01T00:00:00Z");
		created(echo, "2020-04-01T00:00:00Z");
		created(hiddenShow, "2020-05-01T00:00:00Z");
		// updated: the reverse order, Alpha and Bravo tie
		updated(charlie, "2021-05-01T00:00:00Z");
		updated(alpha, "2021-04-01T00:00:00Z");
		updated(bravo, "2021-04-01T00:00:00Z");
		updated(delta, "2021-03-01T00:00:00Z");
		updated(echo, "2021-02-01T00:00:00Z");
		updated(hiddenShow, "2021-01-01T00:00:00Z");
		// watching: Bravo since March, Alpha since April, Charlie finished (no running pass), the hidden show since June
		running(bravo, "2022-03-01");
		running(alpha, "2022-04-01");
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on, finished_on, created_at)"
				+ " values (?, ?, 'FINISHED', date '2023-01-01', date '2023-02-01', now())", UUID.randomUUID(), charlie);
		// an abandoned pass started later than the running one doesn't count
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on, finished_on, created_at)"
				+ " values (?, ?, 'ABANDONED', date '2023-06-01', date '2023-06-02', now())", UUID.randomUUID(), alpha);
		running(hiddenShow, "2022-06-01");
	}

	@AfterEach
	void clean() {
		TestData.wipe(jdbc);
	}

	private void created(UUID id, String at) {
		jdbc.update("update entry set created_at = ? where id = ?", Timestamp.from(Instant.parse(at)), id);
	}

	private void updated(UUID id, String at) {
		jdbc.update("update entry set updated_at = ? where id = ?", Timestamp.from(Instant.parse(at)), id);
	}

	private void running(UUID entry, String startedOn) {
		jdbc.update("insert into watchthrough (id, entry_id, status, started_on, created_at)"
				+ " values (?, ?, 'IN_PROGRESS', cast(? as date), now())", UUID.randomUUID(), entry, startedOn);
	}

	private List<String> titles(SessionContext ctx, String key, SortDirection dir) {
		return page(ctx, key, dir).getContent().stream().map(e -> e.entry().getTitle()).toList();
	}

	private Page<EntryWithStates> page(SessionContext ctx, String key, SortDirection dir) {
		return search.search(ctx, new SearchQuery(null, List.of(new SearchQuery.Sort(key, dir)), 0, 50));
	}

	@Test
	void createdAtSortsBothWaysAndTiesFallBackToTitle() {
		assertThat(titles(SessionContext.NORMAL, "createdAt", SortDirection.ASC))
			.containsExactly("Charlie", "Alpha", "Bravo", "Delta", "echo");
		assertThat(titles(SessionContext.NORMAL, "createdAt", SortDirection.DESC))
			.containsExactly("echo", "Delta", "Alpha", "Bravo", "Charlie");
	}

	@Test
	void updatedAtSortsBothWaysAndTiesFallBackToTitle() {
		assertThat(titles(SessionContext.NORMAL, "updatedAt", SortDirection.DESC))
			.containsExactly("Charlie", "Alpha", "Bravo", "Delta", "echo");
		assertThat(titles(SessionContext.NORMAL, "updatedAt", SortDirection.ASC))
			.containsExactly("echo", "Delta", "Alpha", "Bravo", "Charlie");
	}

	@Test
	void watchStartedUsesTheRunningPassAndPutsEntriesWithoutOneLastInBothDirections() {
		assertThat(titles(SessionContext.NORMAL, "watchStarted", SortDirection.DESC))
			.as("newest first, the rest by title").containsExactly("Alpha", "Bravo", "Charlie", "Delta", "echo");
		assertThat(titles(SessionContext.NORMAL, "watchStarted", SortDirection.ASC))
			.as("oldest first, still the rest last").containsExactly("Bravo", "Alpha", "Charlie", "Delta", "echo");
	}

	@Test
	void aSecondOrderBreaksATieAndTheSameKeyTwiceIsAnError() {
		List<SearchQuery.Sort> sorts = List.of(new SearchQuery.Sort("createdAt", SortDirection.DESC),
				new SearchQuery.Sort("title", SortDirection.DESC));
		assertThat(search.search(SessionContext.NORMAL, new SearchQuery(null, sorts, 0, 50))
			.getContent()
			.stream()
			.map(e -> e.entry().getTitle())
			.toList()).containsExactly("echo", "Delta", "Bravo", "Alpha", "Charlie");
		FieldValidationException twice = catchThrowableOfType(FieldValidationException.class,
				() -> search.check(SessionContext.NORMAL,
						new SearchQuery(null, List.of(new SearchQuery.Sort("createdAt", null),
								new SearchQuery.Sort("createdAt", SortDirection.DESC)), null, null)));
		assertThat(twice.errors()).containsOnlyKeys("sort[1].field");
	}

	@Test
	void anUnknownKeyIsStillRejectedAndTheSortOnlyKeysAreNoFields() {
		FieldValidationException unknown = catchThrowableOfType(FieldValidationException.class,
				() -> search.check(SessionContext.NORMAL,
						new SearchQuery(null, List.of(new SearchQuery.Sort("watchStart", null)), null, null)));
		assertThat(unknown.errors()).containsEntry("sort[0].field", SearchService.UNKNOWN_FIELD);
		for (String key : List.of("createdAt", "updatedAt", "watchStarted", "score")) {
			assertThat(metadata.find(key, false)).as(key + " is not a field").isEmpty();
			assertThat(metadata.find(key, true)).as(key + " is not a field in full mode").isEmpty();
			FieldValidationException condition = catchThrowableOfType(FieldValidationException.class,
					() -> search.check(SessionContext.NORMAL,
							new SearchQuery(cond(key, Operator.GTE, "2020-01-01"), null, null, null)));
			assertThat(condition.errors()).as("a condition on " + key).containsEntry("filter.field",
					SearchService.UNKNOWN_FIELD);
		}
	}

	@Test
	void aHiddenSeriesBeingWatchedIsNeitherListedNorCountedInNormalMode() {
		for (String key : List.of("createdAt", "updatedAt", "watchStarted", "score")) {
			for (SortDirection dir : SortDirection.values()) {
				Page<EntryWithStates> normal = page(SessionContext.NORMAL, key, dir);
				assertThat(normal.getTotalElements()).as(key + " " + dir + " total").isEqualTo(5);
				assertThat(normal.getContent()).extracting(e -> e.entry().getTitle()).doesNotContain("Hidden show");
			}
		}
		// full mode sees it, in its place: started in June, so first under watchStarted DESC
		assertThat(titles(SessionContext.FULL, "watchStarted", SortDirection.DESC)).first().isEqualTo("Hidden show");
		assertThat(page(SessionContext.FULL, "watchStarted", SortDirection.DESC).getTotalElements()).isEqualTo(6);
	}

}
