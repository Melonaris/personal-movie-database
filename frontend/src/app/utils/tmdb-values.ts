import { HttpErrorResponse } from '@angular/common/http';
import { FieldValue } from '../models/field.model';
import { EntryRequest } from '../models/entry.model';
import { Season, TmdbGenre, TmdbValues } from '../models/tmdb.model';
import { known } from './field-values';

/** TMDB's image CDN; `posterPath` values are paths on it. */
export const TMDB_IMAGE_BASE = 'https://image.tmdb.org/t/p/';

/** The attribution TMDB's terms ask for, shown wherever TMDB data appears. */
export const TMDB_ATTRIBUTION = 'This product uses the TMDB API but is not endorsed or certified by TMDB.';

/** The poster image URL for a TMDB poster path, or null. Sizes: w92, w154, w185, w342, w500, original. */
export function posterUrl(path: string | null | undefined, size = 'w185'): string | null {
  return path ? `${TMDB_IMAGE_BASE}${size}${path}` : null;
}

/**
 * Field key → property of {@link TmdbValues}; fields not listed here are never provided by TMDB.
 * Keep in step with the backend's field table `TmdbService.FIELDS` (plus `tmdbId`, which the diff never lists).
 */
const TMDB_PROPERTY: Record<string, keyof TmdbValues> = {
  title: 'title',
  originalTitle: 'originalTitle',
  releaseDate: 'releaseDate',
  description: 'description',
  posterPath: 'posterPath',
  tmdbId: 'tmdbId',
  runtimeMinutes: 'runtimeMinutes',
  seriesStatus: 'seriesStatus',
  genre: 'genres',
  composer: 'composers',
  director: 'directors',
  creator: 'creators',
  studio: 'studios',
  network: 'networks',
  trailer: 'trailer',
};

/** TMDB's value of a field as a KNOWN form value, or undefined when TMDB doesn't provide it. */
export function tmdbValueOf(values: TmdbValues | null | undefined, key: string): FieldValue | undefined {
  const property = TMDB_PROPERTY[key];
  if (!values || !property) {
    return undefined;
  }
  // genres as their names; the composer (step 15) as the first candidate's name (the preview's default choice);
  // directors and creators (step 20) and studios and networks (step 21) as all candidates' names (the Check and
  // comparison rows tick some of them)
  const v =
    property === 'genres'
      ? values.genres?.map((g) => g.name)
      : property === 'composers'
        ? values.composers?.[0]?.name
        : property === 'directors' || property === 'creators'
          ? values[property]?.map((f) => f.name)
          : property === 'studios' || property === 'networks'
            ? values[property]?.map((c) => c.name)
            : values[property];
  if (v === undefined || v === null || v === '' || (Array.isArray(v) && v.length === 0)) {
    return undefined;
  }
  return known(Array.isArray(v) ? [...v] : v);
}

/**
 * Sends TMDB's genres by their TMDB id: genre names in `request.genres` that are one of `tmdbGenres` (ignoring case)
 * move to `request.tmdbGenreIds`, the rest stay names. `tmdbGenreIds` is always set (possibly empty), so the backend
 * knows the genres come from this TMDB title. Returns the request.
 */
export function withTmdbGenreIds(request: EntryRequest, tmdbGenres: TmdbGenre[] | null | undefined): EntryRequest {
  const byName = new Map<string, number>();
  for (const g of tmdbGenres ?? []) {
    if (g.tmdbGenreId !== undefined) {
      byName.set(g.name.toLowerCase(), g.tmdbGenreId);
    }
  }
  const ids: number[] = [];
  const names: string[] = [];
  for (const name of request.genres ?? []) {
    const id = byName.get(name.toLowerCase());
    if (id === undefined) {
      names.push(name);
    } else if (!ids.includes(id)) {
      ids.push(id);
    }
  }
  if (request.genres !== undefined) {
    if (names.length) {
      request.genres = names;
    } else {
      delete request.genres;
    }
  }
  request.tmdbGenreIds = ids;
  return request;
}

/** "5 seasons · 62 episodes", or "no seasons". */
export function seasonsSummary(seasons: Season[] | null | undefined): string {
  if (!seasons?.length) {
    return 'no seasons';
  }
  const episodes = seasons.reduce((sum, s) => sum + s.episodeCount, 0);
  return `${seasons.length} ${seasons.length === 1 ? 'season' : 'seasons'} · ${episodes} ${episodes === 1 ? 'episode' : 'episodes'}`;
}

/** The message to show when a TMDB call failed: the backend's `errors.tmdb` (e.g. "not configured"), or a fallback. */
export function tmdbErrorOf(err: unknown): string {
  if (err instanceof HttpErrorResponse) {
    const message = err.error?.errors?.tmdb ?? err.error?.errors?.tmdbId;
    if (typeof message === 'string') {
      return message;
    }
    if (err.status === 404) {
      return 'TMDB does not know this title.';
    }
  }
  return 'TMDB is not available right now.';
}
