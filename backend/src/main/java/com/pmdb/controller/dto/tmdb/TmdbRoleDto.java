package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/**
 * One TMDB role to pick (step 13): the character without "(voice)" (absent = none; sent back as
 * {@code EntryRequest.addCast[i].tmdbCharacter} with the actor's {@code tmdbPersonId}, review R60), the voice
 * suggestion and, for series, the episode count. {@code attachedRoleIds} (only on the comparison screen, absent when
 * none): the ids of the entry's roles the session may see that are this TMDB role (same actor, same character ignoring
 * case and extra spaces); the screen shows the role ticked, and unticking sends these ids as
 * {@code EntryRequest.removeCast}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbRoleDto(String character, boolean voice, Integer episodeCount,
		@JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> attachedRoleIds) {
}
