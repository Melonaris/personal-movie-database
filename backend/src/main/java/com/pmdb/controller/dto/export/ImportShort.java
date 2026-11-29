package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A short of an import file (step 30, file version 10): {@code video} is checked by the import service with the shorts
 * rule (a stored key or an accepted link); {@code title} is kept as the file has it (cleaned and cut like a read
 * title, never asked from YouTube).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportShort(String video, String title) {
}
