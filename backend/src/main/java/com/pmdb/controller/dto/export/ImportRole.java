package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A role of an imported entry (file version 2, step 13), the shape {@link ExportRole} writes; {@code person} names an
 * actor of the file by its {@code id}. Checked by the import service, keyed by position
 * ({@code entries[3].cast[0].person}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ImportRole(String person, String character, Boolean voice, Integer order, Integer episodeCount,
		String tmdbRoleKey) {
}
