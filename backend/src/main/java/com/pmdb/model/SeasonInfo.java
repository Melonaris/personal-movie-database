package com.pmdb.model;

/** One season of a series with its episode count (a {@code series_season} row, or what TMDB reports). */
public record SeasonInfo(int seasonNumber, int episodeCount) {
}
