import { Collection } from '../models/collection.model';
import { fuzzyFilter, highlightParts, TextPart } from './fuzzy-match';

/**
 * Pure helpers over the flat collection list (`GET /api/collections`, docs/plan.md → Feature 20 "Shared pieces"): the
 * list is all the browser knows of the graph, and it holds exactly what the session sees.
 */

/** At most this many collections are offered by the picker. */
export const PICKER_LIMIT = 8;

/** The most steps a collection trail may name. */
export const TRAIL_LIMIT = 20;

/** The key of the collection trail in the router's navigation state (`Router.navigate(…, { state })`). */
export const TRAIL_STATE_KEY = 'collectionTrail';

/** The navigation state that carries a trail; none when the trail is empty, so a link without one sends no state. */
export function trailState(ids: readonly string[]): Record<string, string[]> | undefined {
  return ids.length > 0 ? { [TRAIL_STATE_KEY]: [...ids] } : undefined;
}

/**
 * The trail a navigation state carries (oldest first, at most {@link TRAIL_LIMIT}). A state without it, or a malformed
 * one (not an array of ids), is an empty trail: the page then shows the flat crumb.
 */
export function trailFromState(state: unknown): string[] {
  if (typeof state !== 'object' || state === null) return [];
  const raw: unknown = (state as Record<string, unknown>)[TRAIL_STATE_KEY];
  if (!Array.isArray(raw) || !raw.every((id) => typeof id === 'string' && id.trim() !== '')) return [];
  return (raw as string[]).slice(-TRAIL_LIMIT);
}

/** Collections by name ignoring case, then by id (the order the server uses). */
export function byName(collections: readonly Collection[]): Collection[] {
  return [...collections].sort(
    (a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }) || a.id.localeCompare(b.id),
  );
}

/** The collection with this id, or undefined. */
export function collectionById(collections: readonly Collection[], id: string): Collection | undefined {
  return collections.find((c) => c.id === id);
}

/** The direct sub-collections of a collection, by name. */
export function childrenOf(collections: readonly Collection[], id: string): Collection[] {
  return byName(collections.filter((c) => c.parentIds.includes(id)));
}

/** The collections without a parent, by name. */
export function topLevelOf(collections: readonly Collection[]): Collection[] {
  return byName(collections.filter((c) => c.parentIds.length === 0));
}

/** A collection's parents that are in the list, by name. */
export function parentsOf(collections: readonly Collection[], collection: Collection): Collection[] {
  return byName(collections.filter((c) => collection.parentIds.includes(c.id)));
}

/**
 * The line of a card: "in Marvel, Favourites" with at most two parents named and "+1" for the rest, or "Top level"
 * for a collection without parents.
 */
export function parentsLine(collections: readonly Collection[], collection: Collection): string {
  const parents = parentsOf(collections, collection);
  if (parents.length === 0) return 'Top level';
  const shown = parents.slice(0, 2).map((p) => p.name);
  const more = parents.length - shown.length;
  return `in ${shown.join(', ')}${more > 0 ? ` +${more}` : ''}`;
}

/** Every collection inside `id`, through any number of levels, each once (a loop in the data can't make it run on). */
export function descendantIds(collections: readonly Collection[], id: string): Set<string> {
  const found = new Set<string>();
  const queue = [id];
  while (queue.length > 0) {
    const current = queue.pop()!;
    for (const c of collections) {
      if (c.parentIds.includes(current) && !found.has(c.id)) {
        found.add(c.id);
        queue.push(c.id);
      }
    }
  }
  return found;
}

/** Every collection that holds `id`, through any number of levels, each once. */
export function ancestorIds(collections: readonly Collection[], id: string): Set<string> {
  const found = new Set<string>();
  const queue = [id];
  while (queue.length > 0) {
    const current = collectionById(collections, queue.pop()!);
    for (const parent of current?.parentIds ?? []) {
      if (!found.has(parent)) {
        found.add(parent);
        queue.push(parent);
      }
    }
  }
  return found;
}

