package com.pmdb.controller.dto.entry;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * One season of a series with its episode count: in {@code EntryRequest.seasons} (create, and taking TMDB's seasons
 * over) and in TMDB responses.
 */
public record SeasonDto(@NotNull(message = "is required") @Min(value = 0, message = "must be at least 0") Integer seasonNumber,
		@NotNull(message = "is required") @Min(value = 0, message = "must be at least 0") Integer episodeCount) {
}
