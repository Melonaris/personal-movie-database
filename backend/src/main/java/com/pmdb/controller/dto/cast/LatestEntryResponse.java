package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import java.util.UUID;

/** An actor's newest entry on the Actors page (step 22): "Latest: <title> (<year>)"; no release date when unknown. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LatestEntryResponse(UUID id, String title, LocalDate releaseDate) {
}
