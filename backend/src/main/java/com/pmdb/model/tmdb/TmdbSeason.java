package com.pmdb.model.tmdb;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * One entry of a tv show's {@code seasons[]} (season 0 is "Specials"). {@code episodeCount} includes announced
 * episodes. {@code episodes} (step 35) is not part of the details: {@code TmdbClient} fills it from the appended
 * {@code season/<n>} (which this record reads too) when the details alone don't prove that everything is released;
 * null = not read.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TmdbSeason(@JsonProperty("season_number") Integer seasonNumber,
		@JsonProperty("episode_count") Integer episodeCount, String name, @JsonProperty("air_date") String airDate,
		List<TmdbEpisode> episodes) {

	public TmdbSeason withEpisodes(List<TmdbEpisode> episodes) {
		return new TmdbSeason(seasonNumber, episodeCount, name, airDate, episodes);
	}

	/** A numbered season TMDB lists episodes for (not the specials, not a season announced without episodes). */
	public boolean hasEpisodes() {
		return seasonNumber != null && seasonNumber > 0 && episodeCount != null && episodeCount > 0;
	}

}
