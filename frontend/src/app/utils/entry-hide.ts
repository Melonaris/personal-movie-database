/**
 * What the entry-saving pages know of "this change was refused because the entry is in collections it must not be in"
 * (docs/plan.md → Feature 20, "Hiding an entry that is in collections"). The normal build never gets that refusal, so
 * this stand-in finds none; the full build replaces it by `entry-hide.full.ts` (docs/architecture.md → "Normal and
 * full build").
 */

/** A collection the refusal names. */
export interface ConflictCollection {
  id: string;
  name: string;
}

/** The refusal: the collections in the way, and the query parameters that send the same change again over them. */
export interface HideConflict {
  collections: ConflictCollection[];
  retry: Record<string, string>;
}

/** The refusal in a failed call's error, or null when it is something else (always null in this build). */
export function hideConflictOf(_err: unknown): HideConflict | null {
  return null;
}

/** The sentence a refusal that can't be sent again (a task answer) shows (none in this build). */
export function hideConflictLine(_title: string, _conflict: HideConflict): string {
  return '';
}
