import { Collection } from '../models/collection.model';
import { FieldErrors } from '../models/entry.model';
import { collectionProblem } from './collection-flag';

/**
 * The collections row of the add dialog's entry steps (step 28.11, plan.md → Feature 20 "Add dialog: a wizard"): the
 * request property, its limit and the error keys it owns. Shared by `tmdb-check`, `entry-form` and the dialog.
 */
export const COLLECTIONS_KEY = 'collectionIds';

/** The create's limit (plan.md → Feature 20 "Endpoints": at most 20). */
export const COLLECTIONS_MAX = 20;

/** An error key of the row: `collectionIds` itself or `collectionIds[n]`. */
export function isCollectionsKey(key: string): boolean {
  return key === COLLECTIONS_KEY || key.startsWith(`${COLLECTIONS_KEY}[`);
}

/** The errors that are not the row's (a form's general line). */
export function withoutCollectionErrors(errors: FieldErrors): FieldErrors {
  return Object.fromEntries(Object.entries(errors).filter(([key]) => !isCollectionsKey(key)));
}

/** The row's errors as one line (the dialog has made them sentences, `refusedCollections`), or null. */
export function collectionsErrorLine(errors: FieldErrors): string | null {
  const lines = Object.entries(errors)
    .filter(([key]) => isCollectionsKey(key))
    .map(([, message]) => message);
  return lines.length ? lines.join(' ') : null;
}

/** The chosen collections that can't hold the entry being made (its options changed since): one sentence each. */
export function chosenProblems(collections: readonly Collection[], ids: readonly string[], entry: unknown): string | null {
  const byId = new Map(collections.map((c) => [c.id, c]));
  const lines = ids.flatMap((id) => {
    const c = byId.get(id);
    const problem = c ? collectionProblem(entry, c) : null;
    return c && problem ? [`${c.name} ${problem}.`] : [];
  });
  return lines.length ? lines.join(' ') : null;
}

/** The names of the chosen collections, in the order chosen (an unknown id is left out). */
export function collectionNames(collections: readonly Collection[], ids: readonly string[]): string[] {
  const byId = new Map(collections.map((c) => [c.id, c.name]));
  return ids.flatMap((id) => {
    const name = byId.get(id);
    return name === undefined ? [] : [name];
  });
}

/**
 * A refused create's `collectionIds` errors as sentences naming the collection (`collectionIds[1]` "is not a
 * collection" → "Phase 1 is not a collection."); the keys stay, so the row shows them. Other errors are kept as they are.
 */
export function refusedCollections(
  errors: FieldErrors,
  ids: readonly string[],
  collections: readonly Collection[],
): FieldErrors {
  const byId = new Map(collections.map((c) => [c.id, c.name]));
  const result: FieldErrors = {};
  for (const [key, message] of Object.entries(errors)) {
    if (!isCollectionsKey(key)) {
      result[key] = message;
      continue;
    }
    const index = /^collectionIds\[(\d+)\]$/.exec(key);
    const name = index ? byId.get(ids[+index[1]] ?? '') : undefined;
    result[key] = index ? `${name ?? 'A chosen collection'} ${message}.` : `Collections ${message}.`;
  }
  return result;
}
