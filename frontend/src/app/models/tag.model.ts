/** A tag as the Tags page lists it (and the library filters by it). */
export interface TagRef {
  id: string;
  name: string;
}

/**
 * One row of the Tags page: the tag and the number of live entries the session can see that carry it. Full-build
 * responses carry more on the tag; the shared code never reads it (see utils/tag-options).
 */
export interface TagListItem {
  tag: TagRef;
  entryCount: number;
}

/** The Tags page's sort orders: the name (default) or the entry count. */
export type TagSort = 'name' | 'entries';

/** The request of the Tags page: the name text (blank = none) and the sort (name by default). */
export interface TagsRequest {
  q?: string;
  sort?: TagSort;
}
