package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/** One entry of a tv show's {@code seasons[]} (season 0 is "Specials"). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbSeason(@JsonProperty("season_number") Integer seasonNumber,
		@JsonProperty("episode_count") Integer episodeCount, String name, @JsonProperty("air_date") String airDate) {
}
