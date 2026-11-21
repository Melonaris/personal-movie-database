package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A tv show's {@code aggregate_credits} (TMDB v3, all seasons, appended to {@code GET /tv/{id}} with
 * {@code append_to_response=aggregate_credits}), only the cast and only what the app reads. One item per person, with
 * one {@code roles} item per TMDB role and its episode count. {@code adult} is TMDB's person flag, read only for the
 * profile photo (decision D3).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbAggregateCredits(List<Member> cast) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Member(Integer id, String name, Integer order, List<Role> roles, Boolean adult,
			@JsonProperty("profile_path") String profilePath) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Role(@JsonProperty("credit_id") String creditId, String character,
			@JsonProperty("episode_count") Integer episodeCount) {
	}

}
