import { Entry, EntryRequest, FieldErrors } from '../models/entry.model';
import { EntryType, FieldDef, FieldValue } from '../models/field.model';
import { Label } from '../models/label.model';
import { failureMessage, fieldErrorsOf } from './api-error';

/**
 * Converts between the API shape (typed properties plus `fieldStates`) and the per-field values the form and the
 * detail page work with ({state, value}).
 */

export const UNKNOWN: FieldValue = { state: 'UNKNOWN' };
export const MISSING: FieldValue = { state: 'MISSING' };

export function known(value: unknown): FieldValue {
  return { state: 'KNOWN', value };
}

export function appliesTo(field: FieldDef, type: EntryType): boolean {
  return field.appliesTo === 'ALL' || field.appliesTo === type;
}

/**
 * Field keys are the property names, except `tag` / `genre` / (step 21) `studio` / `network`, whose properties are
 * `tags` / `genres` / `studios` / `networks`, and (step 20)
 * `director` / `creator`, whose properties are `directors` / `creators`.
 */
export function requestProperty(key: string): string {
  return Object.hasOwn(LIST_PROPERTY, key) ? LIST_PROPERTY[key] : key;
}

const LIST_PROPERTY: Record<string, string> = {
  tag: 'tags',
  genre: 'genres',
  studio: 'studios',
  network: 'networks',
  director: 'directors',
  creator: 'creators',
};

/** The label fields (step 21: studios and networks are labels like tags and genres). */
export type LabelKey = 'tag' | 'genre' | 'studio' | 'network';

export function isLabelKey(key: string): key is LabelKey {
  return key === 'tag' || key === 'genre' || key === 'studio' || key === 'network';
}

/** An entry's labels of a label field (an older response without studios or networks gives none). */
export function labelsOf(entry: Entry, key: LabelKey): Label[] {
  switch (key) {
    case 'tag':
      return entry.tags;
    case 'genre':
      return entry.genres;
    case 'studio':
      return entry.studios ?? [];
    case 'network':
      return entry.networks ?? [];
  }
}

/** One field of an entry as {state, value}, or undefined if the field doesn't apply to it. */
export function fieldValueOf(entry: Entry, key: string): FieldValue | undefined {
  const state = entry.fieldStates[key];
  if (!state) {
    return undefined;
  }
  if (state !== 'KNOWN') {
    return state === 'UNKNOWN' ? UNKNOWN : MISSING;
  }
  if (isLabelKey(key)) {
    return known(labelsOf(entry, key).map((l) => l.name));
  }
  if (key === 'director' || key === 'creator') {
    return known([...((key === 'director' ? entry.directors : entry.creators) ?? [])]);
  }
  return known((entry as unknown as Record<string, unknown>)[key]);
}

/** Every field of the entry as {state, value}. */
export function fieldValuesOf(entry: Entry): Record<string, FieldValue> {
  const values: Record<string, FieldValue> = {};
  for (const key of Object.keys(entry.fieldStates)) {
    const v = fieldValueOf(entry, key);
    if (v) {
      values[key] = v;
    }
  }
  return values;
}

/**
 * The request for the given field values: KNOWN sets the property, UNKNOWN goes into `unknownFields`, MISSING sends
 * the property as null (clears it). Only the given fields are mentioned, so a PATCH changes nothing else.
 */
export function toEntryRequest(values: Record<string, FieldValue>): EntryRequest {
  const request: Record<string, unknown> = {};
  const unknownFields: string[] = [];
  for (const [key, value] of Object.entries(values)) {
    if (value.state === 'UNKNOWN') {
      unknownFields.push(key);
    } else {
      request[requestProperty(key)] = value.state === 'KNOWN' ? value.value : null;
    }
  }
  if (unknownFields.length) {
    request['unknownFields'] = unknownFields;
  }
  return request as EntryRequest;
}

/** The field errors of a 400 response, or one general error saying what went wrong (the status's cause, see api-error). */
export function errorsOf(err: unknown, fallback = 'Saving failed.'): FieldErrors {
  return fieldErrorsOf(err) ?? { request: failureMessage(err, fallback) };
}

/**
 * The fields whose empty value the add flow saves as Unknown (decision U8: only the rating; not tags, the composer or
 * a description TMDB lacks). Their input starts as Unknown, a typed value replaces it and clearing the input makes it
 * Unknown again, so a new entry never starts with a task for them.
 */
export const UNKNOWN_WHEN_EMPTY: readonly string[] = ['rating'];

/** Whether the add flow saves an empty value of this field as Unknown (decision U8). */
export function unknownWhenEmpty(key: string): boolean {
  return UNKNOWN_WHEN_EMPTY.includes(key);
}
