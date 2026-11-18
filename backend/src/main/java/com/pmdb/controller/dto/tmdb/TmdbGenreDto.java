package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A genre in TMDB values: its TMDB genre id and name. The id is what the client sends back as
 * {@code EntryRequest.tmdbGenreIds} to apply the genre; it is absent for a genre of yours that has no TMDB id (only on
 * the {@code current} side of the comparison screen).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbGenreDto(Integer tmdbGenreId, String name) {
}
