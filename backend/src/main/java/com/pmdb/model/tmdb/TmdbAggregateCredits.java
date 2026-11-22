package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A tv show's {@code aggregate_credits} (TMDB v3, all seasons, appended to {@code GET /tv/{id}} with
 * {@code append_to_response=aggregate_credits}), only the cast and only what the app reads. One item per person, with
 * one {@code roles} item per TMDB role and its episode count. {@code adult} is TMDB's person flag, read only for the
 * profile photo (decision D3). {@code crew} (step 15): one item per person with one {@code jobs} item per job and its
 * episode count; only the composer candidates are read from it (plan.md → Feature 6).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbAggregateCredits(List<Member> cast, List<CrewMember> crew) {

	/** Credits without crew. */
	public TmdbAggregateCredits(List<Member> cast) {
		this(cast, null);
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Member(Integer id, String name, Integer order, List<Role> roles, Boolean adult,
			@JsonProperty("profile_path") String profilePath) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Role(String character, @JsonProperty("episode_count") Integer episodeCount) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record CrewMember(Integer id, String name, String department, List<Job> jobs) {
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Job(String job, @JsonProperty("episode_count") Integer episodeCount) {
	}

}
