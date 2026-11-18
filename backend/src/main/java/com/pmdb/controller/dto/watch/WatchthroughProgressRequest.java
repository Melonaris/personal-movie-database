package com.pmdb.controller.dto.watch;

import jakarta.validation.constraints.Min;

/** Where the viewer is now (replaces the progress); both null clears it. */
public record WatchthroughProgressRequest(@Min(value = 0, message = "must be at least 0") Integer currentSeason,
		@Min(value = 1, message = "must be at least 1") Integer currentEpisode) {
}
