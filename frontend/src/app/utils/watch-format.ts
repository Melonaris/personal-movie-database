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

/** The range problem of a progress input (season 0 holds the specials). */
export const PROGRESS_RANGE_PROBLEM = 'Season must be 0 or more and episode 1 or more.';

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
    return PROGRESS_RANGE_PROBLEM;
  }
  const miss = progressMiss(seasons, season, episode);
  if (miss?.kind === 'season') {
    return `Season ${season} doesn't exist.`;
  }
  return miss ? `Season ${season} has only ${miss.episodeCount} episodes.` : null;
}

/**
 * Where a position (whole numbers, season 0 or more, episode 1 or more) does not exist in the known seasons: no such
 * season, or an episode past the season's last one; null when it exists or no seasons are known. The one "an episode
 * must exist" check, shared by the entry page's progress input and the library's Update progress dialog (they word
 * the problem differently).
 */
export function progressMiss(
  seasons: { seasonNumber: number; episodeCount: number }[],
  season: number,
  episode: number,
): { kind: 'season' } | { kind: 'episode'; episodeCount: number } | null {
  if (seasons.length === 0) {
    return null;
  }
  const s = seasons.find((x) => x.seasonNumber === season);
  if (!s) {
    return { kind: 'season' };
  }
  return episode > s.episodeCount ? { kind: 'episode', episodeCount: s.episodeCount } : null;
}

/** Where a new watchthrough starts (decision U7: the add flow's Watching, S1E1 unless overwritten). */
export interface StartProgress {
  currentSeason: number;
  currentEpisode: number;
}

/** The season and episode a Watching entry starts at by default. */
export const START_TEXT = { season: '1', episode: '1' } as const;

/**
 * The start progress typed in the add flow's Season and Episode inputs (decision U7), or the first problem with it:
 * checked exactly like the watchthrough panel's progress (review R96): whole numbers, season 0 or more (0 = the
 * specials), episode 1 or more, then against the known seasons (none known: only the numbers). The backend checks the
 * same on the start call.
 */
export function startProgressOf(
  seasons: { seasonNumber: number; episodeCount: number }[],
  seasonText: string,
  episodeText: string,
): { progress: StartProgress } | { problem: string } {
  const season = wholeNumber(seasonText);
  const episode = wholeNumber(episodeText);
  if (season === null || episode === null) {
    return { problem: PROGRESS_RANGE_PROBLEM };
  }
  const problem = progressProblem(seasons, season, episode);
  return problem ? { problem } : { progress: { currentSeason: season, currentEpisode: episode } };
}

function wholeNumber(text: string): number | null {
  const trimmed = text.trim();
  return /^\d+$/.test(trimmed) ? Number(trimmed) : null;
}

/**
 * The note the entry page shows when the add flow created the entry but could not start its watchthrough (decision
 * U7): the entry stays on the watchlist, nothing is deleted or retried. `where` ends it (the add wizard's lists of
 * several new entries, step 28.10: "Start it on its page.").
 */
export function startFailedNote(cause: string, where = 'Start it below.'): string {
  return `Added to your watchlist, but the watchthrough could not be started (${cause.replace(/\.\s*$/, '')}). ${where}`;
}

/** The navigation state key that carries `startFailedNote` to the entry page (`router.navigate(..., {state})`). */
export const START_NOTE_STATE = 'startNote';
