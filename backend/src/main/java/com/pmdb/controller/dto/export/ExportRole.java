package com.pmdb.controller.dto.export;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * A role of an exported entry (file version 2, step 13): {@code person} is the {@code id} of an actor in the file's
 * {@code people}; the character (absent = none), the voice flag, TMDB's billing order, the episode count (series) and
 * the TMDB role key.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExportRole(UUID person, String character, boolean voice, Integer order, Integer episodeCount,
		String tmdbRoleKey) {
}
