/** Mirrors the backend's LabelResponse. */

/** A tag or genre label. */
export interface Label {
  id: string;
  name: string;
}

export type LabelKind = 'tag' | 'genre';

/**
 * A row of a suggestion list: a tag or genre, or an actor (the search's `actor` condition), which also carries its
 * picture URL (review R55b: the picture on request).
 */
export interface Suggestion extends Label {
  pictureUrl?: string;
}
