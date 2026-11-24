import { EntryRequest } from '../models/entry.model';
import { TmdbFilmmaker, TmdbValues } from '../models/tmdb.model';

/**
 * The ticks of TMDB's directors or creators (step 20, plan.md → Feature 11), shared by the Check step and the
 * comparison screen: which candidates start ticked, which are ticked now (in TMDB's order) and how they go into the
 * request. Pure functions; the components keep the ticked TMDB person ids per field key.
 */

/** The two REFERENCE_LIST fields. */
export type FilmmakerKey = 'director' | 'creator';

export function isFilmmakerKey(key: string): key is FilmmakerKey {
  return key === 'director' || key === 'creator';
}

/** TMDB's directors (movies) or creators (series) for the field, in TMDB's order. */
export function candidatesOf(values: TmdbValues | null | undefined, key: string): TmdbFilmmaker[] {
  return (key === 'director' ? values?.directors : key === 'creator' ? values?.creators : undefined) ?? [];
}

/** At most the first two candidates are ticked by default (the user's choice, 2026-11-23). */
export function firstTwo(candidates: TmdbFilmmaker[] | undefined): number[] {
  return idsOf((candidates ?? []).filter(hasId).slice(0, 2));
}

/**
 * The comparison screen's start: the candidates the entry already names (by TMDB person id, else by name ignoring case,
 * like the backend's comparison), else the first two.
 */
export function alreadyNamed(candidates: TmdbFilmmaker[] | undefined, mine: TmdbFilmmaker[] | undefined): number[] {
  const list = (candidates ?? []).filter(hasId);
  const named = list.filter((c) =>
    (mine ?? []).some((m) =>
      m.tmdbPersonId !== undefined ? m.tmdbPersonId === c.tmdbPersonId : m.name.toLowerCase() === c.name.toLowerCase(),
    ),
  );
  return named.length ? idsOf(named) : firstTwo(list);
}

/** The ticked candidates, in TMDB's order (whatever order they were ticked in). */
export function tickedOf(candidates: TmdbFilmmaker[], ticked: readonly number[]): TmdbFilmmaker[] {
  return candidates.filter((c) => c.tmdbPersonId !== undefined && ticked.includes(c.tmdbPersonId));
}

export function isTicked(candidate: TmdbFilmmaker, ticked: readonly number[]): boolean {
  return candidate.tmdbPersonId !== undefined && ticked.includes(candidate.tmdbPersonId);
}

/** The ticked ids after ticking or unticking one candidate (a candidate without id changes nothing). */
export function toggled(ticked: readonly number[], candidate: TmdbFilmmaker, checked: boolean): number[] {
  const id = candidate.tmdbPersonId;
  if (id === undefined) {
    return [...ticked];
  }
  const rest = ticked.filter((x) => x !== id);
  return checked ? [...rest, id] : rest;
}

/**
 * Sends the field by TMDB person ids: the names property (`directors` / `creators`) is removed, and the ids of the
 * ticked candidates (in TMDB's order) go into `tmdbDirectorIds` / `tmdbCreatorIds`; none ticked sends nothing.
 */
export function sendTicked(request: EntryRequest, key: FilmmakerKey, ticked: TmdbFilmmaker[]): EntryRequest {
  delete request[key === 'director' ? 'directors' : 'creators'];
  const ids = idsOf(ticked);
  if (ids.length) {
    request[key === 'director' ? 'tmdbDirectorIds' : 'tmdbCreatorIds'] = ids;
  }
  return request;
}

/** Whether a checkbox's change event left it ticked. */
export function checkedOf(event: Event): boolean {
  return (event.target as HTMLInputElement).checked;
}

function hasId(c: TmdbFilmmaker): boolean {
  return c.tmdbPersonId !== undefined;
}

function idsOf(list: TmdbFilmmaker[]): number[] {
  return list.map((c) => c.tmdbPersonId!).filter((id) => id !== undefined);
}
