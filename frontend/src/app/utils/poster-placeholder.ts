/**
 * The placeholder of an entry without a TMDB poster (plan.md → Feature 9 "Poster placeholders"): its initials on a
 * gradient of one of eight dark colour pairs (`--pmdb-poster-<tone>` / `--pmdb-poster-<tone>-dark` in
 * `src/styles/_tokens.scss`), picked from the title so it is the same on every page and every load.
 */

/** How many colour pairs there are (tones 1 to 8). */
export const POSTER_TONES = 8;

/** One word's letters and digits (any script). */
const ALPHANUMERIC = /[\p{L}\p{N}]/gu;

/**
 * The first letter of the first two words, letters and digits only, upper case; "?" when the title has none.
 * "The Godfather: Part II" → "TG", "12 Angry Men" → "1A", "Amélie" → "A".
 */
export function posterInitials(title: string | null | undefined): string {
  const initials = (title ?? '')
    .split(/\s+/)
    .map((word) => word.match(ALPHANUMERIC)?.[0])
    .filter((first): first is string => first !== undefined)
    .slice(0, 2)
    .join('')
    .toUpperCase();
  return initials || '?';
}

/** The colour pair (1 to 8) of a title: a hash (FNV-1a) of the title trimmed and in lower case. */
export function posterTone(title: string | null | undefined): number {
  let hash = 0x811c9dc5;
  for (const ch of (title ?? '').trim().toLowerCase()) {
    hash ^= ch.codePointAt(0)!;
    hash = Math.imul(hash, 0x01000193);
  }
  return ((hash >>> 0) % POSTER_TONES) + 1;
}
