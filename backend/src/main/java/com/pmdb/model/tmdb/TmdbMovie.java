package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * TMDB v3 {@code GET /movie/{id}}, only the properties the app uses. Dates are strings because TMDB sends {@code ""}
 * for an unknown date; {@link com.pmdb.service.TmdbMapper} turns them into values. {@code adult} and
 * {@code softcore} are TMDB's content flags (absent = not flagged). {@code credits} is the cast (step 13), appended
 * to the same request; absent = no cast. {@code videos}
 * (step 16) likewise; absent = no videos. {@code productionCompanies} (step 21) are the studios, part of the base
 * response; absent = none. {@code keywords} (step 34) are appended like the cast; absent = none.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbMovie(Integer id, String title, @JsonProperty("original_title") String originalTitle,
		@JsonProperty("release_date") String releaseDate, String overview, @JsonProperty("poster_path") String posterPath,
		Integer runtime, List<TmdbGenre> genres, Boolean adult, Boolean softcore, TmdbCredits credits,
		TmdbVideos videos, @JsonProperty("production_companies") List<TmdbCompany> productionCompanies,
		TmdbKeywords keywords) {
}
