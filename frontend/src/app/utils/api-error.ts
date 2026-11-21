import { HttpErrorResponse } from '@angular/common/http';

/**
 * Turns the API's error format into text a person can read (backend: `controller/ApiExceptionHandler`):
 * - 400 `{errors: {key: message}}`: what the client sent doesn't fit. Keys are field keys (`runtimeMinutes`) or
 *   positions in the request (`filter.children[1].value`, `entries[3].title`).
 * - 401, 404, 429 and the 5xx statuses come bare, with no body: only the status says what happened.
 * - 503 `{errors: {tmdb: message}}` when TMDB is not available.
 * Pure functions; the pages decide where the text goes.
 */

/** Why a call failed, in one sentence, for everything but a 400 with field errors; null if the status says nothing. */
export function causeOf(err: unknown): string | null {
  if (!(err instanceof HttpErrorResponse)) return null;
  const tmdb = err.error?.errors?.tmdb;
  if (err.status === 503 && typeof tmdb === 'string') return tmdb;
  switch (err.status) {
    case 0:
      return 'The server cannot be reached. Is the backend running?';
    case 401:
      return 'Your session has ended. Log in again.';
    case 404:
      return 'It no longer exists, or never did.';
    case 429:
      return 'Too many attempts. Wait a minute and try again.';
    default:
      return err.status >= 500 ? 'The server had a problem. Try again in a moment.' : null;
  }
}

/** The fallback sentence, followed by the cause if the status gives one: "Could not load the list. The server ...". */
export function failureMessage(err: unknown, fallback: string): string {
  const cause = causeOf(err);
  return cause ? `${fallback} ${cause}` : fallback;
}

/** The `errors` of a 400 response, or null if the response has none. */
export function fieldErrorsOf(err: unknown): Record<string, string> | null {
  if (err instanceof HttpErrorResponse && err.status === 400) {
    const errors = err.error?.errors;
    if (errors && typeof errors === 'object') return errors as Record<string, string>;
  }
  return null;
}

/** `camelCase` as words: "currentEpisode" → "current episode". */
function words(name: string): string {
  return name.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase();
}

const SEGMENT_NAMES: Record<string, string> = {
  entries: 'entry',
  children: 'condition',
  sort: 'sort',
  watchEvents: 'watch event',
  watchthroughs: 'watchthrough',
  seasons: 'season',
  addCast: 'cast role',
  people: 'actor',
  cast: 'role',
};

/**
 * A request position as words: `filter.children[1].value` → "Condition 2 value", `entries[3].title` → "Entry 4
 * title". Indexes count from 1, the leading `filter` is left out, and a plain key is just its words.
 */
export function positionLabel(key: string): string {
  const segments = key.split('.');
  // "filter.children[1].value": the "filter" only says where the conditions are
  const shown = segments.length > 1 && segments[0] === 'filter' ? segments.slice(1) : segments;
  const text = shown
    .map((segment) => {
      const m = /^([^[]+)\[(\d+)\]$/.exec(segment);
      if (!m) return words(segment);
      const name = SEGMENT_NAMES[m[1]] ?? words(m[1]);
      return `${name} ${Number(m[2]) + 1}`;
    })
    .join(' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/**
 * One line per error. A message that starts with a capital is a sentence of its own ("Title is required"); one that
 * starts in lower case continues its subject ("is required" → "Release date is required"), where the subject is the
 * field's label (`labelOf`) or the key / position in words. `request` and `body` are about the whole request, so
 * their message stands alone. At most `limit` lines, then "and n more".
 */
export function readableErrors(
  errors: Record<string, string>,
  labelOf: (key: string) => string | undefined = () => undefined,
  limit = 10,
): string[] {
  const lines = Object.entries(errors).map(([key, message]) => {
    if (key === 'request') return message;
    if (key === 'body') return `The request ${message}.`;
    if (/^[A-Z]/.test(message)) return message;
    return `${labelOf(key) ?? positionLabel(key)} ${message}`;
  });
  return lines.length > limit ? [...lines.slice(0, limit), `and ${lines.length - limit} more`] : lines;
}
