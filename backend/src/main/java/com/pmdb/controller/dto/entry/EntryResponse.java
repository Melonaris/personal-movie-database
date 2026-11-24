package com.pmdb.controller.dto.entry;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.controller.dto.label.LabelResponse;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import com.pmdb.model.enums.SeriesStatus;
import com.pmdb.model.enums.WatchthroughStatus;
import com.pmdb.model.field.FieldState;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An entry in normal mode. <b>Has no {@code hidden} property at all</b> (not a null one), and its labels are the
 * visible ones only, so nothing in a normal-mode response can hint that hidden data exists.
 * <p>
 * Typed values are absent when empty; {@code fieldStates} says why: KNOWN / UNKNOWN / MISSING for every field that
 * applies to the entry's type (keys are field keys: {@code tag}, {@code genre}, {@code studio} and {@code network} for
 * {@code tags} / {@code genres} / {@code studios} / {@code networks}; step 21: {@code networks} is empty for a movie),
 * including the read-only computed ones. {@code directors} / {@code creators} (step 20) are the names in order, absent
 * when empty. {@code deletedAt} is only set for entries in the trash.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EntryResponse(UUID id, EntryType type, EntryStatus status, String title, String originalTitle,
		LocalDate releaseDate, String description, String posterPath, Integer tmdbId, Integer runtimeMinutes,
		SeriesStatus seriesStatus, Integer rating, String trailer, String composer,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> directors,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> creators, List<LabelResponse> tags, List<LabelResponse> genres,
		List<LabelResponse> studios, List<LabelResponse> networks, LocalDate lastWatched,
		Integer seasonCount, Integer totalEpisodes, WatchthroughStatus watchthroughStatus,
		Map<String, FieldState> fieldStates, Instant createdAt, Instant updatedAt, Instant deletedAt)
		implements EntryView {
}
