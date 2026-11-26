/** A genre as the Genres page lists it (and the library filters by it). */
export interface GenreRef {
  id: string;
  name: string;
}

/**
 * One row of the Genres page: the genre and the number of live entries the session can see that carry it. Full-build
 * responses carry more on the genre; the shared code never reads it (see utils/genre-options).
 */
export interface GenreListItem {
  genre: GenreRef;
  entryCount: number;
}

/** The Genres page's sort orders: the name (default) or the entry count. */
export type GenreSort = 'name' | 'entries';

/** The request of the Genres page: the name text (blank = none) and the sort (name by default). */
export interface GenresRequest {
  q?: string;
  sort?: GenreSort;
}
