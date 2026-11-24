/** Mirrors the backend's LabelResponse. */

/** A tag, genre, studio or network label (step 21: studios and networks are labels like genres). */
export interface Label {
  id: string;
  name: string;
}

/**
 * The kinds of named suggestions; `composer` (step 15) and `filmmaker` (step 20: the directors and creators, one list for
 * both fields) are no labels in the backend, but suggested the same way.
 */
export type LabelKind = 'tag' | 'genre' | 'studio' | 'network' | 'composer' | 'filmmaker';

/**
 * A row of a suggestion list: a tag or genre, or an actor (the search's `actor` condition), which also carries its
 * picture URL (review R55b: the picture on request).
 */
export interface Suggestion extends Label {
  pictureUrl?: string;
}
