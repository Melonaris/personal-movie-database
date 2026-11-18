import { Watchthrough } from '../models/watch.model';

/**
 * The progress of a watchthrough as text: "S2E5 of 8 · 13/24 episodes". Parts that the data doesn't allow are left out
 * ("S2E5" without season data, "no progress yet" before the first update).
 */
export function formatProgress(w: Pick<Watchthrough, 'currentSeason' | 'currentEpisode' | 'seasonEpisodes' | 'episodesWatched' | 'totalEpisodes'>): string {
  if (w.currentSeason === undefined || w.currentEpisode === undefined) {
    return w.totalEpisodes !== undefined ? `no progress yet · ${w.totalEpisodes} episodes` : 'no progress yet';
  }
  let text = `S${w.currentSeason}E${w.currentEpisode}`;
  if (w.seasonEpisodes !== undefined) {
    text += ` of ${w.seasonEpisodes}`;
  }
  if (w.episodesWatched !== undefined && w.totalEpisodes !== undefined) {
    text += ` · ${w.episodesWatched}/${w.totalEpisodes} episodes`;
  }
  return text;
}

/** The first problem with a progress input, or null; mirrors the backend's check against the seasons. */
export function progressProblem(
  seasons: { seasonNumber: number; episodeCount: number }[],
  season: number | null,
  episode: number | null,
): string | null {
  if (season === null && episode === null) {
    return null;
  }
  if (season === null || episode === null) {
    return 'Enter both season and episode.';
  }
  if (!Number.isInteger(season) || season < 0 || !Number.isInteger(episode) || episode < 1) {
    return 'Season must be 0 or more and episode 1 or more.';
  }
  if (seasons.length === 0) {
    return null;
  }
  const s = seasons.find((x) => x.seasonNumber === season);
  if (!s) {
    return `Season ${season} doesn't exist.`;
  }
  return episode > s.episodeCount ? `Season ${season} has only ${s.episodeCount} episodes.` : null;
}