/**
 * The breadcrumb's steps before `currentId` from the trail in the navigation state (oldest first, at most {@link TRAIL_LIMIT}):
 * the longest run ending at the current collection in which every step exists and is a parent of the next one as the
 * session sees it. A stale or tampered trail names nothing the session can't see. Empty when the current collection
 * is not in the list.
 */
export function validTrail(collections: readonly Collection[], via: readonly string[], currentId: string): string[] {
  let next = collectionById(collections, currentId);
  if (!next) return [];
  const trail: string[] = [];
  for (const id of via.slice(-TRAIL_LIMIT).reverse()) {
    const step = collectionById(collections, id);
    if (!step || !next.parentIds.includes(step.id)) break;
    trail.unshift(step.id);
    next = step;
  }
  return trail;
}

/** A row of the picker: a collection, its name with the matched letters, and the muted "in Marvel, Favourites". */
export interface PickerRow {
  collection: Collection;
  parts: TextPart[];
  /** "in Marvel, Favourites" (all parents), or "" for a top-level collection. */
  inLine: string;
  /** The row's accessible name: "Phase 1, in Marvel and Favourites". */
  label: string;
}

/** What the picker leaves out: collections by id. */
export interface PickerFilter {
  /** Never offered (the collection itself and its descendants, ...). */
  exclude?: ReadonlySet<string>;
  /** Already chosen: never offered. */
  taken?: ReadonlySet<string>;
  limit?: number;
}

/**
 * The picker's rows: the collections whose name matches `query` fuzzily, best first (everything in name order for an
 * empty query), at most {@link PICKER_LIMIT}, without the excluded and taken ones.
 */
export function pickerRows(collections: readonly Collection[], query: string, filter: PickerFilter = {}): PickerRow[] {
  const free = byName(collections).filter((c) => !filter.exclude?.has(c.id) && !filter.taken?.has(c.id));
  return fuzzyFilter(query, free, (c) => c.name, filter.limit ?? PICKER_LIMIT).map((r) => {
    const names = parentsOf(collections, r.item).map((p) => p.name);
    return {
      collection: r.item,
      parts: highlightParts(r.item.name, r.match.indices),
      inLine: names.length > 0 ? `in ${names.join(', ')}` : '',
      label: names.length > 0 ? `${r.item.name}, in ${joinAnd(names)}` : r.item.name,
    };
  });
}

/** Whether a collection of this name (ignoring case and outer spaces) is in the list: then no "New collection" is offered. */
export function hasCollectionNamed(collections: readonly Collection[], name: string): boolean {
  const wanted = name.trim().toLowerCase();
  return collections.some((c) => c.name.trim().toLowerCase() === wanted);
}

