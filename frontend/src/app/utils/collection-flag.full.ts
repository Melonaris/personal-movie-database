import { Collection, CollectionSubject } from '../models/collection.model';

/** What the full build reads: only full-mode responses and requests carry the flag. */
interface Flagged {
  hidden?: unknown;
}

const flagged = (item: unknown): boolean => (item as Flagged | null | undefined)?.hidden === true;

/**
 * Full build only: hidden and normal collections are kept apart (docs/plan.md → Feature 20, decision 4). A hidden
 * entry or collection only fits hidden collections; a normal collection only normal ones; a normal entry fits every
 * collection (a hidden collection may hold normal entries).
 */
export function fittingCollections(collections: Collection[], subject: CollectionSubject): Collection[] {
  const hiddenSubject = flagged(subject.item);
  if (subject.kind === 'entry') return hiddenSubject ? collections.filter(flagged) : collections;
  return collections.filter((c) => flagged(c) === hiddenSubject);
}

/** A new collection takes the flag of the item it is created for: `hidden: true` for a hidden one, nothing for a normal one. */
export function createProperties(subject: CollectionSubject): Record<string, unknown> {
  return flagged(subject.item) ? { hidden: true } : {};
}

/** Full build only: a normal collection holds no hidden entry; a hidden one holds any (decision 4). */
export function fittingEntries<T>(entries: readonly T[], collection: unknown): T[] {
  return flagged(collection) ? [...entries] : entries.filter((e) => !flagged(e));
}

/** Full build only: a hidden entry can't go into a normal collection (the server's own words for it). */
export function entryProblem(entry: unknown, collection: unknown): string | null {
  return flagged(entry) && !flagged(collection) ? 'is hidden; only a hidden collection can hold it' : null;
}

/** Full build only: a normal collection can't hold an entry made hidden (the server's own words for it). */
export function collectionProblem(entry: unknown, collection: unknown): string | null {
  return flagged(entry) && !flagged(collection) ? "is not hidden, so it can't hold a hidden entry" : null;
}
