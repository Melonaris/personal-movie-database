package com.pmdb.model;

import com.pmdb.model.enums.EntryType;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One title TMDB recommends for an entry's TMDB title (step 33, plan.md → Feature 24), with the library entry of the
 * same TMDB id and type the session may see ({@code entryId}, null when there is none).
 */
public record SimilarMedia(int tmdbId, EntryType type, String title, LocalDate releaseDate, String posterPath,
		UUID entryId) {
}
