package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * TMDB v3 {@code GET /tv/{id}}, only the properties the app uses. {@code status} is the airing status ("Returning
 * Series", "Ended", "Canceled", "In Production", "Planned", "Pilot"). {@code adult} and {@code softcore} are TMDB's
 * content flags (absent = not flagged). {@code aggregateCredits} is the cast of all seasons (step 13), appended to the
 * same request; absent = no cast. {@code videos} (step 16) likewise; absent = no videos.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbSeries(Integer id, String name, @JsonProperty("original_name") String originalName,
		@JsonProperty("first_air_date") String firstAirDate, String overview,
		@JsonProperty("poster_path") String posterPath, String status, List<TmdbGenre> genres,
		List<TmdbSeason> seasons, Boolean adult, Boolean softcore,
		@JsonProperty("aggregate_credits") TmdbAggregateCredits aggregateCredits, TmdbVideos videos) {
}
