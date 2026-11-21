package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A movie's {@code credits} (TMDB v3, appended to {@code GET /movie/{id}} with {@code append_to_response=credits}), only
 * the cast and only what the app reads. One item per credit: an actor TMDB lists twice (two credits) is two items,
 * and one credit's {@code character} may name several characters ("A / B"). {@code adult} is TMDB's person flag, read
 * only for the profile photo (decision D3).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbCredits(List<Credit> cast) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Credit(Integer id, String name, String character, Integer order,
			@JsonProperty("credit_id") String creditId, Boolean adult, @JsonProperty("profile_path") String profilePath) {
	}

}
