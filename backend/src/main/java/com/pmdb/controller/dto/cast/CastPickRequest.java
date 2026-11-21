package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * One item of {@code EntryRequest.addCast} (step 13, review R60): a role picked from the TMDB cast by its actor's
 * {@code tmdbPersonId} and TMDB's {@code tmdbCharacter} as the preview or the comparison screen showed it (absent =
 * TMDB's role without a character), with the user's character text (trimmed; blank or absent = no character) and voice
 * flag (absent = false). The server takes the actor's name, the billing order and the episode count from TMDB.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CastPickRequest(@NotNull(message = "is required") Integer tmdbPersonId,
		@Size(max = 200, message = "must be at most 200 characters") String tmdbCharacter,
		@Size(max = 200, message = "must be at most 200 characters") String character, Boolean voice) {
}
