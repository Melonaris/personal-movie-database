package com.pmdb.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.pmdb.exception.FieldValidationException;
import com.pmdb.model.SessionContext;
import com.pmdb.model.entity.Entry;
import com.pmdb.model.field.Operator;
import com.pmdb.model.search.CheckedFilter;
import com.pmdb.model.search.CheckedSearch;
import com.pmdb.model.search.GroupOperator;
import com.pmdb.model.search.SearchFilter;
import com.pmdb.model.search.SearchQuery;
import com.pmdb.model.search.SortDirection;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** SearchService.check without Spring: fields and operators against the metadata, values, limits, sorting. */
class SearchServiceCheckTest {

	private final SearchService search = new SearchService(
			new FieldMetadataService(Entry.class, FieldMetadataServiceTest.migrationRows()), null, null);

	static SearchFilter.Condition cond(String field, Operator cmp, Object value) {
		return new SearchFilter.Condition(field, cmp, value);
	}

	static SearchFilter.Group and(SearchFilter... children) {
		return new SearchFilter.Group(GroupOperator.AND, java.util.Arrays.asList(children));
	}

	static SearchFilter.Group or(SearchFilter... children) {
		return new SearchFilter.Group(GroupOperator.OR, java.util.Arrays.asList(children));
	}

	private CheckedSearch check(SessionContext ctx, SearchFilter filter) {
		return search.check(ctx, new SearchQuery(filter, null, null, null));
	}

	private Map<String, String> errors(SessionContext ctx, SearchFilter filter) {
		return errors(ctx, new SearchQuery(filter, null, null, null));
	}

	private Map<String, String> errors(SessionContext ctx, SearchQuery query) {
		FieldValidationException e = catchThrowableOfType(FieldValidationException.class,
				() -> search.check(ctx, query));
		assertThat(e).as("expected a rejection").isNotNull();
		return e.errors();
	}

	@Test
	void thePlansExampleTreeIsAccepted() {
		CheckedSearch checked = check(SessionContext.NORMAL,
				and(cond("type", Operator.EQ, "SERIES"),
						or(cond("releaseDate", Operator.GTE, "2015-01-01"),
								cond("genre", Operator.IN, List.of("Sci-Fi", "Drama"))),
						cond("watchthroughStatus", Operator.EQ, "ABANDONED")));
		CheckedFilter.Group root = (CheckedFilter.Group) checked.filter();
		assertThat(root.op()).isEqualTo(GroupOperator.AND);
		assertThat(root.children()).hasSize(3);
		CheckedFilter.Group inner = (CheckedFilter.Group) root.children().get(1);
		assertThat(inner.op()).isEqualTo(GroupOperator.OR);
		CheckedFilter.Condition date = (CheckedFilter.Condition) inner.children().get(0);
		assertThat(date.field().key()).isEqualTo("releaseDate");
		assertThat(date.values()).containsExactly(LocalDate.of(2015, 1, 1));
		assertThat(((CheckedFilter.Condition) inner.children().get(1)).values()).containsExactly("Sci-Fi", "Drama");
		assertThat(checked.page()).isZero();
		assertThat(checked.size()).isEqualTo(SearchService.DEFAULT_SIZE);
	}

	@Test
	void valuesAreConvertedToTheFieldsValueType() {
		assertThat(single("runtimeMinutes", Operator.GT, 90)).isEqualTo(90);
		assertThat(single("runtimeMinutes", Operator.GT, 90.0)).isEqualTo(90);
		assertThat(single("runtimeMinutes", Operator.GT, "90")).isEqualTo(90);
		assertThat(single("seasonCount", Operator.LTE, 3L)).isEqualTo(3);
		assertThat(single("lastWatched", Operator.LT, "2020-02-29")).isEqualTo(LocalDate.of(2020, 2, 29));
		assertThat(single("title", Operator.CONTAINS, "  heat ")).isEqualTo("heat");
		assertThat(single("status", Operator.EQ, "WATCHED")).isEqualTo("WATCHED");
		assertThat(single("hidden", Operator.EQ, true, SessionContext.FULL)).isEqualTo(true);
		assertThat(single("hidden", Operator.EQ, "false", SessionContext.FULL)).isEqualTo(false);
		CheckedFilter.Condition between = (CheckedFilter.Condition) check(SessionContext.NORMAL,
				cond("releaseDate", Operator.BETWEEN, List.of("2000-01-01", "2009-12-31"))).filter();
		assertThat(between.values()).containsExactly(LocalDate.of(2000, 1, 1), LocalDate.of(2009, 12, 31));
		CheckedFilter.Condition in = (CheckedFilter.Condition) check(SessionContext.NORMAL,
				cond("tmdbId", Operator.IN, List.of(1, 2, 2, "3"))).filter();
		assertThat(in.values()).containsExactly(1, 2, 3);
		CheckedFilter.Condition missing = (CheckedFilter.Condition) check(SessionContext.NORMAL,
				cond("description", Operator.IS_MISSING, null)).filter();
		assertThat(missing.values()).isEmpty();
	}

