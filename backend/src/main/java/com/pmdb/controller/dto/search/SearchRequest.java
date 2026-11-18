package com.pmdb.controller.dto.search;

import com.pmdb.model.search.SortDirection;
import java.util.List;

/**
 * The body of {@code POST /api/entries/search}:
 *
 * <pre>
 * { "filter": { "op": "AND", "children": [ { "field": "type", "cmp": "EQ", "value": "SERIES" }, ... ] },
 *   "sort": [ { "field": "releaseDate", "dir": "DESC" } ], "page": 0, "size": 50 }
 * </pre>
 *
 * Every property is optional: no filter finds every entry the session may see, no sort sorts by title.
 */
public record SearchRequest(FilterNode filter, List<SortRequest> sort, Integer page, Integer size) {

	/** One sort order; {@code dir} defaults to ASC. */
	public record SortRequest(String field, SortDirection dir) {
	}

}
