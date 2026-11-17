import { HttpErrorResponse } from '@angular/common/http';
import { FieldValue } from '../models/field.model';
import { Season, TmdbValues } from '../models/tmdb.model';
import { known } from './field-values';

/** TMDB's image CDN; `posterPath` values are paths on it. */
export const TMDB_IMAGE_BASE = 'https://image.tmdb.org/t/p/';

/** The attribution TMDB's terms ask for, shown wherever TMDB data appears. */
export const TMDB_ATTRIBUTION = 'This product uses the TMDB API but is not endorsed or certified by TMDB.';

/** The poster image URL for a TMDB poster path, or null. Sizes: w92, w154, w185, w342, w500, original. */
export function posterUrl(path: string | null | undefined, size = 'w185'): string | null {
  return path ? `${TMDB_IMAGE_BASE}${size}${path}` : null;
}

/** Field key → property of {@link TmdbValues}; fields not listed here are never provided by TMDB. */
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
};

/** TMDB's value of a field as a KNOWN form value, or undefined when TMDB doesn't provide it. */
export function tmdbValueOf(values: TmdbValues | null | undefined, key: string): FieldValue | undefined {
  const property = TMDB_PROPERTY[key];
  if (!values || !property) {
    return undefined;
  }
  const v = values[property];
  if (v === undefined || v === null || v === '' || (Array.isArray(v) && v.length === 0)) {
    return undefined;
  }
  return known(Array.isArray(v) ? [...v] : v);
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
