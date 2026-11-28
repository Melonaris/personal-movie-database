import { Collection } from '../models/collection.model';
import { FULL_BUILD } from '../testing/build-variant';
import { collectionProblem, createProperties, entryProblem, fittingCollections, fittingEntries } from './collection-flag';

const base = { parentIds: [], topLevel: true, memberCount: 1, childCount: 0, entryCount: 1 };
const normal = { ...base, id: 'n', name: 'Comfort' } as Collection;
const flagged = { ...base, id: 'f', name: 'Late night', hidden: true } as Collection;
const all = [normal, flagged];

describe('collection-flag', () => {
  it.runIf(!FULL_BUILD)('the normal build offers every collection and adds no request property', () => {
    expect(fittingCollections(all, { kind: 'entry', item: flagged })).toEqual(all);
    expect(fittingCollections(all, { kind: 'collection', item: flagged })).toEqual(all);
    expect(createProperties({ kind: 'entry', item: flagged })).toEqual({});
  });

  it.runIf(FULL_BUILD)('the full build keeps hidden and normal collections apart', () => {
    // a hidden entry or collection: hidden collections only
    expect(fittingCollections(all, { kind: 'entry', item: { hidden: true } })).toEqual([flagged]);
    expect(fittingCollections(all, { kind: 'collection', item: flagged })).toEqual([flagged]);
    // a normal collection: normal ones only; a normal entry: every collection
    expect(fittingCollections(all, { kind: 'collection', item: normal })).toEqual([normal]);
    expect(fittingCollections(all, { kind: 'collection', item: {} })).toEqual([normal]);
    expect(fittingCollections(all, { kind: 'entry', item: { hidden: false } })).toEqual(all);
    expect(fittingCollections(all, { kind: 'entry', item: null })).toEqual(all);
  });

  it.runIf(FULL_BUILD)('a new collection takes the flag of its item', () => {
    expect(createProperties({ kind: 'entry', item: { hidden: true } })).toEqual({ hidden: true });
    expect(createProperties({ kind: 'collection', item: flagged })).toEqual({ hidden: true });
    expect(createProperties({ kind: 'entry', item: { hidden: false } })).toEqual({});
    expect(createProperties({ kind: 'entry', item: null })).toEqual({});
  });

  const plain = { id: 'e1', title: 'Heat' };
  const secret = { id: 'e2', title: 'Night', hidden: true };

  it.runIf(!FULL_BUILD)('the normal build lets every entry into every collection (step 28.10)', () => {
    expect(fittingEntries([plain, secret], normal)).toEqual([plain, secret]);
    expect(entryProblem(secret, normal)).toBeNull();
    expect(entryProblem(secret, {})).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build keeps hidden entries out of normal collections (step 28.10)', () => {
    expect(fittingEntries([plain, secret], normal)).toEqual([plain]);
    expect(fittingEntries([plain, secret], {})).toEqual([plain]);
    expect(fittingEntries([plain, secret], flagged)).toEqual([plain, secret]);
    expect(fittingEntries([plain, secret], { hidden: true })).toEqual([plain, secret]);
    expect(entryProblem(secret, normal)).toBe('is hidden; only a hidden collection can hold it');
    expect(entryProblem(secret, { hidden: true })).toBeNull();
    expect(entryProblem(plain, normal)).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build never finds a chosen collection that can not hold the entry (step 28.11)', () => {
    expect(collectionProblem({ hidden: true }, normal)).toBeNull();
    expect(collectionProblem({}, normal)).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build: a normal collection can not hold an entry made hidden (step 28.11)', () => {
    expect(collectionProblem({ hidden: true }, normal)).toBe("is not hidden, so it can't hold a hidden entry");
    expect(collectionProblem({ hidden: true }, flagged)).toBeNull();
    expect(collectionProblem({ hidden: false }, normal)).toBeNull();
    expect(collectionProblem({}, normal)).toBeNull();
  });
});
