import { EntryType } from '../models/field.model';

/** The status choice of the add flow: Watching (series only, decision U7) is saved as Watchlist plus a watchthrough. */
export type CheckStatus = 'WANT_TO_WATCH' | 'WATCHING' | 'WATCHED';

/** Watchlist · Watching · Watched (the library's order). */
export const STATUS_OPTIONS: { value: CheckStatus; label: string; present?: boolean }[] = [
  { value: 'WANT_TO_WATCH', label: 'Watchlist' },
  { value: 'WATCHING', label: 'Watching' },
  { value: 'WATCHED', label: 'Watched' },
];

/**
 * The status options for a type (decision U7): Watching is present only for a series (the same `present` mechanism as
 * the library's quick filter, so it grows in and fades out); for a movie it is not shown at all.
 */
export function statusOptionsFor(type: EntryType): { value: CheckStatus; label: string; present?: boolean }[] {
  return STATUS_OPTIONS.map((o) => (o.value === 'WATCHING' ? { ...o, present: type === 'SERIES' } : o));
}

/** The Preview card's pill per status (Watched included there). */
export const STATUS_PILL: Record<CheckStatus, 'watchlist' | 'watching' | 'watched'> = {
  WANT_TO_WATCH: 'watchlist',
  WATCHING: 'watching',
  WATCHED: 'watched',
};

/**
 * The Last watched date the add flow offers with Watched (plan.md → Watch status): 1 January 2000, the day the user's
 * watched titles without a watch log were backfilled with, so new entries match.
 */
export const LAST_WATCHED_DEFAULT = '2000-01-01';

/** The problem with the Last watched input, or null: it is required while Watched is picked. */
export function lastWatchedProblem(text: string): string | null {
  return /^\d{4}-\d{2}-\d{2}$/.test(text) ? null : 'Enter the day you last watched it.';
}
