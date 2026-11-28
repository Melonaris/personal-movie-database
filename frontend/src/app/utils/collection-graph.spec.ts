import { Collection } from '../models/collection.model';
import {
  ancestorIds,
  byName,
  deleteCollectionMessage,
  emptiedByDelete,
  childrenOf,
  descendantIds,
  emptiedByRemoval,
  hasCollectionNamed,
  joinAnd,
  lastMemberQuestion,
  memberCountsText,
  membersText,
  parentsLine,
  pickerRows,
  topLevelOf,
  trailFromState,
  trailState,
  validTrail,
} from './collection-graph';

function col(id: string, name: string, parentIds: string[] = [], memberCount = 2, extra: Partial<Collection> = {}): Collection {
  return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount, childCount: 0, entryCount: memberCount, ...extra };
}

// Sagas > Marvel > Phase 1; Marvel and Favourites both hold Phase 2; Loose is top level.
const sagas = col('sagas', 'Sagas', [], 1);
const marvel = col('marvel', 'Marvel', ['sagas'], 1);
const favourites = col('fav', 'Favourites');
const phase1 = col('p1', 'Phase 1', ['marvel'], 1);
const phase2 = col('p2', 'Phase 2', ['marvel', 'fav'], 3);
const loose = col('loose', 'loose', []);
const all = [phase2, loose, marvel, sagas, phase1, favourites];

