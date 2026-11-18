package com.pmdb.controller.dto.search;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/** A saved search: its name and the filter and sort to send to {@code POST /api/entries/search}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SavedSearchResponse(UUID id, String name, FilterNode filter, List<SearchRequest.SortRequest> sort) {
}
