package com.pmdb.controller.dto.ranking;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.EntryType;
import java.util.UUID;

/**
 * One entry of a round: only what is needed to judge it (spec 16.2: title and poster; type and year tell remakes
 * apart). No score, certainty, rating or round count, which would bias the judgement and tell normal mode about rounds
 * it didn't see (spec 15.3). The same shape in both modes (no {@code hidden} property). {@code year} and
 * {@code posterPath} are absent when the entry has none.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RoundEntryResponse(UUID id, EntryType type, String title, Integer year, String posterPath) {
}
