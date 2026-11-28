import { Collection } from '../models/collection.model';
import { FULL_BUILD } from '../testing/build-variant';
import { createProperties, fittingCollections } from './collection-flag';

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
});
