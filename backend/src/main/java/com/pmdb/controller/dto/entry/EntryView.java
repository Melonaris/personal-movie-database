package com.pmdb.controller.dto.entry;

import java.util.UUID;

/** Either entry response shape: {@link EntryResponse} (normal mode) or {@link FullEntryResponse} (full mode). */
public sealed interface EntryView permits EntryResponse, FullEntryResponse {

	UUID id();

}
