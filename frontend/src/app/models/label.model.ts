/** Mirrors the backend's LabelResponse / FullLabelResponse. */

/**
 * A tag or genre label. `hidden` is only ever present in full mode; normal-mode responses don't have the property.
 */
export interface Label {
  id: string;
  name: string;
  hidden?: boolean;
}

export type LabelKind = 'tag' | 'genre';
