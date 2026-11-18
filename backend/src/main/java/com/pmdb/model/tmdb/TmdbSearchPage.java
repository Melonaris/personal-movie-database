package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * TMDB v3 {@code GET /search/movie} and {@code GET /search/tv}. Movies have {@code title} / {@code original_title} /
 * {@code release_date}, tv shows {@code name} / {@code original_name} / {@code first_air_date}; one record reads both.
 * {@code adult} is TMDB's adult flag (absent = not flagged).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbSearchPage(Integer page, List<Result> results, @JsonProperty("total_results") Integer totalResults) {

	/** The same page without the results TMDB flags {@code adult}. */
	public TmdbSearchPage withoutAdult() {
		return results == null ? this
				: new TmdbSearchPage(page, results.stream().filter(r -> !Boolean.TRUE.equals(r.adult())).toList(),
						totalResults);
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Result(Integer id, String title, @JsonProperty("original_title") String originalTitle,
			@JsonProperty("release_date") String releaseDate, String name,
			@JsonProperty("original_name") String originalName, @JsonProperty("first_air_date") String firstAirDate,
			String overview, @JsonProperty("poster_path") String posterPath, Boolean adult) {
	}

}
