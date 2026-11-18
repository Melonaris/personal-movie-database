package com.pmdb.controller.dto.search;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The JSON stored for a saved search: the filter and sort of the request, as sent. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SavedSearchDefinition(FilterNode filter, List<SearchRequest.SortRequest> sort) {
}
