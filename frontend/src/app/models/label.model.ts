/** Mirrors the backend's LabelResponse. */

/** A tag or genre label. */
export interface Label {
  id: string;
  name: string;
}

export type LabelKind = 'tag' | 'genre';
