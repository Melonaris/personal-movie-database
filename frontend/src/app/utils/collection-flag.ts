import { Collection, CollectionSubject } from '../models/collection.model';

/**
 * The collections a picker offers for `subject` (docs/plan.md → Feature 20, decision 4). The normal build has one
 * kind of collection: every one fits. The full build replaces this stand-in by `collection-flag.full.ts`
 * (docs/architecture.md → "Normal and full build").
 */
export function fittingCollections(collections: Collection[], _subject: CollectionSubject): Collection[] {
  return collections;
}

/**
 * The request properties a new collection created for `subject` gets (a new collection from Add to collection… takes
 * the item's flag). None in the normal build.
 */
export function createProperties(_subject: CollectionSubject): Record<string, unknown> {
  return {};
}

/**
 * The entries a collection (an existing one, or the new collection's request properties) can hold, for the add
 * wizard's Fill step (step 28.10). Every entry in the normal build.
 */
export function fittingEntries<T>(entries: readonly T[], _collection: unknown): T[] {
  return [...entries];
}

/**
 * Why `entry` can't go into `collection` (an existing one, or the new collection's request properties), as the rest
 * of a sentence that starts with the entry's title; null when it can. Never anything in the normal build.
 */
export function entryProblem(_entry: unknown, _collection: unknown): string | null {
  return null;
}

/**
 * Why `collection` can't hold `entry` (the entry being made, as far as its options go), as the rest of a sentence
 * that starts with the collection's name; null when it can. For the collections row of the add dialog's entry steps
 * (step 28.11): a collection chosen before the entry's options changed. Never anything in the normal build.
 */
export function collectionProblem(_entry: unknown, _collection: unknown): string | null {
  return null;
}
