package com.pmdb.controller.dto.search;

import java.util.List;

/**
 * The body of {@code POST /api/saved-searches}: a name and the filter and sort of {@link SearchRequest} (no paging).
 * The filter and sort are checked like a search that is run.
 */
public record SavedSearchRequest(String name, FilterNode filter, List<SearchRequest.SortRequest> sort) {
}
