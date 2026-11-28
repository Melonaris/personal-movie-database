package com.pmdb.controller.dto.collection;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One tile of a collection's cover (step 28.17): an entry's title and, when it has one, its poster path.
 *
 * @param posterPath absent when the entry has no poster
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CoverEntryResponse(String title, String posterPath) {
}
