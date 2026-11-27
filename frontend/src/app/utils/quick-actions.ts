import { Entry } from '../models/entry.model';
import { Season } from '../models/tmdb.model';
import { PROGRESS_RANGE_PROBLEM, progressMiss } from './watch-format';

/** The library's quick actions (plan.md → Feature 15): what the context menu of an entry offers, and the maths. */
export type QuickActionId =
  | 'watched'
  | 'add-viewing'
  | 'start-watching'
  | 'next-episode'
  | 'next-season'
  | 'update-progress';

export interface QuickAction {
  id: QuickActionId;
  label: string;
  /** A Material Symbols name, or null for none. */
  icon: string | null;
}

/** A place in a series: season and episode number. */
export interface Position {
  season: number;
  episode: number;
}

/** What the menu needs of a series being watched: where the viewer is and the seasons of the series. */
export interface RunningSeries {
  at: Position | null;
  seasons: Season[];
}

const WATCHED: QuickAction = { id: 'watched', label: 'Mark as watched', icon: 'check' };

/**
 * The menu items of an entry, in order. A movie: "Mark as watched" until it was watched, then "Add a viewing". A series
 * on the watchlist: "Mark as watched"; one being watched (`running` is its watchthrough, needed to know the
 * next episode and season): Mark as watched, Next episode, Next season (each only when it exists), Update progress; a
 * watched series: "Start watching".
 */
export function quickActions(entry: Entry, running: RunningSeries | null): QuickAction[] {
  if (entry.type === 'MOVIE') {
    return entry.status === 'WATCHED' ? [{ id: 'add-viewing', label: 'Add a viewing', icon: 'add' }] : [WATCHED];
  }
  if (entry.watchthroughStatus === 'IN_PROGRESS') {
    const actions = [WATCHED];
    if (running && nextEpisode(running.seasons, running.at)) {
      actions.push({ id: 'next-episode', label: 'Next episode', icon: 'play_arrow' });
    }
    if (running && nextSeason(running.seasons, running.at)) {
      actions.push({ id: 'next-season', label: 'Next season', icon: 'fast_forward' });
    }
    actions.push({ id: 'update-progress', label: 'Update progress', icon: 'edit' });
    return actions;
  }
  return entry.status === 'WATCHED'
    ? [{ id: 'start-watching', label: 'Start watching', icon: 'replay' }]
    : [WATCHED];
}

/** What the entry page's primary action does (step 26): each opens its form on the Watching tab. */
export type HeroActionId = Extract<QuickActionId, 'add-viewing' | 'start-watching' | 'update-progress'>;

/**
 * The entry page's primary action (step 26, plan.md → Feature 18 "Hero"), by the states of {@link quickActions}: a
 * movie logs a viewing; a series being watched (a running watchthrough) updates its progress; any other series starts
 * watching. The forms it opens check a progress with `watch-format.progressMiss`.
 */
export function heroAction(entry: Entry): QuickAction & { id: HeroActionId } {
  if (entry.type === 'MOVIE') return { id: 'add-viewing', label: 'Log viewing', icon: 'add' };
  if (entry.watchthroughStatus === 'IN_PROGRESS') {
    return { id: 'update-progress', label: 'Update progress', icon: 'fast_forward' };
  }
  return { id: 'start-watching', label: 'Start watching', icon: 'play_arrow' };
}

/** Seasons with episodes, in order (season 0 holds the specials). */
function played(seasons: Season[]): Season[] {
  return seasons.filter((s) => s.episodeCount > 0).sort((a, b) => a.seasonNumber - b.seasonNumber);
}

/**
 * The episode after `at`: the next one of its season, or episode 1 of the next season at a season's last episode;
 * null at the very end. Before any progress it is the first episode. Without season data the next number (the backend
 * accepts it).
 */
export function nextEpisode(seasons: Season[], at: Position | null): Position | null {
  const list = played(seasons);
  if (list.length === 0) return at ? { season: at.season, episode: at.episode + 1 } : { season: 1, episode: 1 };
  if (!at) return { season: list.find((s) => s.seasonNumber > 0)?.seasonNumber ?? list[0].seasonNumber, episode: 1 };
  const current = list.find((s) => s.seasonNumber === at.season);
  if (current && at.episode < current.episodeCount) return { season: at.season, episode: at.episode + 1 };
  return nextSeason(seasons, at);
}

/** Episode 1 of the season after `at`'s (the ones in between are skipped); null in the last season, or without data. */
export function nextSeason(seasons: Season[], at: Position | null): Position | null {
  if (!at) return null;
  const next = played(seasons).find((s) => s.seasonNumber > at.season);
  return next ? { season: next.seasonNumber, episode: 1 } : null;
}

/** "S2 E5". */
export function positionText(p: Position): string {
  return `S${p.season} E${p.episode}`;
}

/** The seasons a show has, without the specials of season 0. */
export function seasonCount(seasons: Season[]): number {
  return seasons.filter((s) => s.seasonNumber > 0).length;
}

/**
 * The first problem with the season and episode typed into the Update progress dialog, or null: whole numbers (season
 * 0 or more, episode 1 or more), then the same "the episode must exist" check as the entry page's progress input.
 */
export function updateProgressProblem(seasons: Season[], seasonText: string, episodeText: string): string | null {
  const season = whole(seasonText);
  const episode = whole(episodeText);
  if (season === null || episode === null || episode < 1) return PROGRESS_RANGE_PROBLEM;
  const miss = progressMiss(seasons, season, episode);
  if (!miss) return null;
  if (miss.kind === 'season') {
    const n = seasonCount(seasons);
    return `Season ${season} does not exist. This show has ${n} ${n === 1 ? 'season' : 'seasons'}.`;
  }
  const k = miss.episodeCount;
  return `Season ${season} has ${k} ${k === 1 ? 'episode' : 'episodes'}. Enter an episode from 1 to ${k}.`;
}

/** A typed number as a whole number, or null. */
export function whole(text: string): number | null {
  const t = text.trim();
  return /^\d+$/.test(t) ? Number(t) : null;
}
