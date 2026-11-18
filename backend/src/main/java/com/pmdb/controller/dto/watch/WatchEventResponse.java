package com.pmdb.controller.dto.watch;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One viewing of a movie. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WatchEventResponse(UUID id, LocalDate watchedOn, String note, Instant createdAt) {
}