describe('collection-graph', () => {
  it('sorts by name ignoring case, then id', () => {
    expect(byName(all).map((c) => c.id)).toEqual(['fav', 'loose', 'marvel', 'p1', 'p2', 'sagas']);
    expect(byName([col('b', 'x'), col('a', 'X')]).map((c) => c.id)).toEqual(['a', 'b']);
  });

  it('finds children and the top level by name', () => {
    expect(childrenOf(all, 'marvel').map((c) => c.id)).toEqual(['p1', 'p2']);
    expect(childrenOf(all, 'p1')).toEqual([]);
    expect(topLevelOf(all).map((c) => c.id)).toEqual(['fav', 'loose', 'sagas']);
  });

  it('writes the parents line: two names, +n for the rest, Top level for none', () => {
    expect(parentsLine(all, sagas)).toBe('Top level');
    expect(parentsLine(all, phase1)).toBe('in Marvel');
    expect(parentsLine(all, phase2)).toBe('in Favourites, Marvel');
    const three = col('x', 'X', ['marvel', 'fav', 'sagas']);
    expect(parentsLine(all, three)).toBe('in Favourites, Marvel +1');
  });

  it('collects descendants and ancestors once each, also through a loop in the data', () => {
    expect([...descendantIds(all, 'sagas')].sort()).toEqual(['marvel', 'p1', 'p2']);
    expect([...ancestorIds(all, 'p2')].sort()).toEqual(['fav', 'marvel', 'sagas']);
    const loop = [col('a', 'A', ['b']), col('b', 'B', ['a'])];
    expect([...descendantIds(loop, 'a')].sort()).toEqual(['a', 'b']);
    expect([...ancestorIds(loop, 'a')].sort()).toEqual(['a', 'b']);
  });

  describe('validTrail', () => {
    it('keeps a trail in which every step is a parent of the next', () => {
      expect(validTrail(all, ['sagas', 'marvel'], 'p1')).toEqual(['sagas', 'marvel']);
      expect(validTrail(all, [], 'p1')).toEqual([]);
    });

    it('keeps only the run that ends at the current collection', () => {
      expect(validTrail(all, ['fav', 'marvel'], 'p1')).toEqual(['marvel']);
      expect(validTrail(all, ['sagas', 'fav'], 'p1')).toEqual([]);
    });

    it('names nothing the session cannot see', () => {
      expect(validTrail(all, ['secret', 'marvel'], 'p1')).toEqual(['marvel']);
      expect(validTrail(all, ['marvel'], 'unknown')).toEqual([]);
    });

    it('looks at the last 20 steps only', () => {
      const via = Array.from({ length: 30 }, () => 'marvel');
      expect(validTrail(all, via, 'p1')).toEqual(['marvel']);
    });
  });

  describe('the trail in navigation state', () => {
    it('writes no state for an empty trail, else the ids under collectionTrail', () => {
      expect(trailState([])).toBeUndefined();
      expect(trailState(['sagas', 'marvel'])).toEqual({ collectionTrail: ['sagas', 'marvel'] });
    });

    it('reads the trail back, oldest first, at most the last 20 steps', () => {
      expect(trailFromState({ collectionTrail: ['sagas', 'marvel'], navigationId: 4 })).toEqual(['sagas', 'marvel']);
      const ids = Array.from({ length: 25 }, (_, i) => `c${i}`);
      expect(trailFromState({ collectionTrail: ids })).toEqual(ids.slice(5));
    });

    it('is empty without a state, without the key, or when the state is malformed', () => {
      expect(trailFromState(null)).toEqual([]);
      expect(trailFromState(undefined)).toEqual([]);
      expect(trailFromState('marvel')).toEqual([]);
      expect(trailFromState({})).toEqual([]);
      expect(trailFromState({ collectionTrail: 'marvel' })).toEqual([]);
      expect(trailFromState({ collectionTrail: ['marvel', 7] })).toEqual([]);
      expect(trailFromState({ collectionTrail: ['marvel', ' '] })).toEqual([]);
      expect(trailFromState({ collectionTrail: { 0: 'marvel' } })).toEqual([]);
    });
  });

  describe('pickerRows', () => {
    it('lists by name for an empty query and marks parents', () => {
      const rows = pickerRows(all, '');
      expect(rows.map((r) => r.collection.id)).toEqual(['fav', 'loose', 'marvel', 'p1', 'p2', 'sagas']);
      const p2 = rows.find((r) => r.collection.id === 'p2')!;
      expect(p2.inLine).toBe('in Favourites, Marvel');
      expect(p2.label).toBe('Phase 2, in Favourites and Marvel');
      expect(rows.find((r) => r.collection.id === 'sagas')!.label).toBe('Sagas');
    });

    it('matches fuzzily, highlights, and leaves out excluded and taken ones', () => {
      const rows = pickerRows(all, 'ph', { exclude: new Set(['p2']) });
      expect(rows.map((r) => r.collection.id)).toEqual(['p1']);
      expect(rows[0].parts.some((p) => p.matched)).toBe(true);
      expect(pickerRows(all, 'ph', { taken: new Set(['p1']) }).map((r) => r.collection.id)).toEqual(['p2']);
    });

    it('offers at most 8', () => {
      const many = Array.from({ length: 12 }, (_, i) => col(`c${i}`, `Collection ${i}`));
      expect(pickerRows(many, '')).toHaveLength(8);
    });
  });

  it('knows whether a name is taken, ignoring case and outer spaces', () => {
    expect(hasCollectionNamed(all, ' MARVEL ')).toBe(true);
    expect(hasCollectionNamed(all, 'Mar')).toBe(false);
  });

  describe('emptiedByRemoval', () => {
    it('is empty while the collection keeps another member', () => {
      expect(emptiedByRemoval(all, 'p2')).toEqual([]);
      expect(emptiedByRemoval(all, 'unknown')).toEqual([]);
    });

    it('is the collection itself when it holds only that member', () => {
      const other = [col('a', 'A', [], 1), col('b', 'B', [], 4)];
      expect(emptiedByRemoval(other, 'a').map((c) => c.id)).toEqual(['a']);
    });

    it('goes up through every parent whose only member it was', () => {
      // Phase 1 is Marvel's only member, Marvel is Sagas' only member
      expect(emptiedByRemoval(all, 'p1').map((c) => c.id)).toEqual(['p1', 'marvel', 'sagas']);
    });

    it('stops at a parent that has other members and covers several parents', () => {
      const graph = [col('a', 'A', [], 1), col('b', 'B', [], 1), col('c', 'C', ['a', 'b'], 1), col('d', 'D', [], 5)];
      expect(emptiedByRemoval(graph, 'c').map((c) => c.id)).toEqual(['c', 'a', 'b']);
      const shared = [col('a', 'A', [], 2), col('c', 'C', ['a'], 1)];
      expect(emptiedByRemoval(shared, 'c').map((c) => c.id)).toEqual(['c']);
    });
  });

  it('words the last-member confirmation, naming the parents left empty', () => {
    const phase = col('p1', 'Phase 1', ['marvel'], 1);
    expect(lastMemberQuestion('Thor', [phase])).toBe(
      'Remove "Thor" from Phase 1? Phase 1 has nothing else in it, so the collection will be deleted. This can\'t be undone.',
    );
    expect(lastMemberQuestion('Thor', [phase, marvel, sagas])).toBe(
      'Remove "Thor" from Phase 1? Phase 1 has nothing else in it, so the collection will be deleted, and with it Marvel, which holds only Phase 1, and Sagas, which holds only Marvel. This can\'t be undone.',
    );
  });

  it('writes the counts', () => {
    expect(membersText(col('a', 'A', [], 1))).toBe('1 member');
    expect(membersText(col('a', 'A', [], 8))).toBe('8 members');
    expect(memberCountsText(col('a', 'A', [], 8, { childCount: 3, entryCount: 5 }))).toBe('8 members · 3 collections · 5 entries');
    expect(memberCountsText(col('a', 'A', [], 2, { childCount: 1, entryCount: 1 }))).toBe('2 members · 1 collection · 1 entry');
    expect(memberCountsText(col('a', 'A', [], 5, { childCount: 0, entryCount: 5 }))).toBe('5 members');
    expect(memberCountsText(col('a', 'A', [], 3, { childCount: 3, entryCount: 0 }))).toBe('3 members');
  });

  it('joins names with and', () => {
    expect(joinAnd([])).toBe('');
    expect(joinAnd(['A'])).toBe('A');
    expect(joinAnd(['A', 'B'])).toBe('A and B');
    expect(joinAnd(['A', 'B', 'C'])).toBe('A, B and C');
  });

  describe('deleting a collection', () => {
    const big = col('big', 'Marvel', [], 10, { childCount: 4, entryCount: 6 });

    it('says what stays and that it can\'t be undone', () => {
      expect(deleteCollectionMessage([big], big)).toBe(
        'Delete the collection "Marvel"? Its 4 sub-collections and 6 entries stay: the entries in your library, the sub-collections in their other collections or at the top level. This can\'t be undone.',
      );
    });

    it('has shorter forms for one kind of member, and none for a member count of zero', () => {
      const onlyEntries = col('a', 'A', [], 1, { childCount: 0, entryCount: 1 });
      expect(deleteCollectionMessage([onlyEntries], onlyEntries)).toBe(
        'Delete the collection "A"? Its 1 entry stays in your library. This can\'t be undone.',
      );
      const onlySubs = col('b', 'B', [], 2, { childCount: 2, entryCount: 0 });
      expect(deleteCollectionMessage([onlySubs], onlySubs)).toBe(
        'Delete the collection "B"? Its 2 sub-collections stay, in their other collections or at the top level. This can\'t be undone.',
      );
    });

    it('names the parents that are left empty, upward', () => {
      const sagasC = col('s', 'Sagas', [], 1);
      const marvelC = col('m', 'Marvel', ['s'], 1);
      const p1 = col('p1', 'Phase 1', ['m'], 3, { childCount: 0, entryCount: 3 });
      const list = [sagasC, marvelC, p1];
      expect(emptiedByDelete(list, 'p1').map((e) => [e.collection.id, e.holds.id])).toEqual([
        ['m', 'p1'],
        ['s', 'm'],
      ]);
      expect(deleteCollectionMessage(list, p1)).toBe(
        'Delete the collection "Phase 1"? Its 3 entries stay in your library. It also deletes Marvel, which holds only Phase 1 and Sagas, which holds only Marvel. This can\'t be undone.',
      );
    });

    it('leaves a parent alone that has other members', () => {
      const parent = col('m', 'Marvel', [], 2);
      const child = col('p1', 'Phase 1', ['m'], 3);
      expect(emptiedByDelete([parent, child], 'p1')).toEqual([]);
      expect(emptiedByDelete([parent], 'missing')).toEqual([]);
    });
  });
});
