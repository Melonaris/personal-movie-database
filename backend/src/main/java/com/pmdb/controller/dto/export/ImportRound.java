package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;

/**
 * A ranking round of an import file (step 23.6, file version 7), the shape {@link ExportRound} writes. {@code id} is
 * any text, unique among the file's rounds (the import stores the round under a new id); {@code entry} is the
 * {@code id} of an entry of the file. The rules are checked by the import service, keyed by position
 * ({@code rounds[2].places[0].entry}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportRound(String id, Instant submittedAt,
		List<@NotNull(message = "must not be null") Place> places) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Place(String entry, Integer place) {
	}

}
