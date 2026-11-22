package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * A movie's {@code credits} (TMDB v3, appended to {@code GET /movie/{id}} with {@code append_to_response=credits}), only
 * the cast and only what the app reads. One item per credit: an actor TMDB lists twice (two credits) is two items,
 * and one credit's {@code character} may name several characters ("A / B"). {@code adult} is TMDB's person flag, read
 * only for the profile photo (decision D3). {@code crew} (step 15): only the composer candidates are read from it
 * (plan.md → Feature 6).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbCredits(List<Credit> cast, List<CrewCredit> crew) {

	/** Credits without crew. */
	public TmdbCredits(List<Credit> cast) {
		this(cast, null);
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Credit(Integer id, String name, String character, Integer order, Boolean adult,
			@JsonProperty("profile_path") String profilePath) {
	}

	/** One crew credit: the person, TMDB's department ("Sound") and job ("Original Music Composer"). */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record CrewCredit(Integer id, String name, String department, String job) {
	}

}
