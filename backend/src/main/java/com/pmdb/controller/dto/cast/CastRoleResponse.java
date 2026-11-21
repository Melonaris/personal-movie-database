package com.pmdb.controller.dto.cast;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * One role of an entry ({@code GET /api/entries/{id}/cast}, step 13): the actor in the session's shape
 * ({@link PersonView}), the character (absent = none), whether it is a voice role, TMDB's billing order and (series)
 * episode count. The role itself has no mode-dependent property.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CastRoleResponse(UUID id, PersonView person, String character, boolean voice, Integer order,
		Integer episodeCount) {
}
