import { Collection } from '../models/collection.model';
import {
  DEFAULT_COLLECTIONS_STATE,
  collectionCountText,
  parseCollectionsParams,
  toCollectionsParams,
  visibleCollections,
} from './collections-query';

const params = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });

function col(id: string, name: string, memberCount: number, parentIds: string[] = []): Collection {
  return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount, childCount: 0, entryCount: memberCount };
}

const marvel = col('m', 'Marvel', 4);
const phase1 = col('p1', 'Phase 1', 9, ['m']);
const comfort = col('c', 'comfort watches', 9);
const zeta = col('z', 'Zeta', 1);
const all = [zeta, phase1, marvel, comfort];

describe('collections query', () => {
  it('reads the URL, with the defaults for anything missing or unreadable', () => {
    expect(parseCollectionsParams(params({}))).toEqual(DEFAULT_COLLECTIONS_STATE);
    expect(parseCollectionsParams(params({ q: '  ', show: 'some', sort: 'sideways' }))).toEqual(DEFAULT_COLLECTIONS_STATE);
    expect(parseCollectionsParams(params({ q: 'mar', show: 'top', sort: 'members' }))).toEqual({
      q: 'mar',
      show: 'top',
      sort: 'members',
    });
  });

  it('writes only what is not the default', () => {
    expect(toCollectionsParams(DEFAULT_COLLECTIONS_STATE)).toEqual({});
    expect(toCollectionsParams({ q: ' mar ', show: 'top', sort: 'members' })).toEqual({
      q: 'mar',
      show: 'top',
      sort: 'members',
    });
  });

  it('lists by name ignoring case, or by members with the name as the tie-break', () => {
    expect(visibleCollections(all, DEFAULT_COLLECTIONS_STATE).map((c) => c.id)).toEqual(['c', 'm', 'p1', 'z']);
    expect(visibleCollections(all, { ...DEFAULT_COLLECTIONS_STATE, sort: 'members' }).map((c) => c.id)).toEqual([
      'c',
      'p1',
      'm',
      'z',
    ]);
  });

  it('Top level leaves only the collections without a parent', () => {
    expect(visibleCollections(all, { ...DEFAULT_COLLECTIONS_STATE, show: 'top' }).map((c) => c.id)).toEqual(['c', 'm', 'z']);
  });

  it('the name text matches a part of the name, ignoring case', () => {
    expect(visibleCollections(all, { ...DEFAULT_COLLECTIONS_STATE, q: 'WATCH' }).map((c) => c.id)).toEqual(['c']);
    expect(visibleCollections(all, { ...DEFAULT_COLLECTIONS_STATE, q: 'phase', show: 'top' })).toEqual([]);
  });

  it('counts collections, or matches while searching', () => {
    expect(collectionCountText(8, false)).toBe('8 collections');
    expect(collectionCountText(1, false)).toBe('1 collection');
    expect(collectionCountText(3, true)).toBe('3 matches');
    expect(collectionCountText(1, true)).toBe('1 match');
    expect(collectionCountText(0, false)).toBe('0 collections');
  });
});
