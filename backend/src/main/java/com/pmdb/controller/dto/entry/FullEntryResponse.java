package com.pmdb.controller.dto.entry;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.controller.dto.label.FullLabelResponse;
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

/** An entry in full mode: like {@link EntryResponse} plus {@code hidden}, with all labels and their hidden flags. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullEntryResponse(UUID id, EntryType type, EntryStatus status, String title, boolean hidden,
		String originalTitle, LocalDate releaseDate, String description, String posterPath, Integer tmdbId,
		Integer runtimeMinutes, SeriesStatus seriesStatus, String trailer, String composer,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> directors,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> creators, List<FullLabelResponse> tags,
		List<FullLabelResponse> genres, List<FullLabelResponse> studios, List<FullLabelResponse> networks,
		LocalDate lastWatched, Integer seasonCount, Integer totalEpisodes,
		WatchthroughStatus watchthroughStatus, Double score, Integer certainty, ScoreRangeResponse scoreRange,
		Boolean unranked, Map<String, FieldState> fieldStates, Instant createdAt, Instant updatedAt,
		Instant deletedAt) implements EntryView {
}
