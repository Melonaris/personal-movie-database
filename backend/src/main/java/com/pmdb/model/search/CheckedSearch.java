package com.pmdb.model.search;

import com.pmdb.model.field.FieldMetadata;
import java.util.List;

/**
 * A search that {@code SearchService} has checked.
 *
 * @param filter the checked filter tree, or null for "no restriction"
 * @param sort sort orders over sortable fields (see {@link FieldMetadata#sortable()}); the title and the id are
 * appended as tie-breakers when the query is built
 * @param page zero-based page
 * @param size page size
 */
public record CheckedSearch(CheckedFilter filter, List<Sort> sort, int page, int size) {

	public CheckedSearch {
		sort = List.copyOf(sort);
	}

	/** One checked sort order. */
	public record Sort(FieldMetadata field, SortDirection dir) {
	}

}
