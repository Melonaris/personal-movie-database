/** Mirrors the backend's entry DTOs: EntryRequest, EntryResponse / FullEntryResponse and PageResponse. */
import { EntryType, FieldState } from './field.model';
import { Label } from './label.model';
import { Season } from './tmdb.model';

export type EntryStatus = 'WANT_TO_WATCH' | 'WATCHED';
export type SeriesStatus = 'RETURNING' | 'ENDED' | 'CANCELED' | 'IN_PRODUCTION';
export type WatchthroughStatus = 'IN_PROGRESS' | 'FINISHED' | 'ABANDONED';

/**
 * An entry as the API returns it. Typed values are absent when empty; `fieldStates` says KNOWN / UNKNOWN / MISSING for
 * every field that applies to the type (keys are field keys: `tag` / `genre` for `tags` / `genres`).
 *
 * The `hidden` property exists only in full-mode responses; the UI renders the hidden icon and the hide toggle only
 * when it is present, so normal mode never shows any of it.
 */
export interface Entry {
  id: string;
  type: EntryType;
  status?: EntryStatus;
  title: string;
  hidden?: boolean;
  originalTitle?: string;
  releaseDate?: string;
  description?: string;
  posterPath?: string;
  tmdbId?: number;
  runtimeMinutes?: number;
  seriesStatus?: SeriesStatus;
  /** 1 to 10 (added by the V3 migration). */
  rating?: number;
  tags: Label[];
  genres: Label[];
  lastWatched?: string;
  seasonCount?: number;
  totalEpisodes?: number;
  watchthroughStatus?: WatchthroughStatus;
  fieldStates: Record<string, FieldState>;
  createdAt: string;
  updatedAt: string;
  deletedAt?: string;
}

/**
 * Create / update body. PATCH changes only the properties that are present: a property with `null` clears the field,
 * a key in `unknownFields` marks it unknown. `seasons` (series only) replaces all seasons of the series. `hidden` is
 * only sent from full mode. `tmdbGenreIds` applies TMDB genres of the entry's TMDB title by their TMDB id (resolved by
 * the backend); together with `genres` (names) the entry gets both.
 */
export interface EntryRequest {
  type?: EntryType;
  status?: EntryStatus | null;
  title?: string | null;
  originalTitle?: string | null;
  releaseDate?: string | null;
  description?: string | null;
  posterPath?: string | null;
  tmdbId?: number | null;
  runtimeMinutes?: number | null;
  seriesStatus?: SeriesStatus | null;
  rating?: number | null;
  tags?: string[] | null;
  genres?: string[] | null;
  tmdbGenreIds?: number[];
  seasons?: Season[] | null;
  unknownFields?: string[];
  hidden?: boolean;
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export type ListFilter = 'ALL' | 'WATCHLIST' | 'WATCHED' | 'STATUS_NEEDS_INPUT' | 'WATCHING';
export type ListSort = 'TITLE' | 'CREATED' | 'UPDATED' | 'RELEASE_DATE';

export interface ListQuery {
  filter?: ListFilter;
  type?: EntryType | null;
  sort?: ListSort;
  page?: number;
  size?: number;
  /** Full mode only: true = only hidden entries. */
  hiddenOnly?: boolean;
}

/** Field errors from a 400 response: field key → message. */
export type FieldErrors = Record<string, string>;
