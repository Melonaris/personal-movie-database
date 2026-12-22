package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One episode of a tv show (step 35): an item of a season's {@code episodes[]}, or the details' {@code
 * last_episode_to_air} / {@code next_episode_to_air}. {@code airDate} is a day without a time or a zone; null or
 * {@code ""} when TMDB has none.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbEpisode(@JsonProperty("season_number") Integer seasonNumber,
		@JsonProperty("episode_number") Integer episodeNumber, @JsonProperty("air_date") String airDate) {
}
