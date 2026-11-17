package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;

/** One TMDB search result. */
public record TmdbSearchHit(int tmdbId, EntryType type, String title, String originalTitle, LocalDate releaseDate,
		String overview, String posterPath) {
}