	private Object single(String field, Operator op, Object value) {
		return single(field, op, value, SessionContext.NORMAL);
	}

	private Object single(String field, Operator op, Object value, SessionContext ctx) {
		return ((CheckedFilter.Condition) check(ctx, cond(field, op, value)).filter()).value();
	}

	@Test
	void unknownFieldsAndOperatorsAreRejected() {
		assertThat(errors(SessionContext.NORMAL, cond("nope", Operator.EQ, "x")))
			.containsExactly(Map.entry("filter.field", "is not a known field"));
		assertThat(errors(SessionContext.NORMAL, cond(null, Operator.EQ, "x")))
			.containsExactly(Map.entry("filter.field", "is required"));
		assertThat(errors(SessionContext.NORMAL, cond("title", null, "x")))
			.containsExactly(Map.entry("filter.cmp", "is required"));
		// title is required: no field-state operators; descriptions only CONTAINS
		assertThat(errors(SessionContext.NORMAL, cond("title", Operator.IS_MISSING, null)))
			.containsExactly(Map.entry("filter.cmp", "Title does not support IS_MISSING"));
		assertThat(errors(SessionContext.NORMAL, cond("description", Operator.EQ, "x")))
			.containsExactly(Map.entry("filter.cmp", "Description does not support EQ"));
		// tags can't be unknown; computed fields can't be unknown or missing
		assertThat(errors(SessionContext.NORMAL, cond("tag", Operator.IS_UNKNOWN, null))).containsKey("filter.cmp");
		assertThat(errors(SessionContext.NORMAL, cond("lastWatched", Operator.IS_MISSING, null)))
			.containsKey("filter.cmp");
		assertThat(errors(SessionContext.NORMAL, cond("posterPath", Operator.EQ, "x")))
			.containsExactly(Map.entry("filter.field", "Poster can't be searched"));
	}

	/** In normal mode, the hidden field doesn't exist: same error as a nonexistent key, wherever it is named. */
	@Test
	void inNormalModeTheHiddenFieldIsRejectedExactlyLikeANonexistentOne() {
		for (Operator op : Operator.values()) {
			assertThat(errors(SessionContext.NORMAL, and(cond("hidden", op, true))))
				.isEqualTo(errors(SessionContext.NORMAL, and(cond("nonexistent", op, true))));
		}
		assertThat(errors(SessionContext.NORMAL, new SearchQuery(null, List.of(new SearchQuery.Sort("hidden", null)),
				null, null)))
			.isEqualTo(errors(SessionContext.NORMAL,
					new SearchQuery(null, List.of(new SearchQuery.Sort("nonexistent", null)), null, null)))
			.containsExactly(Map.entry("sort[0].field", "is not a known field"));
		// full mode knows it
		assertThat(check(SessionContext.FULL, cond("hidden", Operator.EQ, true)).filter()).isNotNull();
	}

