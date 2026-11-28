import { Collection } from '../models/collection.model';
import { collectionChanges, nameProblem, sameNameNote } from './collection-form';

const base: Collection = {
  id: 'c1',
  name: 'Marvel',
  description: 'Heroes',
  parentIds: ['a', 'b'],
  topLevel: false,
  memberCount: 2,
  childCount: 0,
  entryCount: 2,
};
const same = { name: 'Marvel', description: 'Heroes', parentIds: ['b', 'a'], extras: {} };

describe('collection-form utils', () => {
  it('checks the name like the server', () => {
    expect(nameProblem('  ')).toBe('Name is required.');
    expect(nameProblem('x'.repeat(101))).toBe('Name can have at most 100 characters.');
    expect(nameProblem(' Marvel ')).toBeNull();
  });

  it('sends nothing for an unchanged form (parents compared as a set)', () => {
    expect(collectionChanges(base, same)).toEqual({});
    expect(collectionChanges({ ...base, description: undefined }, { ...same, description: '  ' })).toEqual({});
  });

  it('sends only what changed', () => {
    expect(collectionChanges(base, { ...same, name: ' Marvel Studios ' })).toEqual({ name: 'Marvel Studios' });
    expect(collectionChanges(base, { ...same, description: 'More' })).toEqual({ description: 'More' });
    expect(collectionChanges(base, { ...same, description: '' })).toEqual({ description: null });
    expect(collectionChanges(base, { ...same, parentIds: [] })).toEqual({ parentIds: [] });
    expect(collectionChanges(base, { ...same, parentIds: ['a', 'c'] })).toEqual({ parentIds: ['a', 'c'] });
  });

  it('notes a same-named sub-collection of a chosen parent, never for itself', () => {
    const all: Collection[] = [
      { ...base, id: 'a', name: 'Sagas', parentIds: [] },
      { ...base, id: 'k', name: 'Phase 1', parentIds: ['a'] },
      { ...base, id: 'self', name: 'Phase 1', parentIds: ['a'] },
    ];
    expect(sameNameNote(all, ' phase 1 ', ['a'], null)).toBe('A collection with this name is already in Sagas.');
    expect(sameNameNote(all, 'Phase 1', [], null)).toBeNull();
    expect(sameNameNote(all, 'Phase 2', ['a'], null)).toBeNull();
    expect(sameNameNote(all.slice(0, 1).concat(all[2]), 'Phase 1', ['a'], 'self')).toBeNull();
    expect(sameNameNote(all, '', ['a'], null)).toBeNull();
  });
});
