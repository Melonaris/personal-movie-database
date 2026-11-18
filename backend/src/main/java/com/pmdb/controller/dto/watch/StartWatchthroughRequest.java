package com.pmdb.controller.dto.watch;

import jakarta.validation.constraints.Min;
import java.time.LocalDate;

/** Starts a watchthrough; {@code startedOn} defaults to today, the progress is optional (season and episode go together). */
public record StartWatchthroughRequest(LocalDate startedOn, @Min(value = 0, message = "must be at least 0") Integer currentSeason,
		@Min(value = 1, message = "must be at least 1") Integer currentEpisode) {
}