	@Test
	void badValuesAreRejected() {
		assertThat(errors(SessionContext.NORMAL, cond("releaseDate", Operator.GT, "soon")))
			.containsExactly(Map.entry("filter.value", "Release date must be a date (YYYY-MM-DD)"));
		assertThat(errors(SessionContext.NORMAL, cond("runtimeMinutes", Operator.GT, 1.5)))
			.containsExactly(Map.entry("filter.value", "Runtime must be a whole number"));
		assertThat(errors(SessionContext.NORMAL, cond("runtimeMinutes", Operator.GT, 3_000_000_000L)))
			.containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("status", Operator.EQ, "SOMETIME")))
			.containsExactly(Map.entry("filter.value", "Status must be one of WANT_TO_WATCH, WATCHED"));
		assertThat(errors(SessionContext.NORMAL, cond("title", Operator.CONTAINS, " "))).containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("title", Operator.CONTAINS, "x".repeat(201))))
			.containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("title", Operator.EQ, null))).containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("title", Operator.EQ, List.of("a"))))
			.containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("title", Operator.EQ, 5))).containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("releaseDate", Operator.HAS_VALUE, "2000-01-01")))
			.containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("releaseDate", Operator.BETWEEN, List.of("2000-01-01"))))
			.containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL,
				cond("releaseDate", Operator.BETWEEN, List.of("2010-01-01", "2000-01-01"))))
			.containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("tmdbId", Operator.IN, List.of()))).containsKey("filter.value");
		assertThat(errors(SessionContext.NORMAL, cond("tmdbId", Operator.IN, 5))).containsKey("filter.value");
		List<Integer> tooMany = new ArrayList<>();
		for (int i = 0; i <= SearchService.MAX_VALUES; i++) {
			tooMany.add(i);
		}
		assertThat(errors(SessionContext.NORMAL, cond("tmdbId", Operator.IN, tooMany))).containsKey("filter.value");
		assertThat(errors(SessionContext.FULL, cond("hidden", Operator.EQ, "yes"))).containsKey("filter.value");
	}

	@Test
	void everyErrorInTheTreeIsReportedWithItsPosition() {
		assertThat(errors(SessionContext.NORMAL,
				and(cond("title", Operator.CONTAINS, "ok"),
						or(cond("nope", Operator.EQ, 1), cond("releaseDate", Operator.LT, "x")), null,
						new SearchFilter.Group(null, List.of()))))
			.containsOnlyKeys("filter.children[1].children[0].field", "filter.children[1].children[1].value",
					"filter.children[2]", "filter.children[3].op");
	}

	@Test
	void emptyGroupsPlaceNoRestrictionAndSingleChildGroupsCollapse() {
		assertThat(check(SessionContext.NORMAL, and()).filter()).isNull();
		assertThat(check(SessionContext.NORMAL, or(and(), or())).filter()).isNull();
		assertThat(check(SessionContext.NORMAL, null).filter()).isNull();
		CheckedFilter single = check(SessionContext.NORMAL, and(or(), cond("title", Operator.CONTAINS, "x"))).filter();
		assertThat(single).isInstanceOf(CheckedFilter.Condition.class);
	}

	@Test
	void theTreeIsCappedInDepthAndNodeCount() {
		SearchFilter deep = cond("title", Operator.CONTAINS, "x");
		for (int level = 1; level < SearchService.MAX_DEPTH; level++) {
			deep = and(deep);
		}
		assertThat(check(SessionContext.NORMAL, deep).filter()).isNotNull();
		assertThat(errors(SessionContext.NORMAL, and(deep))).containsOnlyKeys("filter");

		SearchFilter[] many = new SearchFilter[SearchService.MAX_NODES - 1];
		java.util.Arrays.fill(many, cond("title", Operator.CONTAINS, "x"));
		assertThat(check(SessionContext.NORMAL, and(many)).filter()).isNotNull();
		SearchFilter[] tooMany = new SearchFilter[SearchService.MAX_NODES];
		java.util.Arrays.fill(tooMany, cond("title", Operator.CONTAINS, "x"));
		assertThat(errors(SessionContext.NORMAL, and(tooMany))).containsOnlyKeys("filter");
	}

	@Test
	void sortingAcceptsSortableFieldsOnly() {
		CheckedSearch checked = search.check(SessionContext.NORMAL,
				new SearchQuery(null, List.of(new SearchQuery.Sort("releaseDate", SortDirection.DESC),
						new SearchQuery.Sort("title", null)), 2, 500));
		assertThat(checked.sort()).extracting(CheckedSearch.Sort::key, CheckedSearch.Sort::dir)
			.containsExactly(org.assertj.core.groups.Tuple.tuple("releaseDate", SortDirection.DESC),
					org.assertj.core.groups.Tuple.tuple("title", SortDirection.ASC));
		assertThat(checked.page()).isEqualTo(2);
		assertThat(checked.size()).isEqualTo(200);
		assertThat(errors(SessionContext.NORMAL,
				new SearchQuery(null, List.of(new SearchQuery.Sort("description", null),
						new SearchQuery.Sort("tag", null), new SearchQuery.Sort("lastWatched", null)), null, null)))
			.containsOnlyKeys("sort[0].field", "sort[1].field", "sort[2].field");
		assertThat(errors(SessionContext.NORMAL, new SearchQuery(null,
				List.of(new SearchQuery.Sort("title", null), new SearchQuery.Sort("title", SortDirection.DESC)), null,
				null)))
			.containsOnlyKeys("sort[1].field");
		assertThatThrownBy(() -> search.check(SessionContext.NORMAL,
				new SearchQuery(null, java.util.Collections.nCopies(4, new SearchQuery.Sort("title", null)), null,
						null)))
			.isInstanceOf(FieldValidationException.class);
		assertThat(search.check(SessionContext.FULL,
				new SearchQuery(null, List.of(new SearchQuery.Sort("hidden", null)), null, null)).sort()).hasSize(1);
	}

}
