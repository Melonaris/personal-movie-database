package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pmdb.model.enums.WatchthroughStatus;
import java.time.LocalDate;

/** One watchthrough of an import file. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportWatchthrough(LocalDate startedOn, LocalDate finishedOn, WatchthroughStatus status,
		Integer currentSeason, Integer currentEpisode) {
}
