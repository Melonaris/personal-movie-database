package com.pmdb.controller.dto.watch;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** Logs (POST) or changes (PUT) a viewing. {@code watchedOn} defaults to today on POST and is required on PUT. */
public record WatchEventRequest(LocalDate watchedOn, @Size(max = 2000, message = "must be at most 2000 characters") String note) {
}
