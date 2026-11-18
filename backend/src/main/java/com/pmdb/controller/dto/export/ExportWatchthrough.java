package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.WatchthroughStatus;
import java.time.LocalDate;

/** One pass through a series. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportWatchthrough(LocalDate startedOn, LocalDate finishedOn, WatchthroughStatus status,
		Integer currentSeason, Integer currentEpisode) {
}
