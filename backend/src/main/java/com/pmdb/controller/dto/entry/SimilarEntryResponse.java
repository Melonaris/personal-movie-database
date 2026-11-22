package com.pmdb.controller.dto.entry;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pmdb.model.enums.EntryStatus;
import com.pmdb.model.enums.EntryType;
import java.util.UUID;

/**
 * A possible duplicate (normal mode; no {@code hidden} property at all). {@code sameTmdbId}: it has the TMDB id that is
 * being added (the stronger warning); otherwise its title is similar. {@code posterPath} and {@code status} are absent
 * when the entry has none; {@code watching}: it has an IN_PROGRESS watchthrough.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record SimilarEntryResponse(UUID id, EntryType type, String title, String originalTitle, Integer year,
		String posterPath, EntryStatus status, boolean watching,
		boolean sameTmdbId) implements SimilarEntryView {
}
