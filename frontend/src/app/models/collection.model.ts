/** Mirrors the backend's collection DTOs (step 28): CollectionResponse, CollectionDetailResponse and the requests. */

/**
 * A collection as the API returns it (docs/plan.md → Feature 20). Counts are the direct members the session sees;
 * `topLevel` is a collection with no parent; the posters are up to four of the live entries within it, the first by
 * title. Full-build responses carry more on the collection; the shared code never reads it (see `utils/collection-flag`).
 */
export interface Collection {
  id: string;
  name: string;
  description?: string;
  parentIds: string[];
  topLevel: boolean;
  memberCount: number;
  childCount: number;
  entryCount: number;
  /** The cover (step 28.17): the first four entries within it the session sees, by title, each with its poster if any. */
  cover?: CoverEntry[];
}

/** One tile of a collection's cover: an entry's title and its poster path (absent without one). */
export interface CoverEntry {
  title: string;
  posterPath?: string;
}

/** A parent of the collection on its page: its id and name. */
export interface CollectionParent {
  id: string;
  name: string;
}

/** `GET /api/collections/{id}`: the collection, its parents, its sub-collections and its live direct entries' ids. */
export interface CollectionDetail {
  collection: Collection;
  parents: CollectionParent[];
  children: Collection[];
  entryIds: string[];
}

/**
 * `POST /api/collections`: at least one entry or sub-collection (`entryIds` / `childIds`). The collection form's
 * options may add their own properties (`utils/collection-flag`).
 */
export interface CollectionCreateRequest {
  name: string;
  description?: string;
  parentIds?: string[];
  entryIds?: string[];
  childIds?: string[];
}

/**
 * `PATCH /api/collections/{id}`: only the properties present are changed; `description: null` clears it, `parentIds`
 * is the set of parents after the edit.
 */
export interface CollectionUpdateRequest {
  name?: string;
  description?: string | null;
  parentIds?: string[];
}

/** The collection page's entry filter that goes to the server (`GET /api/collections/{id}/entries?type=`). */
export type CollectionEntryType = 'MOVIE' | 'SERIES';

/** The paging and filter of `GET /api/collections/{id}/entries`. */
export interface CollectionEntriesRequest {
  type?: CollectionEntryType;
  page?: number;
  size?: number;
}

/**
 * What a picker is choosing a collection for: an entry or a collection, and the object that carries its flag (an
 * entry, a collection or the new collection's request properties; shared code never reads it).
 */
export interface CollectionSubject {
  kind: 'entry' | 'collection';
  item: unknown;
}
