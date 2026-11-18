package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** One viewing of an import file. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportWatchEvent(LocalDate watchedOn,
		@Size(max = 2000, message = "must be at most 2000 characters") String note) {
}
