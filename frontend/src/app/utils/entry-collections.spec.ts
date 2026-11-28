import { Collection } from '../models/collection.model';
import { FULL_BUILD } from '../testing/build-variant';
import {
  chosenProblems,
  collectionNames,
  collectionsErrorLine,
  isCollectionsKey,
  refusedCollections,
  withoutCollectionErrors,
} from './entry-collections';

const base = { parentIds: [], topLevel: true, memberCount: 1, childCount: 0, entryCount: 1 };
const marvel = { ...base, id: 'c0', name: 'Marvel' } as Collection;
const phase = { ...base, id: 'c1', name: 'Phase 1' } as Collection;
const secret = { ...base, id: 'h0', name: 'Secret', hidden: true } as Collection;
const all = [marvel, phase, secret];

describe('entry-collections (step 28.11)', () => {
  it('owns collectionIds and collectionIds[n], nothing else', () => {
    expect(isCollectionsKey('collectionIds')).toBe(true);
    expect(isCollectionsKey('collectionIds[3]')).toBe(true);
    expect(isCollectionsKey('collectionIdsX')).toBe(false);
    expect(isCollectionsKey('title')).toBe(false);
    const errors = { title: 'is required', 'collectionIds[0]': 'Marvel is not a collection.' };
    expect(withoutCollectionErrors(errors)).toEqual({ title: 'is required' });
    expect(collectionsErrorLine(errors)).toBe('Marvel is not a collection.');
    expect(collectionsErrorLine({ title: 'is required' })).toBeNull();
  });

  it('names the chosen collections in the order chosen, leaving out an unknown id', () => {
    expect(collectionNames(all, ['c1', 'x', 'c0'])).toEqual(['Phase 1', 'Marvel']);
    expect(collectionNames(all, [])).toEqual([]);
  });

  it('turns a refused create into sentences naming the collection, keeping the keys', () => {
    const errors = {
      'collectionIds[1]': 'is not a collection',
      'collectionIds[5]': 'is not a collection',
      collectionIds: 'must have at most 20',
      title: 'is required',
    };
    expect(refusedCollections(errors, ['c0', 'c1'], all)).toEqual({
      'collectionIds[1]': 'Phase 1 is not a collection.',
      'collectionIds[5]': 'A chosen collection is not a collection.',
      collectionIds: 'Collections must have at most 20.',
      title: 'is required',
    });
  });

  it.runIf(!FULL_BUILD)('the normal build finds no chosen collection that can not hold the entry', () => {
    expect(chosenProblems(all, ['c0', 'h0'], { hidden: true })).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build names each normal collection chosen for an entry made hidden', () => {
    expect(chosenProblems(all, ['c0', 'h0', 'c1'], { hidden: true })).toBe(
      "Marvel is not hidden, so it can't hold a hidden entry. Phase 1 is not hidden, so it can't hold a hidden entry.",
    );
    expect(chosenProblems(all, ['c0', 'h0'], {})).toBeNull();
  });
});
