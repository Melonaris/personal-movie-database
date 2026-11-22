package com.pmdb.model;

import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A possible duplicate found by the duplicate check: an entry with a similar title, or the same TMDB id
 * ({@code sameTmdbId}). Only entries the session may see are ever found. {@code posterPath} and {@code status} are the
 * entry's own values (status null when it has none), {@code watching} whether it has an IN_PROGRESS watchthrough (the
 * duplicate note's poster and the strong warning's "(year, status)", step 18).
 */
public record SimilarEntry(UUID id, EntryType type, String title, String originalTitle, LocalDate releaseDate,
		String posterPath, EntryStatus status, boolean watching, boolean hidden, boolean sameTmdbId, double score) {

	/** This result with {@code watching} set. */
	public SimilarEntry withWatching(boolean watching) {
		return new SimilarEntry(id, type, title, originalTitle, releaseDate, posterPath, status, watching, hidden,
				sameTmdbId, score);
	}

}