/** "A", "A and B", "A, B and C". */
export function joinAnd(names: readonly string[]): string {
  if (names.length <= 1) return names.join('');
  return `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
}

/**
 * The collections that are deleted when the last member of `fromId` is taken out (an entry or a sub-collection link):
 * `fromId` itself when it has nothing else in it (`memberCount` ≤ 1), then every parent whose only member it was, and
 * so on upward; in that order, each once. Empty when `fromId` keeps other members. The server applies the same rule
 * whatever the client asked; this only tells the user first.
 */
export function emptiedByRemoval(collections: readonly Collection[], fromId: string): Collection[] {
  const first = collectionById(collections, fromId);
  if (!first || first.memberCount > 1) return [];
  const emptied: Collection[] = [];
  const seen = new Set<string>();
  const queue: Collection[] = [first];
  while (queue.length > 0) {
    const c = queue.shift()!;
    if (seen.has(c.id)) continue;
    seen.add(c.id);
    emptied.push(c);
    for (const parent of parentsOf(collections, c)) {
      if (parent.memberCount <= 1) queue.push(parent);
    }
  }
  return emptied;
}

/**
 * The last-member confirmation: `Remove "Thor" from Phase 1? Phase 1 has nothing else in it, so the collection will
 * be deleted, and with it Marvel, which holds only Phase 1. This can't be undone.` `emptied` is
 * {@link emptiedByRemoval}'s result (not empty).
 */
export function lastMemberQuestion(itemName: string, emptied: readonly Collection[]): string {
  const first = emptied[0];
  const also = emptied.slice(1).map((c) => {
    // the emptied collection inside it (its only member)
    const inside = emptied.find((e) => e.id !== c.id && e.parentIds.includes(c.id)) ?? first;
    return `${c.name}, which holds only ${inside.name}`;
  });
  const and = also.length > 0 ? `, and with it ${also.join(', and ')}` : '';
  return `Remove "${itemName}" from ${first.name}? ${first.name} has nothing else in it, so the collection will be deleted${and}. This can't be undone.`;
}

/** "1 member" / "8 members". */
export function membersText(collection: Collection): string {
  const n = collection.memberCount;
  return `${n} ${n === 1 ? 'member' : 'members'}`;
}

/**
 * The header's counts: "8 members · 3 collections · 5 entries"; a zero part is left out, and with only one kind just
 * "5 members".
 */
export function memberCountsText(collection: Collection): string {
  if (collection.childCount === 0 || collection.entryCount === 0) return membersText(collection);
  const c = collection.childCount;
  const e = collection.entryCount;
  return `${membersText(collection)} · ${c} ${c === 1 ? 'collection' : 'collections'} · ${e} ${e === 1 ? 'entry' : 'entries'}`;
}

/**
 * The parents that are deleted along with `id` when it is deleted (the removal rule): every parent whose only member
 * it was, then every parent of those with nothing else in it, upward. Each with the name of what it then holds only
 * (the collection below it in the chain); parents in a loop of the data are counted once.
 */
export function emptiedByDelete(collections: readonly Collection[], id: string): { collection: Collection; holds: Collection }[] {
  const start = collectionById(collections, id);
  if (!start) return [];
  const emptied: { collection: Collection; holds: Collection }[] = [];
  const seen = new Set<string>([id]);
  const queue: Collection[] = [start];
  while (queue.length > 0) {
    const below = queue.shift()!;
    for (const parent of parentsOf(collections, below)) {
      if (parent.memberCount > 1 || seen.has(parent.id)) continue;
      seen.add(parent.id);
      emptied.push({ collection: parent, holds: below });
      queue.push(parent);
    }
  }
  return emptied;
}

/**
 * The delete confirmation of a collection (docs/plan.md → Feature 20 "Deleting"): what stays, which parents are
 * deleted with it, and that it can't be undone. `collections` is the flat list the page already has.
 */
export function deleteCollectionMessage(collections: readonly Collection[], collection: Collection): string {
  const subs = collection.childCount;
  const entries = collection.entryCount;
  const subText = `${subs} sub-collection${subs === 1 ? '' : 's'}`;
  const entryText = `${entries} ${entries === 1 ? 'entry' : 'entries'}`;
  let stays = '';
  if (subs > 0 && entries > 0) {
    stays = ` Its ${subText} and ${entryText} stay: the entries in your library, the sub-collections in their other collections or at the top level.`;
  } else if (subs > 0) {
    stays = ` Its ${subText} ${subs === 1 ? 'stays' : 'stay'}, in their other collections or at the top level.`;
  } else if (entries > 0) {
    stays = ` Its ${entryText} ${entries === 1 ? 'stays' : 'stay'} in your library.`;
  }
  const emptied = emptiedByDelete(collections, collection.id);
  const also =
    emptied.length > 0
      ? ` It also deletes ${joinAnd(emptied.map((e) => `${e.collection.name}, which holds only ${e.holds.name}`))}.`
      : '';
  return `Delete the collection "${collection.name}"?${stays}${also} This can't be undone.`;
}

/**
 * The add wizard closed before Create collection, after new entries were made for it (step 28.10): "2 new entries are
 * in your library; the collection was not created."
 */
export function strayEntriesMessage(count: number): string {
  return `${count === 1 ? '1 new entry is' : `${count} new entries are`} in your library; the collection was not created.`;
}
