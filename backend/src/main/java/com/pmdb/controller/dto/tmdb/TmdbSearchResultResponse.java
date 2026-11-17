package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;

/** One TMDB search result ({@code GET /api/tmdb/search}). {@code posterPath} is a path on TMDB's image CDN. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbSearchResultResponse(int tmdbId, EntryType type, String title, String originalTitle,
		LocalDate releaseDate, Integer year, String overview, String posterPath) {
}
