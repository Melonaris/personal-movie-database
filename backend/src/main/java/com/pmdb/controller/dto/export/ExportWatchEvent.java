package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;

/** One viewing of a movie. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportWatchEvent(LocalDate watchedOn, String note) {
}
