package com.pmdb.controller.dto.watch;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.WatchthroughStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One watchthrough. The episode numbers are absent without season data or progress: {@code seasonEpisodes} is the
 * episode count of the current season, {@code episodesWatched} counts up to the current episode, {@code totalEpisodes}
 * is the whole series ("S2E5 of 8 · 13/24 episodes").
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WatchthroughResponse(UUID id, WatchthroughStatus status, LocalDate startedOn, LocalDate finishedOn,
		Integer currentSeason, Integer currentEpisode, Integer seasonEpisodes, Integer episodesWatched,
		Integer totalEpisodes, Instant createdAt) {
}
