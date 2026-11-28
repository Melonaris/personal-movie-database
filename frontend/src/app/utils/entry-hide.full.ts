import { HttpErrorResponse } from '@angular/common/http';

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

/**
 * Full build only: the 409 of hiding an entry that is directly in collections that are not hidden
 * (`{"errors": {"hidden": …}, "collections": [{id, name}…]}`). Null for any other failure.
 */
export function hideConflictOf(err: unknown): HideConflict | null {
  if (!(err instanceof HttpErrorResponse) || err.status !== 409) return null;
  const list: unknown = err.error?.collections;
  if (!Array.isArray(list)) return null;
  const collections = list.filter(
    (c): c is ConflictCollection => typeof c?.id === 'string' && typeof c?.name === 'string',
  );
  return { collections, retry: { forceHidden: 'true' } };
}

/** The collections as the warning names them: "Marvel, Phase 1". */
export function conflictNames(conflict: HideConflict): string {
  return conflict.collections.map((c) => c.name).join(', ');
}

/** The count and names the warning and the task message share: `is in 2 collections that are not hidden: Marvel, Phase 1`. */
function isIn(conflict: HideConflict): string {
  const n = conflict.collections.length;
  return `is in ${n === 1 ? '1 collection' : `${n} collections`} that ${n === 1 ? 'is' : 'are'} not hidden: ${conflictNames(conflict)}`;
}

/** What a task answer shows: it can only be cancelled, the force variant belongs to the entry's own save. */
export function hideConflictLine(title: string, conflict: HideConflict): string {
  return `"${title}" ${isIn(conflict)}. Hidden entries can only be in hidden collections, so this answer can't hide it. Open the entry and hide it there to take it out of them.`;
}

/** The warning's text (the dialog's body). */
export function hideWarningText(title: string, conflict: HideConflict): string {
  return `"${title}" ${isIn(conflict)}. Hidden entries can only be in hidden collections. Force hidden takes it out of them; a collection left empty is deleted.`;
}
