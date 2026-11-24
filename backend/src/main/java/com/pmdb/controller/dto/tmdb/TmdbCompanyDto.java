package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A studio or network in TMDB values (step 21): TMDB's company or network id and name. The ids of the ticked ones are
 * what the client sends back as {@code EntryRequest.tmdbStudioIds} / {@code tmdbNetworkIds}; the id is absent for a
 * label of yours typed by hand (only on the {@code current} side of the comparison screen).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbCompanyDto(Integer tmdbId, String name) {
}
