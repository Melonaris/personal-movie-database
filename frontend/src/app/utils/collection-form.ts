import { Collection, CollectionUpdateRequest } from '../models/collection.model';

/** What the collection form hands over: the trimmed values and the full build's create options (`extras`). */
export interface CollectionFormValue {
  name: string;
  description: string;
  parentIds: string[];
  /** Properties the create form's options add to the request (none in the normal build). */
  extras: Record<string, unknown>;
}

/** The form's name limit (the server's: 1 to 100 after trimming). */
export const NAME_MAX = 100;
/** The form's description limit. */
export const DESCRIPTION_MAX = 2000;

/** Why a name can't be saved, or null. */
export function nameProblem(name: string): string | null {
  const trimmed = name.trim();
  if (trimmed === '') return 'Name is required.';
  if (trimmed.length > NAME_MAX) return `Name can have at most ${NAME_MAX} characters.`;
  return null;
}

/**
 * The PATCH body of an edit: only what differs from `original` (a description emptied is `null`, the parents are the
 * whole set after the edit). An empty object means nothing changed.
 */
export function collectionChanges(original: Collection, value: CollectionFormValue): CollectionUpdateRequest {
  const changes: CollectionUpdateRequest = {};
  if (value.name.trim() !== original.name) changes.name = value.name.trim();
  const before = original.description ?? '';
  const after = value.description.trim();
  if (after !== before.trim()) changes.description = after === '' ? null : after;
  const sameParents =
    value.parentIds.length === original.parentIds.length && value.parentIds.every((id) => original.parentIds.includes(id));
  if (!sameParents) changes.parentIds = [...value.parentIds];
  return changes;
}

/** The soft, never blocking note "A collection with this name is already in Marvel." (the chosen parents' children). */
export function sameNameNote(
  collections: readonly Collection[],
  name: string,
  parentIds: readonly string[],
  selfId: string | null,
): string | null {
  const wanted = name.trim().toLowerCase();
  if (wanted === '') return null;
  for (const parentId of parentIds) {
    const parent = collections.find((c) => c.id === parentId);
    if (!parent) continue;
    const clash = collections.some(
      (c) => c.id !== selfId && c.parentIds.includes(parentId) && c.name.trim().toLowerCase() === wanted,
    );
    if (clash) return `A collection with this name is already in ${parent.name}.`;
  }
  return null;
}
