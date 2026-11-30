import { EntryRequest } from '../models/entry.model';
import { TmdbKeyword } from '../models/tmdb.model';

/**
 * The ticks of TMDB's keywords (step 34, plan.md → Feature 25), shared by the Check step and the comparison screen:
 * which start ticked, which are ticked now (in TMDB's order) and how they go into the request. Unlike the cast they
 * start ticked: the user clicks away the ones they don't want. Pure functions; the components keep the ticked TMDB ids.
 */

/**
 * How many keywords show, ticked, before "Show more" (the coordinator's decision: TMDB's keywords are very granular).
 * The rest start unticked when shown.
 */
export const KEYWORDS_SHOWN = 15;

/** The start: the first {@link KEYWORDS_SHOWN} in TMDB's order are ticked. */
export function firstTicked(keywords: readonly TmdbKeyword[] | undefined): number[] {
  return (keywords ?? []).slice(0, KEYWORDS_SHOWN).map((k) => k.tmdbId);
}

export function isKeywordTicked(keyword: TmdbKeyword, ticked: readonly number[]): boolean {
  return ticked.includes(keyword.tmdbId);
}

/** The ticked ids after ticking or unticking one keyword. */
export function keywordToggled(ticked: readonly number[], keyword: TmdbKeyword, checked: boolean): number[] {
  const rest = ticked.filter((id) => id !== keyword.tmdbId);
  return checked ? [...rest, keyword.tmdbId] : rest;
}

/** The names of the ticked keywords, in TMDB's order (whatever order they were ticked in). */
export function tickedNames(keywords: readonly TmdbKeyword[] | undefined, ticked: readonly number[]): string[] {
  return (keywords ?? []).filter((k) => ticked.includes(k.tmdbId)).map((k) => k.name);
}

/** Sends the ticked keywords as `addTags` (tags to add by name); none ticked sends nothing. */
export function sendKeywords(request: EntryRequest, names: readonly string[]): EntryRequest {
  if (names.length) {
    request.addTags = [...names];
  }
  return request;
}
