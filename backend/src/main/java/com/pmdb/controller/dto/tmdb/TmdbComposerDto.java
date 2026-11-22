package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A composer in TMDB values (step 15): TMDB's person id and name. The id is what the client sends back as
 * {@code EntryRequest.tmdbComposerId}; it is absent for a composer of yours typed by hand (only on the {@code current}
 * side of the comparison screen).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbComposerDto(Integer tmdbPersonId, String name) {
}
