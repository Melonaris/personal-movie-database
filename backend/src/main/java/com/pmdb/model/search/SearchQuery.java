package com.pmdb.model.search;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A search as the client sent it (not yet checked).
 *
 * @param filter the filter tree, or null for "everything"
 * @param sort sort orders, first one wins; null or empty = by title
 * @param page zero-based page, null = 0
 * @param size page size, null = the default
 */
public record SearchQuery(SearchFilter filter, List<Sort> sort, Integer page, Integer size) {

	public SearchQuery {
		// may contain nulls (raw JSON); the service reports them
		sort = sort == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(sort));
	}

	/** One sort order; {@code dir} null = ascending. */
	public record Sort(String field, SortDirection dir) {
	}

}
