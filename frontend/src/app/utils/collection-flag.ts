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
