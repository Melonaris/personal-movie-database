import { EntryRequest } from '../models/entry.model';
import { TmdbCompany, TmdbValues } from '../models/tmdb.model';

/**
 * The ticks of TMDB's studios or networks (step 21, plan.md → Feature 12 "Screens"), shared by the Check step and the
 * comparison screen, like `filmmaker-ticks` for directors and creators: which candidates start ticked (only the first;
 * on the comparison screen the ones the entry already has), which are ticked now (in TMDB's order) and how they go
 * into the request. Pure functions; the components keep the ticked TMDB ids per field key.
 */

/** The two label fields TMDB offers candidates for. */
export type CompanyKey = 'studio' | 'network';

export function isCompanyKey(key: string): key is CompanyKey {
  return key === 'studio' || key === 'network';
}

/** TMDB's studios or (series) networks for the field, in TMDB's order. */
export function companiesOf(values: TmdbValues | null | undefined, key: string): TmdbCompany[] {
  return (key === 'studio' ? values?.studios : key === 'network' ? values?.networks : undefined) ?? [];
}

/** Only the first candidate is ticked by default (the user's choice, 2026-11-24). */
export function firstOnly(candidates: TmdbCompany[] | undefined): number[] {
  return idsOf((candidates ?? []).filter(hasId).slice(0, 1));
}

/**
 * The comparison screen's start: the candidates the entry already has (by TMDB id, else by name ignoring case, like
 * the backend's comparison), else the first.
 */
export function alreadyCarried(candidates: TmdbCompany[] | undefined, mine: TmdbCompany[] | undefined): number[] {
  const list = (candidates ?? []).filter(hasId);
  const carried = list.filter((c) =>
    (mine ?? []).some((m) =>
      m.tmdbId !== undefined ? m.tmdbId === c.tmdbId : m.name.toLowerCase() === c.name.toLowerCase(),
    ),
  );
  return carried.length ? idsOf(carried) : firstOnly(list);
}

/** The ticked candidates, in TMDB's order (whatever order they were ticked in). */
export function tickedCompanies(candidates: TmdbCompany[], ticked: readonly number[]): TmdbCompany[] {
  return candidates.filter((c) => c.tmdbId !== undefined && ticked.includes(c.tmdbId));
}

export function isCompanyTicked(candidate: TmdbCompany, ticked: readonly number[]): boolean {
  return candidate.tmdbId !== undefined && ticked.includes(candidate.tmdbId);
}

/** The ticked ids after ticking or unticking one candidate (a candidate without id changes nothing). */
export function companyToggled(ticked: readonly number[], candidate: TmdbCompany, checked: boolean): number[] {
  const id = candidate.tmdbId;
  if (id === undefined) {
    return [...ticked];
  }
  const rest = ticked.filter((x) => x !== id);
  return checked ? [...rest, id] : rest;
}

/**
 * Sends the field by TMDB ids: the names property (`studios` / `networks`) is removed, and the ids of the ticked
 * candidates (in TMDB's order) go into `tmdbStudioIds` / `tmdbNetworkIds`; none ticked sends nothing (the Check step:
 * the field stays empty).
 */
export function sendCompanies(request: EntryRequest, key: CompanyKey, ticked: TmdbCompany[]): EntryRequest {
  delete request[key === 'studio' ? 'studios' : 'networks'];
  const ids = idsOf(ticked);
  if (ids.length) {
    request[key === 'studio' ? 'tmdbStudioIds' : 'tmdbNetworkIds'] = ids;
  }
  return request;
}

function hasId(c: TmdbCompany): boolean {
  return c.tmdbId !== undefined;
}

function idsOf(list: TmdbCompany[]): number[] {
  return list.map((c) => c.tmdbId!).filter((id) => id !== undefined);
}
