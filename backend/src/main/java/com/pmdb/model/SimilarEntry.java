package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A possible duplicate found by the duplicate check: an entry with a similar title, or the same TMDB id
 * ({@code sameTmdbId}). Only entries the session may see are ever found.
 */
public record SimilarEntry(UUID id, EntryType type, String title, String originalTitle, LocalDate releaseDate,
		boolean hidden, boolean sameTmdbId, double score) {
}
