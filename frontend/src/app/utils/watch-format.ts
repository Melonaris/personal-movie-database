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

type Progress = Pick<Watchthrough, 'currentSeason' | 'currentEpisode' | 'seasonEpisodes' | 'episodesWatched' | 'totalEpisodes'>;

/**
 * Where the viewer is, for the library's rows and cards: "S2E5 of 10" (the season's episode count when there is season
 * data), "S2E5" without; null before the first progress update.
 */
export function episodeText(w: Progress): string | null {
  if (w.currentSeason === undefined || w.currentEpisode === undefined) return null;
  const at = `S${w.currentSeason}E${w.currentEpisode}`;
  return w.seasonEpisodes !== undefined ? `${at} of ${w.seasonEpisodes}` : at;
}

/**
 * The episodes watched of all episodes, for the progress bar: only with season data (a total above 0); before the first
 * progress update none are watched yet.
 */
export function episodeFraction(w: Progress): { value: number; max: number } | null {
  if (w.totalEpisodes === undefined || w.totalEpisodes <= 0) return null;
  return { value: w.episodesWatched ?? 0, max: w.totalEpisodes };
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
