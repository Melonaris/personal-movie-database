package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One title TMDB recommends for an entry ({@code GET /api/entries/{id}/similar-media}, step 33). {@code entryId} is the
 * library entry with the same TMDB id and type the session may see, absent when there is none (in normal mode also when
 * the only one is hidden). {@code posterPath} is a path on TMDB's image CDN.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SimilarMediaResponse(int tmdbId, EntryType type, String title, LocalDate releaseDate, Integer year,
		String posterPath, UUID entryId) {
}
