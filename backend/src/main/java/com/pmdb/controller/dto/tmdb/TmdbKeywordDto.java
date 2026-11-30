package com.pmdb.controller.dto.tmdb;

/**
 * A TMDB keyword (step 34, plan.md → Feature 25): TMDB's keyword id and name. The client sends the names of the ticked
 * ones as {@code EntryRequest.addTags}; the id only identifies the chip.
 */
public record TmdbKeywordDto(int tmdbId, String name) {
}
