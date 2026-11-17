package com.pmdb.controller.dto.entry;

import java.util.UUID;

/** Either duplicate-check result shape: {@link SimilarEntryResponse} (normal) or {@link FullSimilarEntryResponse}. */
public sealed interface SimilarEntryView permits SimilarEntryResponse, FullSimilarEntryResponse {

	UUID id();

}
