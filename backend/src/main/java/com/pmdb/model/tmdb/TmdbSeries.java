package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * TMDB v3 {@code GET /tv/{id}}, only the properties the app uses. {@code status} is the airing status ("Returning
 * Series", "Ended", "Canceled", "In Production", "Planned", "Pilot"). {@code adult} and {@code softcore} are TMDB's
 * content flags (absent = not flagged). {@code aggregateCredits} is the cast of all seasons (step 13), appended to the
 * same request; absent = no cast. {@code videos} (step 16) likewise; absent = no videos. {@code createdBy} (step 20) is
 * part of the base response: the creators in TMDB's order; absent = none. {@code productionCompanies} and
 * {@code networks} (step 21) too: the studios and the networks in TMDB's order; absent = none. {@code keywords}
 * (step 34) are appended like the cast (a series' list is {@code keywords.results}); absent = none.
 * {@code lastEpisodeToAir} and {@code nextEpisodeToAir} (step 35) are part of the base response; null = none.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbSeries(Integer id, String name, @JsonProperty("original_name") String originalName,
		@JsonProperty("first_air_date") String firstAirDate, String overview,
		@JsonProperty("poster_path") String posterPath, String status, List<TmdbGenre> genres,
		List<TmdbSeason> seasons, Boolean adult, Boolean softcore,
		@JsonProperty("aggregate_credits") TmdbAggregateCredits aggregateCredits, TmdbVideos videos,
		@JsonProperty("created_by") List<Creator> createdBy,
		@JsonProperty("production_companies") List<TmdbCompany> productionCompanies, List<TmdbCompany> networks,
		TmdbKeywords keywords, @JsonProperty("last_episode_to_air") TmdbEpisode lastEpisodeToAir,
		@JsonProperty("next_episode_to_air") TmdbEpisode nextEpisodeToAir) {

	/** The same series with other seasons (step 35: with their episodes read). */
	public TmdbSeries withSeasons(List<TmdbSeason> seasons) {
		return new TmdbSeries(id, name, originalName, firstAirDate, overview, posterPath, status, genres, seasons, adult,
				softcore, aggregateCredits, videos, createdBy, productionCompanies, networks, keywords, lastEpisodeToAir,
				nextEpisodeToAir);
	}

	/** One of the series' creators (step 20): TMDB's person id and name. */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public record Creator(Integer id, String name) {
	}

}
