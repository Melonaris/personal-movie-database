package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One TMDB role to pick (step 13): its key (sent back in {@code EntryRequest.addCast}), the character without
 * "(voice)" (absent = none), the voice suggestion and, for series, the episode count.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbRoleDto(String tmdbRoleKey, String character, boolean voice, Integer episodeCount) {
}
