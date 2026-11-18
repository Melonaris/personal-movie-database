package com.pmdb.model;

import com.pmdb.model.entity.Watchthrough;

/**
 * A watchthrough with its progress in episodes, for "S2E5 of 8 · 13/24 episodes". The numbers are null when they
 * can't be known: there is no season data, or no progress yet.
 *
 * @param watchthrough the entity (read its column values only)
 * @param seasonEpisodes episodes in the current season
 * @param episodesWatched episodes up to and including the current one (all earlier seasons count in full)
 * @param totalEpisodes episodes of the whole series
 */
public record WatchthroughInfo(Watchthrough watchthrough, Integer seasonEpisodes, Integer episodesWatched,
		Integer totalEpisodes) {
}
