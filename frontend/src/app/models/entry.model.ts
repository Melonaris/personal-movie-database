/** Mirrors the backend's entry DTOs: EntryRequest, EntryResponse / FullEntryResponse and PageResponse. */
import { CastPick } from './cast.model';
import { EntryType, FieldState } from './field.model';
import { Label } from './label.model';
import { Season } from './tmdb.model';

export type EntryStatus = 'WANT_TO_WATCH' | 'WATCHED';
export type SeriesStatus = 'RETURNING' | 'ENDED' | 'CANCELED' | 'IN_PRODUCTION';
export type WatchthroughStatus = 'IN_PROGRESS' | 'FINISHED' | 'ABANDONED';

/**
 * An entry as the API returns it. Typed values are absent when empty; `fieldStates` says KNOWN / UNKNOWN / MISSING for
 * every field that applies to the type (keys are field keys: `tag` / `genre` / `studio` / `network` for `tags` /
 * `genres` / `studios` / `networks`). Only the
 * designated full-build files read anything beyond these properties (docs/architecture.md → "Normal and full build").
 */
export interface Entry {
  id: string;
  type: EntryType;
  status?: EntryStatus;
  title: string;
  originalTitle?: string;
  releaseDate?: string;
  description?: string;
  posterPath?: string;
  tmdbId?: number;
  runtimeMinutes?: number;
  seriesStatus?: SeriesStatus;
  /** The composer's name (step 15), absent when the entry has none. */
  composer?: string;
  /** The trailer key (step 16, YouTube or Dailymotion since step 29), absent when the entry has none. */
  trailer?: string;
  /** A movie's directors' names in order (step 20), absent when it has none. */
  directors?: string[];
  /** A series' creators' names in order (step 20), absent when it has none. */
  creators?: string[];
  tags: Label[];
  genres: Label[];
  /** Studios (step 21), sorted by name; empty when none. */
  studios: Label[];
  /** A series' networks (step 21), sorted by name; empty for a movie or none. */
  networks: Label[];
  lastWatched?: string;
  seasonCount?: number;
  totalEpisodes?: number;
  watchthroughStatus?: WatchthroughStatus;
  /**
   * The ranking (step 23.5, plan.md → Feature 14 "Display" and "Score"): the score between 1 and 10 (never either),
   * unrounded (shown with one decimal), against the ranked eligible entries the session can see; absent for an unranked entry or one without
   * watch history.
   */
  score?: number;
  /** The certainty of the score in percent (0 to 99), with `score`. */
  certainty?: number;
  /** The likely range of the score, unrounded, with `score`. */
  scoreRange?: ScoreRange;
  /** An eligible entry (it has watch history) with no ranking round yet; absent otherwise. */
  unranked?: true;
  fieldStates: Record<string, FieldState>;
  createdAt: string;
  updatedAt: string;
  deletedAt?: string;
}

/**
 * Create / update body. PATCH changes only the properties that are present: a property with `null` clears the field,
 * a key in `unknownFields` marks it unknown. `seasons` (series only) replaces all seasons of the series. The entry
 * options (`components/entry-options`) may add their own properties. `tmdbGenreIds` applies TMDB genres of the entry's TMDB title by their TMDB id (resolved by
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
  /** Step 16: a YouTube link or video key (stored as the key); null or blank clears it. */
  trailer?: string | null;
  /** Step 15: a composer name (linked ignoring case, or created); null or blank clears it. */
  composer?: string | null;
  /** Step 15: TMDB's person id of one of the entry's TMDB title's composers (instead of `composer`). */
  tmdbComposerId?: number;
  /** Step 20: a movie's directors as names in order (linked ignoring case, or created); a present list replaces all. */
  directors?: string[] | null;
  /** Step 20: TMDB person ids of directors of the entry's TMDB title (instead of `directors`). */
  tmdbDirectorIds?: number[];
  /** Step 20: a series' creators as names in order, like `directors`. */
  creators?: string[] | null;
  /** Step 20: TMDB person ids of creators of the entry's TMDB title (instead of `creators`). */
  tmdbCreatorIds?: number[];
  tags?: string[] | null;
  genres?: string[] | null;
  tmdbGenreIds?: number[];
  /** Step 21: studios as names, like `genres`. */
  studios?: string[] | null;
  /** Step 21: TMDB company ids of studios of the entry's TMDB title (with `studios`, the entry gets both). */
  tmdbStudioIds?: number[];
  /** Step 21: a series' networks as names, like `genres`. */
  networks?: string[] | null;
  /** Step 21: TMDB network ids of networks of the entry's TMDB title. */
  tmdbNetworkIds?: number[];
  seasons?: Season[] | null;
  /** Roles picked from the TMDB cast (step 13); only ever added, never a field. */
  addCast?: CastPick[];
  /** Ids of the entry's roles to remove (review R60: the comparison screen's unticked attached roles); never a field. */
  removeCast?: string[];
  /** Tag names to add (step 34: the ticked TMDB keywords); linked like `tags` by name, only ever added, never a field. */
  addTags?: string[];
  /**
   * Create only, with the status Watched (the add flow): the day it was last watched; the backend logs it in the same
   * transaction, as one watch event (movie) or one finished watchthrough ending that day (series). Never a field.
   */
  lastWatchedOn?: string;
  /**
   * Create only (step 28): the collections the new entry goes into, in the create's transaction (at most 20; a 400
   * `collectionIds[n]` names one it can't go into). Never a field.
   */
  collectionIds?: string[];
  unknownFields?: string[];
}

/** The likely range of a score (the score at rating − RD and rating + RD). */
export interface ScoreRange {
  low: number;
  high: number;
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

/** Field errors from a 400 response: field key → message. */
export type FieldErrors = Record<string, string>;
