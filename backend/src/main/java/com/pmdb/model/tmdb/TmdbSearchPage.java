package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * TMDB v3 {@code GET /search/movie} and {@code GET /search/tv}. Movies have {@code title} / {@code original_title} /
 * {@code release_date}, tv shows {@code name} / {@code original_name} / {@code first_air_date}; one record reads both.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbSearchPage(Integer page, List<Result> results, @JsonProperty("total_results") Integer totalResults) {

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Result(Integer id, String title, @JsonProperty("original_title") String originalTitle,
			@JsonProperty("release_date") String releaseDate, String name,
			@JsonProperty("original_name") String originalName, @JsonProperty("first_air_date") String firstAirDate,
			String overview, @JsonProperty("poster_path") String posterPath) {
	}

}
