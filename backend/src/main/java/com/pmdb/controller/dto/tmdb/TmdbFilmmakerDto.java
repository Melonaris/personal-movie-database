package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A director or creator in TMDB values (step 20): TMDB's person id and name. The ids of the ticked ones are what the
 * client sends back as {@code EntryRequest.tmdbDirectorIds} / {@code tmdbCreatorIds}; the id is absent for a name of
 * yours typed by hand (only on the {@code current} side of the comparison screen).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbFilmmakerDto(Integer tmdbPersonId, String name) {
}
