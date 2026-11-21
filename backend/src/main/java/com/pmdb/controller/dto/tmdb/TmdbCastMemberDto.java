package com.pmdb.controller.dto.tmdb;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * One actor of TMDB's cast in the preview and the comparison screen (step 13): TMDB's person id and name, the billing
 * order (absent when TMDB has none) and the roles to pick from. In normal mode a hidden actor is never listed.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record TmdbCastMemberDto(int tmdbPersonId, String name, Integer order, List<TmdbRoleDto> roles) {
}
