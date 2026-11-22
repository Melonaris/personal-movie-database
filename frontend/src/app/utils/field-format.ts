import { FieldDef, FieldValue } from '../models/field.model';
import { Entry } from '../models/entry.model';
import { MISSING, fieldValueOf, known } from './field-values';
import { TRAILER_LINK_ERROR, isTrailerKey, trailerKey, trimLink, watchUrl } from './trailer-link';

/** Shown for a MISSING field that needs input (it is an open task). */
export const NEEDS_INPUT = 'needs input';

/**
 * How a field value is displayed. UNKNOWN uses the field's per-type unknown display ("unknown", "–"); MISSING shows
 * "needs input" for fields that need input and nothing for fields where empty is normal (poster, tags, ...).
 */
export function formatFieldValue(field: FieldDef, value: FieldValue | null | undefined): string {
  if (!value || value.state === 'MISSING') {
    return field.needsInput ? NEEDS_INPUT : '';
  }
  if (value.state === 'UNKNOWN') {
    return field.unknownDisplay;
  }
  return formatKnown(field, value.value);
}

function formatKnown(field: FieldDef, v: unknown): string {
  if (v === null || v === undefined) {
    return field.unknownDisplay;
  }
  switch (field.valueType) {
    case 'DURATION':
      return formatDuration(Number(v));
    case 'ENUM':
      return field.options.find((o) => o.value === v)?.label ?? String(v);
    case 'BOOLEAN':
      return v ? 'Yes' : 'No';
    case 'MULTI':
      return Array.isArray(v) ? v.join(', ') : String(v);
    case 'TRAILER':
      // step 16: a stored key is shown as its YouTube link
      return isTrailerKey(v) ? watchUrl(v) : String(v);
    default:
      return String(v);
  }
}

/** 170 → "2 h 50 min", 45 → "45 min". */
export function formatDuration(minutes: number): string {
  if (!Number.isFinite(minutes)) {
    return '';
  }
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) {
    return `${m} min`;
  }
  return m === 0 ? `${h} h` : `${h} h ${m} min`;
}

/**
 * Turns the raw text of an input into a field value: empty → MISSING, otherwise KNOWN with the value converted to
 * the field's type. Values that can't be converted (e.g. "abc" in a number field) stay KNOWN with the raw text, so
 * that {@link validateFieldValue} can report them.
 */
export function parseInput(field: FieldDef, raw: string): FieldValue {
  if (field.valueType === 'TRAILER') {
    // step 16: blank and the key by the backend's trimming (trimLink), so both sides agree
    return trimLink(raw) === '' ? MISSING : known(trailerKey(raw) ?? raw);
  }
  if (raw.trim() === '') {
    return MISSING;
  }
  switch (field.valueType) {
    case 'NUMBER':
    case 'DURATION': {
      const n = Number(raw.trim());
      return known(Number.isInteger(n) ? n : raw);
    }
    case 'BOOLEAN':
      return known(raw === 'true');
    case 'MULTI':
      return known(
        raw
          .split(',')
          .map((s) => s.trim())
          .filter((s) => s !== ''),
      );
    default:
      return known(raw);
  }
}

/** The raw input text for a value (the reverse of {@link parseInput}). */
export function inputText(field: FieldDef, value: FieldValue | null | undefined): string {
  if (!value || value.state !== 'KNOWN' || value.value === null || value.value === undefined) {
    return '';
  }
  if (field.valueType === 'MULTI' && Array.isArray(value.value)) {
    return value.value.join(', ');
  }
  if (field.valueType === 'TRAILER' && isTrailerKey(value.value)) {
    return watchUrl(value.value);
  }
  return String(value.value);
}

/**
 * Instant feedback with the same rules the backend checks (from /api/fields). Returns an error message or null.
 * MISSING is valid here; whether a MISSING field may be saved is the form's decision (create requires every
 * needs-input field to be filled or unknown).
 */
export function validateFieldValue(field: FieldDef, value: FieldValue | null | undefined): string | null {
  if (!value || value.state !== 'KNOWN') {
    if (field.required) {
      return `${field.label} is required`;
    }
    if (value?.state === 'UNKNOWN' && !field.supportsUnknown) {
      return `${field.label} cannot be unknown`;
    }
    return null;
  }
  const v = value.value;
  switch (field.valueType) {
    case 'NUMBER':
    case 'DURATION':
      if (typeof v !== 'number' || !Number.isInteger(v)) {
        return `${field.label} must be a whole number`;
      }
      if (field.min !== undefined && field.min !== null && v < field.min) {
        return `${field.label} must be at least ${field.min}`;
      }
      if (field.max !== undefined && field.max !== null && v > field.max) {
        return `${field.label} must be at most ${field.max}`;
      }
      return null;
    case 'DATE':
      return typeof v === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v)
        ? null
        : `${field.label} must be a date (YYYY-MM-DD)`;
    case 'ENUM':
      return field.options.some((o) => o.value === v)
        ? null
        : `${field.label} must be one of ${field.options.map((o) => o.label).join(', ')}`;
    case 'TRAILER':
      return isTrailerKey(v) ? null : TRAILER_LINK_ERROR;
    default:
      return null;
  }
}

/**
 * Whether the entry has an open task: a field that applies to it (it has a state), needs input and is MISSING. The
 * rule of the Tasks page (stored fields with `needsInput`, never the required ones; computed fields never need input).
 */
export function hasOpenTask(e: Entry, fields: readonly FieldDef[]): boolean {
  return fields.some((f) => f.needsInput && !f.required && e.fieldStates[f.key] === 'MISSING');
}

/** The second line of an entry row in lists: "Movie · 1995 · Watched" (the status from its field definition). */
export function describeEntry(e: Entry, statusField: FieldDef | undefined): string {
  const parts: string[] = [e.type === 'MOVIE' ? 'Movie' : 'Series'];
  if (e.releaseDate) {
    parts.push(e.releaseDate.slice(0, 4));
  }
  const value = fieldValueOf(e, 'status');
  if (statusField && value) {
    parts.push(value.state === 'MISSING' ? 'status needs input' : formatFieldValue(statusField, value));
  }
  return parts.join(' · ');
}
