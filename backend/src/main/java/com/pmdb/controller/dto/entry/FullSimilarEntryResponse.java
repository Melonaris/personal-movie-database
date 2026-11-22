package com.pmdb.controller.dto.entry;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import java.util.UUID;

/** A possible duplicate in full mode: {@link SimilarEntryResponse} plus {@code hidden}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FullSimilarEntryResponse(UUID id, EntryType type, String title, String originalTitle, Integer year,
		String posterPath, EntryStatus status, boolean watching,
		boolean sameTmdbId, boolean hidden) implements SimilarEntryView {
}
