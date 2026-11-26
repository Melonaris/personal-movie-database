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
 * <p>
 * The entry ranking (step 23.5, plan.md → Feature 14 "Display"): {@code score} (0 to 10, not rounded), {@code certainty}
 * (percent) and {@code scoreRange} for a ranked eligible entry, computed against the ranked eligible entries the session
 * can see; {@code unranked: true} for an eligible entry with 0 rounds; none of the four for an entry without watch
 * history or in the trash. No rating, RD or round count, ever.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EntryResponse(UUID id, EntryType type, EntryStatus status, String title, String originalTitle,
		LocalDate releaseDate, String description, String posterPath, Integer tmdbId, Integer runtimeMinutes,
		SeriesStatus seriesStatus, String trailer, String composer,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> directors,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> creators, List<LabelResponse> tags, List<LabelResponse> genres,
		List<LabelResponse> studios, List<LabelResponse> networks, LocalDate lastWatched,
		Integer seasonCount, Integer totalEpisodes, WatchthroughStatus watchthroughStatus, Double score,
		Integer certainty, ScoreRangeResponse scoreRange, Boolean unranked, Map<String, FieldState> fieldStates,
		Instant createdAt, Instant updatedAt, Instant deletedAt)
		implements EntryView {
}
